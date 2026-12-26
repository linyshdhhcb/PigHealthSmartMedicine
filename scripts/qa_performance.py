"""Closed-loop load test of a disposable, loopback V96 browser demo.

Requires Python 3.10+, psycopg2 and an isolated PostgreSQL with pg_stat_statements
and planning statistics. Run against separate, identical database clones. Set
PIGHEALTH_QA_WRITE, PIGHEALTH_QA_PASSWORD, DB_PASSWORD, and check the API's own
DB_URL first. Never run on an existing installation. Login and selecting a farm write state.
The optional --mixed mode also marks 12 synthetic notifications as read.
Counts exclude setup, warmup and denial probes.
"""
import argparse
import collections
import concurrent.futures
import http.client
import json
import math
import os
import re
import threading
import time
import uuid

import psycopg2

HOST = "127.0.0.1"
ROLES = ("worker", "vet", "manager", "admin")
FARM = {
    "badge": "/inbox-counts",
    "todo": "/work-items?status=PENDING&limit=8",
    "news": "/notifications?limit=15",
    "incidents": "/incidents",
    "inspections": "/inspection-tasks",
    "directory": "/directory",
    "dashboard": "/dashboard",
}
# Fixed mixes. Each cycle exercises the same endpoints before and after a change.
ONE = [("worker", key) for key in ("me", "todo", "news", "badge", "inspections", "incidents")]
MIX = ONE + [
    ("vet", "badge"), ("manager", "dashboard"), ("admin", "badge"),
    ("vet", "incidents"), ("manager", "directory"), ("admin", "me"),
    ("vet", "todo"), ("manager", "badge"), ("admin", "news"),
    ("vet", "news"), ("manager", "todo"), ("admin", "todo"),
]


def database(args):
    name = os.environ.get("PIGHEALTH_QA_WRITE", "")
    if len(name) > 63 or not re.fullmatch(r"muzhi_qa_demo_perf[a-z0-9_]+", name):
        raise ValueError("Only a fresh muzhi_qa_demo_perf* clone is allowed")
    db = psycopg2.connect(host=HOST, port=args.pg, dbname=name, user="pighealth",
                          password=os.environ["DB_PASSWORD"], connect_timeout=3,
                          application_name="synthetic-perf-observer")
    db.set_session(readonly=True, autocommit=True)
    with db.cursor() as c:
        c.execute("""select (select count(*) from identity_binding),
          (select count(*) from farm where code='DEMO_LOCAL'),
          (select max(version::int) from flyway_schema_history where success),
          (select count(*) from pg_stat_activity where datname=current_database()
             and application_name like 'PostgreSQL JDBC Driver%'),
          (select count(*) from pg_stat_statements),
          current_setting('pg_stat_statements.track_planning')""")
        bindings, demo, version, jdbc, _, tracking = c.fetchone()
        if bindings or demo != 1 or version != 96 or not jdbc or tracking != 'on':
            raise RuntimeError("Expected isolated V96 snapshot, JDBC client, tracking and no bindings")
    return db


def request(conn, headers, path, method="GET", body=None):
    data = json.dumps(body).encode() if body is not None else None
    conn.request(method, "/api/v1" + path, data, {**headers, "Idempotency-Key": str(uuid.uuid4())})
    response = conn.getresponse()
    payload = response.read()
    return response, json.loads(payload) if payload else None


def setup(args, role, db):
    return login(args, "demo_" + role, db, platform=role == "admin", probe=role == "worker")


def login(args, principal, db, *, platform=False, probe=False):
    connection = http.client.HTTPConnection(HOST, args.api, timeout=30)
    headers = {"X-PigHealth-Web": "1", "Origin": f"http://{HOST}:{args.web}",
               "X-Context-Version": "1", "Content-Type": "application/json"}
    try:
        response, session = request(connection, headers, "/auth/web-sessions", "POST",
                                    {"login": principal, "password": os.environ["PIGHEALTH_QA_PASSWORD"],
                                     "deviceKey": "V96 local load"})
        if response.status not in (200, 201):
            raise RuntimeError(f"fixture login HTTP {response.status}")
        headers["Cookie"] = response.getheader("Set-Cookie").split(";", 1)[0]
        headers["X-Web-Session-Id"] = session["sessionId"]
        confirm_session(db, principal, session["sessionId"])
        response, me = request(connection, headers, "/me")
        if response.status != 200 or me["user"]["login"] != principal:
            raise RuntimeError("Unexpected principal")
        base = "/platform"
        if not platform:
            farm = next(s["id"] for s in me["spaces"] if s["code"] == "DEMO_LOCAL")
            base = "/farms/" + farm
            version = me["user"]["contextVersion"]
            headers["X-Context-Version"] = str(version)
            response, me = request(connection, headers, "/me/context", "PUT",
                                   {"spaceId": farm, "contextVersion": version})
            if response.status != 200 or me["user"]["spaceId"] != farm:
                raise RuntimeError(f"select space HTTP {response.status}")
            headers["X-Context-Version"] = str(me["user"]["contextVersion"])
            if probe:
                denied, _ = request(connection, headers, f"/farms/{uuid.uuid4()}/inbox-counts")
                if denied.status != 404:
                    raise RuntimeError(f"unexpected scope response {denied.status}")
        return headers, base
    finally:
        connection.close()


