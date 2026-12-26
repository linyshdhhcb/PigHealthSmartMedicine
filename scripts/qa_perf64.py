"""64 distinct Web users in one disposable V96 farm. Never use a shared API or database."""
import argparse
import collections
import concurrent.futures
import hashlib
import http.client
import json
import math
import os
import re
import threading
import time
from pathlib import Path

import psycopg2

from qa_performance import HOST, database, login, request, stats


def actors():
    return ["demo_manager"] + [f"perf64_{i:02}" for i in range(2, 65)]


def prepare(db):
    with db.cursor() as c:
        c.execute("""select current_database(), (select count(*) from account),
                  (select count(*) from device_session), (select count(*) from identity_binding),
                  (select count(*) from farm_supervisor s join account a on a.id=s.account_id
                    join farm f on f.id=s.farm_id where f.code='DEMO_LOCAL' and a.login_norm='demo_manager')""")
        if c.fetchone() != (os.environ["PIGHEALTH_QA_WRITE"], 68, 0, 0, 1):
            raise ValueError("Expected a fresh copy of the 64-user fixture")
        c.execute("""select a.login_norm, w.id::text, n.id::text, w.row_version, w.role
                  from work_item w join farm f on f.id=w.farm_id join account a on a.id=w.assignee
                  join notification n on n.work_id=w.id and n.recipient=a.id and n.round_no=w.round_no
                  where f.code='DEMO_LOCAL' and w.kind='DUTY' and w.title like 'PERF64-%'
                    and w.status='OPEN' and n.event='ASSIGNED' and n.read_at is null
                  order by w.title""")
        jobs = collections.defaultdict(list)
        for name, work, note, ver, role in c:
            if role != ("VET" if name < "perf64_10" else "WORKER"):
                raise ValueError("Wrong assignment")
            jobs[name].append((work, note, ver))
        if set(jobs) != set(actors()[1:]) or any(len(v) != 320 for v in jobs.values()):
            raise ValueError("Incomplete fixture")
        return jobs


