"""Reassignment, case acceptance and platform confirmation on disposable V96 clones."""
import argparse
import http.client
import json
import os
from pathlib import Path
import re

import psycopg2

from qa_contention import (ADMIN, BASE, FARM, OWNER, REASON, VETS, Command, TestFarm,
                           database, ensure, fixture, one, query, sign_in)


def rotations(repeat):
    """Each approval starts from a fresh proposal by the current sole supervisor."""
    ensure(1 <= repeat <= len(VETS) // 2, "Insufficient distinct recipients")
    outgoing = OWNER
    for i in range(repeat * 2):
        incoming = VETS[-1-i]
        yield outgoing, incoming, i % 2 == 0
        outgoing = incoming


class QueueFarm(TestFarm):
    def case(self):
        incident = self.incident()
        path = BASE + "/incidents/" + incident
        ensure(self.expect(Command(VETS[0], path + "/claim")) == incident, "Unexpected case claimant")
        self.open_case((path, VETS[0], VETS[1]))

    def approve(self, outgoing, incoming, mixed):
        proposal = Command(outgoing, BASE + "/handovers", dict(REASON, targetIdentity=incoming))
        ident = self.expect(proposal)
        accept = Command(incoming, "/me/handovers/" + ident + "/accept")
        ensure(self.expect(accept) == ident, "Unexpected accepted proposal")
        path = "/platform/handovers/" + ident + "/confirm"
        confirm = Command(ADMIN, path, version=2)
        if mixed:
            # A farm role never grants platform access. Share the key across actors
            # in collision mode, as in the other independent-account waves.
            commands = [confirm] + [
                Command(v, path, version=2, key=confirm.key) if self.shared_key
                else Command(v, path, version=2) for v in VETS[:63]]
            results = self.wave("manager_confirm", commands, [{200: 1, "ACTION_FORBIDDEN": 63}])
        else:
            results = self.wave("manager_confirm_same_key", [confirm] * 64, [{200: 64}])
            results += self.wave("manager_confirm_retry", [confirm] * 64, [{200: 64}], commits=0)
        ensure(all(r.command.user == ADMIN and r.body == ident for r in results), "Wrong approval receipt")
        self.expect(Command(ADMIN, path, version=2), 412, "VERSION_MISMATCH")
        # The initial manager loses farm access. The subsequent managers retain
        # their original vet membership, but cannot replay a manager-only action.
        if outgoing == OWNER:
            self.expect(proposal, 404, "NOT_FOUND")
        else:
            self.expect(proposal, 403, "ACTION_FORBIDDEN")
        ensure(one(self.db, """select a.login_norm,h.status,h.row_version from manager_handover h
               join farm_supervisor s on s.farm_id=h.farm_id join account a on a.id=s.account_id
               where h.id=%s and h.farm_id=%s""", ident, FARM) == (incoming, "CONFIRMED", 3),
               "Incorrect manager transition")
        notices = query(self.db, """select w.kind,w.status,n.event,a.login_norm from work_item w
            join notification n on n.work_id=w.id join account a on a.id=n.recipient
            where w.source_id=%s and w.kind in ('HANDOVER','REVIEW')""", ident)
        expected = [(kind, "DONE", event, name) for kind, name in (("HANDOVER", incoming), ("REVIEW", ADMIN))
                    for event in ("ASSIGNED", "DONE")]
        ensure(sorted(notices) == sorted(expected), "Incorrect manager workflow notices")


def run(args, db, auth):
    suite = QueueFarm(args, db, auth)
    problems = []
    for i in range(args.repeat):
        print("Round", i+1, flush=True)
        for label, task in (("reassign", lambda: suite.manager_action("reassign")), ("case", suite.case)):
            try:
                task()
            except RuntimeError as exc:
                print(label, str(exc), flush=True)
                problems.append(label)
    # Complete all ordinary work before replacing the fixture manager.
    for outgoing, incoming, mixed in rotations(args.repeat):
        try:
            suite.approve(outgoing, incoming, mixed)
        except RuntimeError as exc:
            print("manager", str(exc), flush=True)
            problems.append("manager")
            break  # Further approvals depend on the exact current manager.
    deadlocks, bindings = one(db, """select deadlocks,(select count(*) from identity_binding)
                                 from pg_stat_database where datname=current_database()""")
    if len(suite.rounds) != 7 * args.repeat:
        problems.append("incomplete")
    report = dict(deadlocks=deadlocks, bindings=bindings, shared_key=suite.shared_key,
                  waves=suite.rounds, failures=problems)
    with open(args.output, "x", encoding="utf8") as f:
        json.dump(report, f, indent=2)
    if problems or deadlocks or bindings:
        raise SystemExit("Queue checks failed")


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--output", required=True)
    p.add_argument("--shared-key", action="store_true")
    p.add_argument("--api", type=int, default=38098)
    p.add_argument("--web", type=int, default=35798)
    p.add_argument("--pg", type=int, default=36479)
    p.add_argument("--repeat", type=int, choices=range(1, 11), default=5)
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