def routes(args, db):
    result = {}
    for role in ROLES:
        headers, base = setup(args, role, db)
        for who, key in MIX:
            if who == role:
                path = "/me" if key == "me" else base + FARM[key]
                result[who, key] = headers, path
    return result


def confirm_session(db, principal, session):
    # Verify each login against the observed clone before selecting a farm.
    with db.cursor() as cur:
        cur.execute("""select count(*) from device_session s join account a on s.account_id=a.id
                       where s.id=%s and s.revoked_at is null and a.login_norm=%s
                       and s.channel='WEB'""", (session, principal))
        if cur.fetchone()[0] != 1:
            raise RuntimeError("API and observer must use the same clone")


def mixed_jobs(args, table):
    headers, endpoint = table["worker", "news"]
    path = endpoint.split("?")[0]
    conn = http.client.HTTPConnection(HOST, args.api, timeout=30)
    try:
        response, page = request(conn, headers, path + "?status=UNREAD&limit=12")
        if response.status != 200:
            raise RuntimeError("Cannot prepare unread notifications")
        ids = [str(uuid.UUID(row["id"])) for row in page["items"]]
        if len(set(ids)) != 12:
            raise RuntimeError("Need 12 distinct visible unread notifications")
        mix = []
        for index, ident in enumerate(ids):
            item = ("worker", "read_" + str(index))
            table[item] = headers, path + "/" + ident + "/read"
            mix.extend([*ONE, item])
        return mix, ids
    finally:
        conn.close()


def check_writes(db, ids):
    with db.cursor() as cur:
        cur.execute("""select count(*) from notification n join account a on a.id=n.recipient
                       where a.login_norm='demo_worker' and n.id=any(%s::uuid[]) and n.read_at is not null""",
                    (ids,))
        return cur.fetchone()[0] == len(ids)


def snapshot(cursor):
    cursor.execute("""select queryid, calls, plans, total_plan_time, total_exec_time,
      jit_generation_time+jit_inlining_time+jit_optimization_time+jit_emission_time,
      case when (query ilike 'select%for % of s%' or query ilike 'with locked_session%')
                 and query ilike '%device_session%' then 'session'
           when query ~ 'select +w[.]id +as id' then 'todo'
           when query ~ 'select +n[.]id +as id' then 'news'
           when query like 'with badge_work%' or query like 'select (select count(*)%work_state%' then 'badge'
           when query like 'with actor%permitted%' then 'incidents'
           when query like 'select t.id,t.status,t.slot_start%' then 'inspections'
           else 'other' end
      from pg_stat_statements where dbid=(select oid from pg_database where datname=current_database())
        and toplevel and query not ilike '%pg_stat_%'""")
    return {row[0]: row[1:] for row in cursor.fetchall()}


def deltas(before, after):
    totals = collections.defaultdict(lambda: [0, 0, 0.0, 0.0, 0.0])
    for key, row in after.items():
        old = before.get(key, (0, 0, 0, 0, 0))
        for i, item in enumerate(row[:5]):
            totals[row[5]][i] += item - old[i]
    return {name: dict(calls=calls, plans=plans, plan_ms=round(p, 1), exec_ms=round(e, 1), jit_ms=round(jit, 1))
            for name, (calls, plans, p, e, jit) in totals.items() if calls}


def stats(rows):
    times = sorted(row[1] for row in rows)
    errors = collections.Counter(row[2] for row in rows if row[2] != 200)
    result = {"requests": len(rows), "errors": dict(errors)}
    for q in (50, 95, 99):
        result["p" + str(q)] = round(times[math.ceil(q * len(times) / 100) - 1], 1)
    return result


