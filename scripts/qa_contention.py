"""Same-record races against a fresh local V96 contention fixture only."""
import argparse
import collections
import concurrent.futures
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
import http.client
import json
import os
from pathlib import Path
import re
import threading
import time
import uuid

import psycopg2

from qa_performance import HOST, database, login, stats

VETS = tuple(f"hotvet_{i:02}" for i in range(1, 65))
OWNER, WORKER, ADMIN = "demo_manager", "demo_worker", "demo_admin"
FARM = "a2740000-0000-4000-8000-000000000010"
PEN = "a2740000-0000-4000-8000-000000000013"
BASE = "/farms/" + FARM
REASON = {"reason": "当班人员已核对"}
OK = 200
HTTP_BY_CODE = {"TRIAGE_CLAIMED": 412, "VERSION_MISMATCH": 412, "TRANSFER_UNAVAILABLE": 409,
                "ACTION_FORBIDDEN": 403, "NOT_FOUND": 404}


def ensure(condition, message):
    if not condition:
        raise RuntimeError(message)


def new_key():
    return str(uuid.uuid4())


@dataclass(frozen=True)
class Command:
    user: str
    path: str
    body: dict = field(default_factory=dict)
    version: int = 1
    key: str = field(default_factory=new_key)


@dataclass
class Reply:
    command: Command
    status: int
    body: object
    trace: str
    elapsed: float

    @property
    def code(self):
        return self.body.get("code", "") if isinstance(self.body, dict) else ""


def outcomes(replies, expected):
    ensure(all(r.status == OK or HTTP_BY_CODE.get(r.code) == r.status for r in replies),
           "Unexpected HTTP status or business code")
    codes = collections.Counter(r.status if r.status == OK else r.code for r in replies)
    ensure(any(codes == candidate for candidate in expected), f"Unexpected race outcome {dict(codes)}")
    return codes


def query(db, sql, *params):
    with db.cursor() as cursor:
        cursor.execute(sql, params or None)
        return cursor.fetchall()


def one(db, sql, *params):
    rows = query(db, sql, *params)
    ensure(len(rows) == 1, f"Expected one row, got {len(rows)}")
    return rows[0]


def fixture(db):
    row = one(db, """select current_database(), (select count(*) from account),
               (select count(*) from device_session), (select count(*) from identity_binding),
               (select count(*) from on_call v join account a on a.id=v.account_id
                where v.farm_id=%s and v.pen_id=%s and a.login_norm=any(%s)),
               (select count(*) from farm_supervisor where farm_id=%s)""", FARM, PEN, list(VETS), FARM)
    ensure(row == (os.environ["PIGHEALTH_QA_WRITE"], 69, 0, 0, 64, 1), "Not a fresh contention clone")


def sign_in(args, db):
    auth = {}
    for name in (WORKER, OWNER, ADMIN, *VETS):
        if len(auth) in (24, 48):
            # Keep the unmodified remote-address limit of 25 per calendar minute.
            time.sleep(61 - time.time() % 60)
        auth[name] = login(args, name, db, platform=name == ADMIN, probe=name == WORKER)
    return auth