def sessions(args, db):
    auth = {}
    minute, count = -1, 0
    for name in actors():
        # Keep the existing IP login limit (25 per wall-clock minute) intact.
        if int(time.time() // 60) != minute:
            minute, count = int(time.time() // 60), 0
        if count == 24:
            print("Signed in", len(auth), flush=True)
            time.sleep(61 - time.time() % 60)
            minute, count = int(time.time() // 60), 0
        auth[name] = login(args, name, db, probe=name == "perf64_64")
        count += 1
    if (len({h["X-Web-Session-Id"] for h, _ in auth.values()}) != 64 or
            len({h["Cookie"] for h, _ in auth.values()}) != 64 or len({f for _, f in auth.values()}) != 1):
        raise RuntimeError("Expected 64 distinct accounts and sessions on one farm")
    print("Signed in 64 distinct users on one farm", flush=True)
    return auth


def operation(i, seq, jobs):
    # Rotate the order across clients. Always mark the assignment before closing it.
    if i == 0:
        kind = ("dashboard", "todo", "news", "badge")[seq % 4]
    else:
        kind = (("dashboard", "todo", "read", "complete"),
                ("todo", "read", "dashboard", "complete"),
                ("read", "dashboard", "complete", "todo"),
                ("read", "complete", "todo", "dashboard"))[i % 4][seq % 4]
    if kind in ("read", "complete"):
        work, note, version = jobs[seq // 4]
        if kind == "read":
            return kind, "/notifications/" + note + "/read", "PUT", {}, None, note
        return kind, "/work-items/" + work + "/complete", "POST", {"If-Match": f'"{version}"'}, {
            "reason": "当班核对完成，记录已复核"}, work
    return kind, {"dashboard": "/dashboard", "todo": "/work-items?status=PENDING&limit=8",
                  "news": "/notifications?limit=10", "badge": "/inbox-counts"}[kind], "GET", {}, None, None


def valid(kind, payload, expected):
    if kind == "read":
        return payload is None
    if kind == "complete":
        return payload == expected
    if not isinstance(payload, dict):
        return False
    if kind == "dashboard":
        return (all(k in payload for k in ("inspections", "incidents", "reviews", "acceptance", "houses"))
                and isinstance(payload.get("tasks", {}).get("items"), list))
    if kind == "badge":
        return "pending" in payload and "unread" in payload
    return isinstance(payload.get("items"), list)


def preflight(args, auth):
    for name in ("demo_manager", "perf64_02", "perf64_12"):
        headers, base = auth[name]
        conn = http.client.HTTPConnection(HOST, args.api, timeout=30)
        try:
            for path in ("/dashboard", "/inbox-counts", "/work-items?status=PENDING&limit=8",
                         "/notifications?limit=10"):
                r, _ = request(conn, headers, base + path)
                if r.status != 200:
                    raise RuntimeError(f"Preflight HTTP {r.status}")
        finally:
            conn.close()


def dashboard_checksum(args, auth):
    def one(name):
        headers, base = auth[name]
        conn = http.client.HTTPConnection(HOST, args.api, timeout=30)
        try:
            r, value = request(conn, headers, base + "/dashboard")
            if r.status != 200 or not valid("dashboard", value, None):
                raise RuntimeError("Invalid dashboard during warm-up")
            value.pop("asOf", None)
            return json.dumps(value, sort_keys=True)
        finally:
            conn.close()

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        return hashlib.sha256("\n".join(pool.map(one, actors())).encode()).hexdigest()


def cross_check(args, jobs, auth):
    headers, base = auth["perf64_11"]
    conn = http.client.HTTPConnection(HOST, args.api, timeout=30)
    try:
        for i in (2, 3):
            _, path, method, extra, data, _ = operation(4, i, jobs["perf64_10"])
            r, _ = request(conn, {**headers, **extra}, base + path, method, data)
            if r.status != 404:
                raise RuntimeError(f"Wrong recipient was not denied as expected (HTTP {r.status})")
    finally:
        conn.close()


def sql_totals(c):
    c.execute("""select label, sum(calls),sum(total_plan_time),sum(total_exec_time)
        from (select *, case
         when query ilike '%readable_incidents(%' then 'incident_metrics'
         when query ilike 'with candidates as %' or (query ilike 'select page.%'
              and query not ilike '%n.recipient%') then 'pending'
         when query ilike 'select id from farm where id=%for %' then 'farm_guard'
         when query ilike 'update notification set read_at=%' then 'mark_read'
         when query ilike 'select w.%for update of w%' then 'duty_lock'
         else null end label
        from pg_stat_statements where toplevel and dbid=(select oid from pg_database
        where datname=current_database()) and query not ilike '%pg_stat_%') x
        where label is not null group by label""")
    return {name: (int(n), p, e) for name, n, p, e in c}


def sql_diff(before, after):
    changes = {}
    for k, (n, p, e) in after.items():
        old_n, old_p, old_e = before.get(k, (0, 0, 0))
        if n > old_n:
            changes[k] = {"calls": n - old_n, "plan_ms": round(p - old_p, 2),
                          "exec_ms": round(e - old_e, 2)}
    return changes


def verify(c, successful):
    c.execute("""select w.id::text,n.id::text,n.read_at is not null,w.status,w.row_version,
        coalesce(r.count,0),coalesce(e.count,0),coalesce(d.count,0)
        from work_item w join notification n on n.work_id=w.id and n.recipient=w.assignee
        left join (select subject,actor,farm_id,count(*) from command_receipt group by subject,actor,farm_id)
          r on r.subject=w.id and r.actor=w.assignee and r.farm_id=w.farm_id
        left join (select subject,actor,farm_id,count(*) from audit_event where action like 'POST %/complete'
          group by subject,actor,farm_id) e on e.subject=w.id and e.actor=w.assignee and e.farm_id=w.farm_id
        left join (select work_id,recipient,count(*) from notification where event='DONE' group by work_id,recipient)
          d on d.work_id=w.id and d.recipient=w.assignee
        where w.title like 'PERF64-%' and w.kind='DUTY' and n.event='ASSIGNED'""")
    seen, marked, done, mismatches = 0, set(), set(), 0
    for work, note, read, status, version, receipt, audit, delivered in c:
        seen += 1
        if read:
            marked.add(note)
        closed = status == "DONE"
        if closed:
            done.add(work)
        if (status not in ("DONE", "OPEN") or version != 1 + int(closed)
                or (receipt, audit, delivered) != (int(closed),) * 3):
            mismatches += 1
    linked = linked_counts(c)
    c.execute("""select count(distinct s.account_id),count(distinct s.id),
                     (select count(*) from identity_binding)
                 from device_session s join farm f on f.id=s.active_space_id
                 where f.code='DEMO_LOCAL' and s.revoked_at is null and s.channel='WEB'""")
    active = c.fetchone()
    return dict(assignments=seen, read=len(marked), completed=len(done), invalid_rows=mismatches,
                **linked,
                distinct_users=active[0], sessions=active[1], bindings=active[2],
                consistent=(seen == 20160 and not mismatches and active == (64, 64, 0)
                            and marked == successful["read"] and done == successful["complete"]
                            and all(n == len(done) for n in linked.values())))


def linked_counts(c):
    c.execute("""with finished as (
                select id, assignee, farm_id from work_item
                where status='DONE' and kind='DUTY' and title like 'PERF64-%'
              ), history as (
                select f.id from finished f join audit_event e on e.subject=f.id
                join audit_change h using(request_id)
                where e.actor=f.assignee and e.farm_id=f.farm_id and e.action like 'POST %/complete'
                  and e.outcome='SUCCESS' and h.entity='work_item'
                  and h.before_state->>'status'='OPEN' and h.after_state->>'status'='DONE'
              ), delivered as (
                select f.id from finished f join notification n on n.work_id=f.id and n.event='DONE'
                join farm_supervisor s on s.farm_id=f.farm_id and s.account_id=n.recipient
              )
              select (select count(*) from history), (select count(distinct id) from history),
                     (select count(*) from delivered), (select count(distinct id) from delivered)""")
    return dict(zip(("transitions", "audited_tasks", "supervisor_notices", "notified_tasks"), c.fetchone()))


def summarize(rows):
    return {**stats(rows), "endpoints": {
        key: stats([r for r in rows if r[0] == key]) for key in sorted({r[0] for r in rows})}}


def run(args, db, jobs, auth):
    cross_check(args, jobs, auth)
    digest = dashboard_checksum(args, auth)
    barrier = threading.Barrier(65, timeout=30)
    # Keep enough independent assignments for the whole run, even on a fast client.
    fixed = args.rounds is not None
    interval = 0 if fixed else args.seconds / 320
    rounds = args.rounds if fixed else 320
    data = [[] for _ in auth]
    writes = [collections.defaultdict(set) for _ in auth]

    def client(i, name):
        conn = http.client.HTTPConnection(HOST, args.api, timeout=30)
        headers, base = auth[name]
        try:
            barrier.wait()
            for seq in range(rounds * 4):
                if seq % 4 == 0:
                    wait = start + (seq // 4) * interval - time.perf_counter()
                    if wait > 0:
                        time.sleep(wait)
                if not fixed and time.perf_counter() >= start + args.seconds:
                    break
                kind, route, method, extra, body, ident = operation(i, seq, jobs.get(name))
                t = time.perf_counter()
                try:
                    response, value = request(conn, {**headers, **extra}, base + route, method, body)
                    status = response.status
                    if status == 200:
                        if not valid(kind, value, ident):
                            status = "bad_shape"
                        elif ident is not None:
                            writes[i][kind].add(ident)
                except (http.client.HTTPException, OSError, ValueError) as exc:
                    status = type(exc).__name__
                    conn.close()
                data[i].append((kind, (time.perf_counter()-t)*1000, status, t-start))
        finally:
            conn.close()

    with db.cursor() as c, concurrent.futures.ThreadPoolExecutor(max_workers=64) as pool:
        tasks = [pool.submit(client, i, name) for i, name in enumerate(auth)]
        before = sql_totals(c)
        samples, next_log = [], 60
        start = time.perf_counter()
        barrier.wait()
        print("Starting measured interval", f"{rounds} rounds" if fixed else f"{args.seconds}s", flush=True)
        while any(not future.done() for future in tasks):
            c.execute("""select count(*) filter(where wait_event_type='Lock'),
                count(*) filter(where wait_event_type='Lock' and query like 'select id from farm %'),
                count(*) filter(where state='active') from pg_stat_activity
                where datname=current_database() and application_name like 'PostgreSQL JDBC Driver%'""")
            samples.append(c.fetchone())
            if time.perf_counter()-start >= next_log:
                print(next_log, "seconds, completed", sum(map(len, data)), "errors",
                      sum(r[2] != 200 for rows in data for r in rows), flush=True)
                next_log += 60
            concurrent.futures.wait(tasks, timeout=.05)
        elapsed = time.perf_counter()-start
        for future in tasks:
            future.result()
        sql = sql_diff(before, sql_totals(c))
        verification = verify(c, {k: set().union(*(v[k] for v in writes)) for k in ("read", "complete")})

    rows = [r for batch in data for r in batch]
    minutes = []
    for m in range(math.ceil(elapsed / 60)):
        chunk = [r for r in rows if m*60 <= r[3] < (m+1)*60]
        if chunk:
            minutes.append(dict(minute=m+1, **summarize(chunk)))
    result = dict(**summarize(rows), seconds=round(elapsed, 3), target_seconds=None if fixed else args.seconds, fixed_rounds=args.rounds,
                  rps=round(len(rows)/elapsed, 2), samples=len(samples), locks=sum(w>0 for w, _, _ in samples),
                  farm_locks=sum(w>0 for _, w, _ in samples), max_waiters=max(w for w, _, _ in samples),
                  avg_waiters=round(sum(w for w, _, _ in samples)/len(samples), 2),
                  min_per_user=min(map(len, data)), max_per_user=max(map(len, data)),
                  user_cap_count=sum(len(d) == rounds * 4 for d in data), dashboard_digest=digest,
                  sql=sql, minutes=minutes, verification=verification)
    with open(args.output, "x", encoding="utf8") as f:
        json.dump(result, f, indent=2)
    print(json.dumps({k: v for k, v in result.items() if k not in ("minutes", "dashboard_digest")}))
    if (result["errors"] or not verification["consistent"] or not result["min_per_user"]
            or (fixed and result["user_cap_count"] != 64)):
        raise SystemExit("A response or persisted result failed validation")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--seconds", type=int, default=600, help="Paced run, 320 duty assignments per user")
    mode.add_argument("--rounds", type=int, help="Fixed, unpaced rounds of four actions per user")
    parser.add_argument("--pg", type=int, default=36479)
    parser.add_argument("--api", type=int, default=38098)
    parser.add_argument("--web", type=int, default=35798)
    args = parser.parse_args()
    if not re.fullmatch(r"muzhi_qa_demo_perf64(?:base|final|pilot)[0-9]*",
                        os.environ.get("PIGHEALTH_QA_WRITE", "")):
        parser.error("Use only a fresh dedicated perf64base, perf64final or perf64pilot clone")
    if any(p < 20000 or p > 65535 for p in (args.pg, args.api, args.web)):
        parser.error("Use dedicated loopback ports")
    if args.rounds is not None and not 1 <= args.rounds <= 320:
        parser.error("Use between 1 and 320 rounds")
    if not 10 <= args.seconds <= 3600 or Path(args.output).exists():
        parser.error("Use 10 to 3600 seconds and a new output filename")
    db = database(args)
    try:
        jobs = prepare(db)
        auth = sessions(args, db)
        preflight(args, auth)
        run(args, db, jobs, auth)
    finally:
        db.close()


if __name__ == "__main__":
    try:
        main()
    except (psycopg2.Error, OSError, http.client.HTTPException, KeyError, ValueError, StopIteration) as exc:
        raise SystemExit(f"Check the local fixture and API ({type(exc).__name__})") from None