def exercise(args, db, table, mix, users, cycles, name):
    sockets = []
    barrier = threading.Barrier(users + 1, timeout=20)
    jobs = iter(mix * cycles)

    def run():
        conn = http.client.HTTPConnection(HOST, args.api, timeout=30)
        sockets.append(conn)
        barrier.wait()
        rows = []
        for role, key in jobs:
            header, path = table[role, key]
            write = key.startswith("read_")
            started = time.perf_counter()
            try:
                response, value = request(conn, header, path, 'PUT' if write else 'GET')
                status = response.status
                if status == 200 and not write:
                    shape = {"news": "items", "todo": "items", "badge": "pending",
                             "me": "user", "dashboard": "from"}
                    if (not isinstance(value, (dict, list)) or
                            (key in shape and shape[key] not in value) or
                            (key == "me" and value["user"]["login"] != "demo_" + role)):
                        status = "unexpected_response"
            except (http.client.HTTPException, OSError, ValueError) as exc:
                status = type(exc).__name__
                conn.close()
            rows.append(('mark_read' if write else key, 1000 * (time.perf_counter() - started), status))
        return rows

    with db.cursor() as cur, concurrent.futures.ThreadPoolExecutor(max_workers=users) as pool:
        futures = [pool.submit(run) for _ in range(users)]
        before = snapshot(cur)
        start = time.perf_counter()
        barrier.wait()
        waits = []
        while any(not f.done() for f in futures):
            cur.execute("""select count(*) filter(where wait_event_type='Lock'),
                count(*) filter(where state='active') from pg_stat_activity
                where datname=current_database() and application_name like 'PostgreSQL JDBC Driver%'""")
            waits.append(cur.fetchone())
            concurrent.futures.wait(futures, timeout=0.025)
        duration = time.perf_counter() - start
        sql = deltas(before, snapshot(cur))
        rows = [row for f in futures for row in f.result()]
        for conn in sockets:
            conn.close()
    if len(rows) != len(mix) * cycles:
        raise RuntimeError("Incomplete workload")
    result = dict(name=name, concurrency=users, seconds=round(duration, 3),
                  rps=round(len(rows) / duration, 2), **stats(rows))
    result["wait_samples"] = len(waits)
    result["lock_samples"] = sum(w > 0 for w, _ in waits)
    result["max_lock_waiters"] = max((w for w, _ in waits), default=0)
    result["average_waiters"] = round(sum(w for w, _ in waits) / max(1, len(waits)), 2)
    print(json.dumps(result), flush=True)
    result["sql"] = sql
    result["endpoints"] = {k: stats([r for r in rows if r[0] == k]) for k in sorted(set(r[0] for r in rows))}
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pg", type=int, default=36479)
    parser.add_argument("--api", type=int, default=38098)
    parser.add_argument("--web", type=int, default=35798)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--extended", action="store_true", help="3,240 four-role requests at concurrency 64")
    modes.add_argument("--mixed", action="store_true", help="Mark 12 notifications read on a dedicated clone")
    modes.add_argument("--backlog", action="store_true", help="Cold bursts on the extended snapshot")
    parser.add_argument("--output", required=True)
    parser.add_argument("--repeat", type=int, choices=range(1, 6), default=2)
    args = parser.parse_args()
    if any(p < 20000 or p > 65535 for p in (args.pg, args.api, args.web)):
        parser.error("Use dedicated local ports above 20000")
    if args.mixed and (args.repeat != 1 or not re.fullmatch(
            r"muzhi_qa_demo_perfmixed[a-z0-9_]+", os.environ.get("PIGHEALTH_QA_WRITE", ""))):
        parser.error("--mixed needs --repeat 1 and a fresh muzhi_qa_demo_perfmixed* clone")
    if os.path.exists(args.output):
        parser.error("Choose a new output file")
    db = database(args)
    try:
        table = routes(args, db)
        results = []
        if args.mixed:
            mix, ids = mixed_jobs(args, table)
            stages = [("mixed", mix, 16, 1)]
        elif args.backlog:
            stages = [("backlog", MIX, 6, 3), ("burst", MIX, 32, 2)]
        else:
            warm = exercise(args, db, table, MIX, 6, 3, "warm")
            if warm["errors"]:
                raise RuntimeError("Warmup failed")
            if args.extended:
                stages = [("extended", MIX, 64, 180)]
            else:
                stages = [("serial", ONE, 1, 4), ("one_session", ONE, 16, 16),
                          ("four_roles", MIX, 32, 12)]
        for _ in range(args.repeat):
            for name, workload, users, cycles in stages:
                results.append(exercise(args, db, table, workload, users, cycles, name))
        if args.mixed:
            results[0]["writes_verified"] = check_writes(db, ids)
        with open(args.output, "x", encoding="utf8") as f:
            json.dump(results, f, ensure_ascii=False, indent=2)
        if any(r["errors"] or not r.get("writes_verified", True) for r in results):
            raise SystemExit("One or more non-success responses")
    finally:
        db.close()


if __name__ == "__main__":
    try:
        main()
    except (psycopg2.Error, OSError, http.client.HTTPException, KeyError, ValueError, StopIteration) as exc:
        raise SystemExit(f"Check local test configuration and responses ({type(exc).__name__})") from None