class TestFarm:
    def __init__(self, args, db, auth):
        self.args, self.db, self.auth = args, db, auth
        self.shared_key = getattr(args, "shared_key", False)
        ensure(set(auth) == {WORKER, OWNER, ADMIN, *VETS}, "Unexpected roster")
        for key in ("X-Web-Session-Id", "Cookie"):
            ensure(len({h[key] for h, _ in auth.values()}) == 67, "Shared session detected")
        ensure(all(auth[a][1] == BASE for a in (*VETS, WORKER, OWNER)), "Unexpected farm")
        self.members = dict(query(db, """select login_norm,member_id::text from duty_candidate
            where farm_id=%s and pen_id=%s and role='VET' and login_norm=any(%s)""", FARM, PEN, list(VETS)))
        ensure(len(self.members) == 64, "Incomplete roster")
        self.rounds = []

    def contenders(self, path, body=None, users=VETS):
        # A key collision between principals must never replay another user's receipt.
        shared = new_key() if self.shared_key else None
        return [Command(user, path, body or {}, key=shared or new_key()) for user in users]

    def post(self, cmd, gate=None):
        conn = http.client.HTTPConnection(HOST, self.args.api, timeout=30)
        try:
            headers = {**self.auth[cmd.user][0], "If-Match": f'"{cmd.version}"', "Idempotency-Key": cmd.key}
            data = json.dumps(cmd.body).encode()
            conn.connect()
            if gate:
                gate.wait()
            start = time.perf_counter()
            conn.request("POST", "/api/v1" + cmd.path, data, headers)
            res = conn.getresponse()
            raw = res.read()
            return Reply(cmd, res.status, json.loads(raw) if raw else None,
                         res.getheader("X-Request-Id"), (time.perf_counter()-start)*1000)
        finally:
            conn.close()

    def expect(self, cmd, status=200, code=None):
        r = self.post(cmd)
        ensure(r.status == status and (not code or code == r.code),
               f"{cmd.path.split('/')[-1]} expected {status}, got {r.status} {r.code}")
        return r.body

    def audits(self, rows, expected):
        traces = {r.trace: r for r in rows}
        ensure(len(traces) == len(rows) and None not in traces, "Duplicate or missing request IDs")
        events = query(self.db, """select e.request_id::text,a.login_norm,e.outcome,e.reason,e.subject::text,e.action
             from audit_event e left join account a on a.id=e.actor
             where e.request_id=any(%s::uuid[])""", list(traces))
        positives, negatives, confirmed = set(), set(), set()
        for trace, name, result, reason, subject, action in events:
            r = traces[trace]
            ensure(name == r.command.user, "Audit actor mismatch")
            if result == "SUCCESS":
                ensure(r.status == OK and subject == r.body, "Unexpected audit subject")
                if action == "HANDOVER_CONFIRMED":
                    confirmed.add(trace)
                else:
                    ensure(action == "POST /api/v1"+r.command.path, "Audit path mismatch")
                    positives.add(trace)
            else:
                outcome = "DENIED" if r.status in (401, 403, 404) else "FAILED"
                ensure(result == outcome and r.status != OK and reason == r.code, "Wrong failure audit")
                negatives.add(trace)
        ensure(confirmed == (positives if rows[0].command.path.endswith("/confirm") else set()),
               "Missing or unexpected manager confirmation audit")
        ensure(negatives == {r.trace for r in rows if r.status != OK}
               and len(events) == len(negatives)+expected+len(confirmed) and len(positives) == expected,
               f"Unexpected audit counts: {len(events)} events, {len(positives)} commits")
        changes = query(self.db, "select distinct request_id::text from audit_change where request_id=any(%s::uuid[])",
                        list(traces))
        ensure({trace for trace, in changes} == positives, "Audit changes and commits disagree")
        receipts = query(self.db, """select a.login_norm,r.key::text,r.subject::text
             from command_receipt r join account a on a.id=r.actor where r.key=any(%s::uuid[])""",
                         list({r.command.key for r in rows}))
        expected_receipts = {(r.command.user, r.command.key, r.body) for r in rows if r.status == OK}
        ensure(set(receipts) == expected_receipts and len(receipts) == len(expected_receipts),
               "Successful response and persisted receipt disagree")
        return len(positives), len(negatives)

    def wave(self, label, commands, expected, commits=1):
        ensure(len(commands) == 64, "Every race needs 64 contenders")
        gate = threading.Barrier(65, timeout=30)
        with concurrent.futures.ThreadPoolExecutor(max_workers=64) as pool:
            futures = [pool.submit(self.post, cmd, gate) for cmd in commands]
            gate.wait()
            start = time.perf_counter()
            peak = samples = 0
            pending = futures
            while pending:
                waiting, = one(self.db, """select count(*) from pg_stat_activity
                    where datname=current_database() and wait_event_type='Lock'
                    and application_name like 'PostgreSQL JDBC Driver%'""")
                peak = max(peak, waiting)
                samples += 1
                _, pending = concurrent.futures.wait(pending, timeout=0.05)
            elapsed = time.perf_counter()-start
            replies = [f.result() for f in futures]
        codes = outcomes(replies, expected)
        summary = stats([(label, r.elapsed, r.status) for r in replies])
        summary.pop("errors")
        summary.update(scenario=label, users=len({c.user for c in commands}),
                       seconds=round(elapsed, 4), statuses=dict(collections.Counter(r.status for r in replies)),
                       outcomes=dict(codes), peak_waiters=peak, samples=samples)
        print(label, summary["users"], dict(codes), "p95", summary["p95"], flush=True)
        if label in ("claim", "claim_retry"):
            winner = next(r.command.user for r in replies if r.status == 200)
            ensure(all(r.body.get("vet") == winner for r in replies if r.status == 412), "Wrong claim conflict")
        summary["commits"], summary["negative_audits"] = self.audits(replies, commits)
        self.rounds.append(summary)
        return [r for r in replies if r.status == OK]

    def work(self, work):
        return one(self.db, """select a.login_norm,w.status,w.row_version,w.round_no from work_item w
               left join account a on a.id=w.assignee where w.id=%s and w.farm_id=%s""", work, FARM)

    def messages(self, work):
        return sorted(query(self.db, """select n.event,a.login_norm from notification n
                join work_item w on w.id=n.work_id and w.round_no=n.round_no
                join account a on a.id=n.recipient where w.id=%s and w.farm_id=%s""", work, FARM))

    def duty(self):
        return self.expect(Command(OWNER, BASE+"/work-items", {
            "penId": PEN, "memberId": self.members[VETS[0]], "priority": "NORMAL", "role": "VET",
            "title": "同栏工作交接核对", "dueAt": (datetime.now(timezone.utc)+timedelta(hours=4)).isoformat()}))

    def incident(self):
        batch, house = one(self.db, """select b.batch_id::text,p.house_id::text from batch_balance b
               join pen p on p.id=b.pen_id where b.farm_id=%s and b.pen_id=%s and b.head_count>0""", FARM, PEN)
        body = dict(clientEventId=new_key(), batchId=batch, houseId=house, penId=PEN,
                    occurredAt=datetime.now(timezone.utc).isoformat(), description="现场巡查待值班兽医复核",
                    priority="NORMAL", countUnknown=True)
        return self.expect(Command(WORKER, BASE+"/incidents", body), 201)["id"]

    def claim(self):
        incident = self.incident()
        path = BASE+"/incidents/"+incident
        work, = one(self.db, "select id::text from work_item where kind='INCIDENT' and source_id=%s", incident)
        ensure(self.work(work) == (None, "OPEN", 1, 1), "Missing shared queue")
        commands = self.contenders(path+"/claim")
        expected = [{200: 1, "TRIAGE_CLAIMED": 63}]
        winner, = self.wave("claim", commands, expected)
        actor = winner.command.user
        ensure(winner.body == incident, "Winner response mismatch")
        self.wave("claim_retry", commands, expected, commits=0)
        self.expect(Command(actor, path+"/claim"), 412, "VERSION_MISMATCH")
        self.expect(Command(actor, path+"/claim", REASON, key=winner.command.key), 409, "KEY_REUSED")
        other = next(v for v in VETS if v != actor)
        denied = self.expect(Command(other, path+"/claim", version=2), 404)
        ensure("vet" not in denied, "Unexpected disclosure")
        ensure(self.work(work) == (actor, "OPEN", 2, 2), "Wrong claim assignment")
        ensure(self.messages(work) == sorted([("TRIAGE_CLAIM", WORKER), ("REASSIGNED", actor)]),
               "Claim notification mismatch")
        ensure(one(self.db, """select i.status,i.first_accepted_at is not null,count(e.id)
            from incident i join incident_event e on e.incident_id=i.id and e.action='CLAIM'
            where i.id=%s group by i.id""", incident) == ("IN_TRIAGE", True, 1), "Duplicate claim")
        return path, actor, other

    def complete(self):
        work = self.duty()
        path = BASE+"/work-items/"+work+"/complete"
        cmds = self.contenders(path, REASON)
        self.wave("complete", cmds, [{200: 1, "NOT_FOUND": 63}])
        self.wave("complete_retry", [cmds[0]] * 64, [{200: 64}], commits=0)
        self.expect(Command(VETS[0], path, {"reason": "另一次操作"}, key=cmds[0].key), 409, "KEY_REUSED")
        self.expect(Command(VETS[0], path, REASON), 412, "VERSION_MISMATCH")
        self.check_duty(work, "DONE")
        work = self.duty()
        cmd = Command(VETS[0], BASE+"/work-items/"+work+"/complete", REASON)
        self.wave("complete_same_key", [cmd] * 64, [{200: 64}])
        self.check_duty(work, "DONE")
        work = self.duty()
        path = BASE+"/work-items/"+work+"/complete"
        self.wave("complete_distinct_keys", [Command(VETS[0], path, REASON) for _ in VETS],
                  [{200: 1, "VERSION_MISMATCH": 63}])
        self.check_duty(work, "DONE")

    def check_duty(self, work, status):
        owner = VETS[1] if status == "OPEN" else VETS[0]
        moved = status == "OPEN"
        ensure(self.work(work) == (owner, status, 2, 2 if moved else 1), "Incorrect final assignment")
        expected = ([("REASSIGNED", owner)] if moved else
                    [("ASSIGNED", owner), (status, owner), (status, OWNER)])
        ensure(self.messages(work) == sorted(expected), "Missing or duplicate duty notification")

    def manager_action(self, action):
        work = self.duty()
        path = BASE+"/work-items/"+work+"/"+action
        body = dict(REASON, memberId=self.members[VETS[1]]) if action == "reassign" else REASON
        cmds = self.contenders(path, body, (OWNER, *VETS[:63]))
        self.wave(action, cmds, [{200: 1, "ACTION_FORBIDDEN": 63}])
        self.wave(action+"_retry", [cmds[0]] * 64, [{200: 64}], commits=0)
        self.expect(Command(OWNER, path, body), 412, "VERSION_MISMATCH")
        self.check_duty(work, "OPEN" if action == "reassign" else "CANCELLED")

    def competing_actions(self):
        work = self.duty()
        path = BASE+"/work-items/"+work
        options = [("complete", VETS[0], REASON), ("cancel", OWNER, REASON),
                   ("reassign", OWNER, dict(REASON, memberId=self.members[VETS[1]]))]
        cmds = [Command(who, path+"/"+action, payload) for action, who, payload in
                (options[i % 3] for i in range(64))]
        winner, = self.wave("complete_cancel_reassign", cmds, [
            {200: 1, "VERSION_MISMATCH": 63}, {200: 1, "VERSION_MISMATCH": 41, "NOT_FOUND": 22}])
        outcome = winner.command.path.split("/")[-1]
        self.check_duty(work, {"complete": "DONE", "cancel": "CANCELLED", "reassign": "OPEN"}[outcome])
        self.rounds[-1]["winner"] = outcome

    def offer(self, work, target, version=1):
        path = BASE+"/work-items/"+work+"/offer"
        body = dict(REASON, memberId=self.members[target])
        cmd = Command(OWNER, path, body, version)
        ident = self.expect(cmd)
        ensure(ident == self.expect(cmd), "Offer replay mismatch")
        return ident

    def transfer(self, work, target, *, case=False):
        old, state, version, previous = self.work(work)
        ensure(state == "OPEN" and target != old, "Wrong handover setup")
        ident = self.offer(work, target, version)
        path = BASE+"/work-transfers/"+ident
        cmds = self.contenders(path+"/accept")
        winner, = self.wave("case_accept" if case else "accept", cmds, [{200: 1, "TRANSFER_UNAVAILABLE": 63}])
        ensure(winner.command.user == target and winner.body == ident, "Wrong recipient accepted")
        self.wave("case_accept_retry" if case else "accept_retry", [winner.command]*64, [{200: 64}], commits=0)
        ensure(one(self.db, "select status from work_transfer where id=%s", ident) == ("ACCEPTED",),
               "Handover not finalized")
        ensure(self.work(work) == (target, "OPEN", version+1, previous+1), "Wrong owner after handover")
        ensure(self.messages(work) == [("REASSIGNED", target)], "Wrong reassignment notification")
        if case:
            ensure(one(self.db, """select a.login_norm,count(h.id) from clinical_case k
                join account a on a.id=k.owner_vet_id join case_handover h on h.case_id=k.id
                join work_item w on w.source_id=k.id where w.id=%s and h.next_vet=k.owner_vet_id
                group by a.login_norm""", work) == (target, 1), "Case ownership mismatch")

    def offer_race(self):
        work = self.duty()
        path = BASE+"/work-items/"+work+"/offer"
        cmds = [Command(OWNER, path, dict(REASON, memberId=self.members[VETS[1+i%63]])) for i in range(64)]
        winner, = self.wave("offer", cmds, [{200: 1, "TRANSFER_UNAVAILABLE": 63}])
        ident = winner.body
        ensure(one(self.db, "select count(*) from work_transfer where work_id=%s", work) == (1,),
               "Duplicate proposal")
        target = next(v for v in VETS if self.members[v] == winner.command.body["memberId"])
        path = BASE+"/work-transfers/"+ident
        actions = ("accept", "decline", "cancel")
        cmds = [Command(OWNER if a == "cancel" else target, path+"/"+a) for a in
                (actions[i % 3] for i in range(64))]
        decision, = self.wave("accept_decline_cancel", cmds, [{200: 1, "TRANSFER_UNAVAILABLE": 63}])
        action = decision.command.path.split("/")[-1]
        self.rounds[-1]["winner"] = action
        desired = {"accept": "ACCEPTED", "decline": "DECLINED", "cancel": "CANCELLED"}[action]
        ensure(one(self.db, "select status from work_transfer where id=%s", ident) == (desired,),
               "Decision conflict")
        if action == "accept":
            ensure(self.work(work) == (target, "OPEN", 2, 2) and self.messages(work) == [("REASSIGNED", target)],
                   "Missing acceptance")
        else:
            ensure(self.work(work) == (VETS[0], "OPEN", 1, 1)
                   and self.messages(work) == [("ASSIGNED", VETS[0])], "Unexpected reassignment")

    def open_case(self, claim):
        path, actor, other = claim
        self.expect(Command(actor, path+"/open-case", REASON, 2))
        work, = one(self.db, """select w.id::text from case_incident c join work_item w
                 on w.kind='CASE' and w.source_id=c.case_id where c.incident_id=%s and c.ended_at is null""",
                    path.split("/")[-1])
        self.transfer(work, other, case=True)

    def supervisor(self):
        target = VETS[-1]
        proposal = Command(OWNER, BASE+"/handovers", dict(REASON, targetIdentity=target))
        ident = self.expect(proposal)
        path = "/me/handovers/"+ident+"/accept"
        reply, = self.wave("manager_accept", self.contenders(path), [{200: 1, "NOT_FOUND": 63}])
        ensure(reply.command.user == target and reply.body == ident, "Wrong manager accepted")
        path = "/platform/handovers/"+ident+"/confirm"
        confirm = Command(ADMIN, path, version=2)
        self.wave("manager_confirm_same_key", [confirm]*64, [{200: 64}])
        self.expect(Command(ADMIN, path, version=2), 412, "VERSION_MISMATCH")
        self.expect(proposal, 404, "NOT_FOUND")
        ensure(one(self.db, """select a.login_norm,h.status,h.row_version from manager_handover h
                join farm_supervisor s on s.farm_id=h.farm_id join account a on a.id=s.account_id
                where h.id=%s""", ident) == (target, "CONFIRMED", 3), "Wrong final manager")
        ensure(sorted(query(self.db, """select w.kind,w.status,n.event,a.login_norm from work_item w
            join notification n on n.work_id=w.id join account a on a.id=n.recipient
            where w.source_id=%s and w.kind in ('HANDOVER','REVIEW')""", ident)) ==
            sorted([(kind,"DONE",event,who) for kind,who in (("HANDOVER",target),("REVIEW",ADMIN))
                    for event in ("ASSIGNED","DONE")]), "Manager workflow notifications")


def run(args, db, auth):
    suite = TestFarm(args, db, auth)
    problems = []
    for i in range(args.repeat):
        print("Round", i+1, flush=True)
        for test in ("claim", "complete", "reassign", "cancel", "competing_actions", "accept", "offer_race"):
            try:
                if test == "claim":
                    suite.open_case(suite.claim())
                elif test in ("reassign", "cancel"):
                    suite.manager_action(test)
                elif test == "accept":
                    suite.transfer(suite.duty(), VETS[1])
                else:
                    getattr(suite, test)()
            except RuntimeError as exc:
                print(test, str(exc), flush=True)
                problems.append(test)
    try:
        suite.supervisor()
    except RuntimeError as exc:
        print("manager", str(exc), flush=True)
        problems.append("manager")
    deadlocks, bindings = one(db, """select deadlocks,(select count(*) from identity_binding)
                                 from pg_stat_database where datname=current_database()""")
    report = dict(deadlocks=deadlocks, bindings=bindings, shared_key=suite.shared_key,
                  waves=suite.rounds, failures=problems)
    with open(args.output, "x", encoding="utf8") as f:
        json.dump(report, f, indent=2)
    if problems or deadlocks or bindings:
        raise SystemExit("Contention checks failed")


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--output", required=True)
    p.add_argument("--shared-key", action="store_true", help="Reuse one key across all 64 distinct principals per wave")
    p.add_argument("--api", type=int, default=38098)
    p.add_argument("--web", type=int, default=35798)
    p.add_argument("--pg", type=int, default=36479)
    p.add_argument("--repeat", choices=range(1, 6), default=3, type=int)
    args = p.parse_args()
    if not re.fullmatch(r"muzhi_qa_demo_perfhot(?:base|final|pilot)[0-9]*",
                        os.environ.get("PIGHEALTH_QA_WRITE", "")):
        p.error("Fresh contention clone required")
    if any(port < 20000 or port > 65535 for port in (args.pg, args.api, args.web)):
        p.error("Use dedicated local ports")
    if Path(args.output).exists():
        p.error("Choose a new output filename")
    db = database(args)
    try:
        fixture(db)
        run(args, db, sign_in(args, db))
    finally:
        db.close()


if __name__ == "__main__":
    try:
        main()
    except (psycopg2.Error, OSError, http.client.HTTPException, KeyError, ValueError, StopIteration) as exc:
        raise SystemExit(f"Check isolated test configuration ({type(exc).__name__})") from None
