"""Local-only walkthrough. Write via business APIs; read only synthetic IDs and receipts via Docker."""
import argparse
from datetime import datetime, timedelta, timezone
import os
import re
import subprocess
import sys
from uuid import UUID, uuid4, uuid5

import requests

CONTAINER = "pighealth-v2-postgres-1"
FARM = "a2740000-0000-4000-8000-000000000010"
ROOT = "/farms/" + FARM
HOUSE, PEN, VET, WORKER = (FARM[:-2] + n for n in ("12", "13", "22", "23"))
ACTORS = {role: FARM[:-2] + "0" + str(i) for i, role in enumerate(("admin", "manager", "vet", "worker"), 1)}


def stamp(hours=0):
    return (datetime.now(timezone.utc) + timedelta(hours=hours)).isoformat()


def key(label):
    return str(uuid5(UUID(FARM), "walkthrough-v1/" + label))


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def docker(*args, sql=None):
    return subprocess.run(["docker", *args], input=sql, capture_output=True,
                          check=True, encoding="utf-8", timeout=20).stdout.strip()


class Story:
    def __init__(self, db, port):
        require((db == "pighealth" and port == 18080) or
                (re.fullmatch("muzhi_qa_demo_[a-z0-9_]+", db) and 1024 <= port <= 65535 and port != 18080),
                "Expected a local demo or isolated QA database")
        self.db = db
        self.base = f"http://127.0.0.1:{port}/api/v1"
        self.sessions = {}
        self.receipts = {}
        self.created = 0

    def read(self, sql):
        return docker("exec", "-i", CONTAINER, "psql", "-XAtq", "-U", "pighealth", "-d", self.db,
                      "-v", "ON_ERROR_STOP=1", sql="begin read only; " + sql + "; rollback;")

    def one(self, sql):
        value = self.read(sql)
        require(len(value.splitlines()) == 1, "Expected one demo record: " + sql.split()[1])
        return str(UUID(value))

    def check_local(self):
        require(not os.getenv("DOCKER_HOST") and docker("context", "inspect", "--format",
                "{{.Endpoints.docker.Host}}").startswith("npipe:////./pipe/"), "Local Docker required")
        require(docker("port", CONTAINER, "5432/tcp") == "127.0.0.1:15432", "Unexpected database port")
        require(self.read(f"""select count(*) from farm where id='{FARM}' and code='DEMO_LOCAL'
            and status='ACTIVE' and exists(select from flyway_schema_history where version='88' and success)
            and exists(select from pen where id='{PEN}' and house_id='{HOUSE}' and farm_id='{FARM}')
            and not exists(select from reminder_subscription where revoked_at is null)
            and not exists(select from wechat_once where state='WAITING')""") == "1",
                "Check V88 demo farm, active subscriptions and pending WeChat grants before seeding")
        for role, actor in ACTORS.items():
            require(self.read(f"select count(*) from account where id='{actor}' and login_norm='demo_{role}' and enabled") == "1",
                    "Run seed-demo.ps1 to initialize the local identities first")
        rows = self.read(f"""select actor,key,subject from command_receipt
            where actor in (select id from account where login_norm in ('demo_manager','demo_vet','demo_worker','demo_admin'))
            and (farm_id='{FARM}' or farm_id is null)""")
        for line in rows.splitlines():
            actor, token, subject = line.split("|")
            self.receipts[(actor, token)] = str(UUID(subject))

    def request(self, role, path, method="GET", data=None, headers=None, expected=None):
        client = self.sessions[role]
        response = client.request(method, self.base + path, json=data, headers=headers,
                                  timeout=20, allow_redirects=False)
        if not (response.status_code == expected if expected else 200 <= response.status_code < 300):
            code = ""
            try:
                code = response.json().get("code", "")
            except (ValueError, AttributeError):
                pass
            raise RuntimeError(f"{role} {method} {path}: HTTP {response.status_code} {code}")
        if response.content and expected is None:
            return response.json()

    def login(self):
        for role, actor in ACTORS.items():
            client = self.sessions[role] = requests.Session()
            client.trust_env = False
            auth = self.request(role, "/auth/sessions", "POST",
                                dict(login="demo_" + role, password="123.123", deviceKey="demo-" + str(uuid4())))
            client.headers.update({"Authorization": "Bearer " + auth["accessToken"], "X-Context-Version": "1"})
            me = self.request(role, "/me")
            sid = str(UUID(me["user"]["sessionId"]))
            client.demo_sid = sid
            require(self.read(f"select count(*) from device_session where id='{sid}' and account_id='{actor}'") == "1",
                    "The HTTP server and selected local database do not match")
            if role != "admin":
                me = self.request(role, "/me/context", "PUT", dict(spaceId=FARM, contextVersion=1))
                client.headers["X-Context-Version"] = str(me["user"]["contextVersion"])

    def close(self):
        for role, client in self.sessions.items():
            try:
                if hasattr(client, "demo_sid"):
                    self.request(role, "/me/sessions/" + client.demo_sid, "DELETE")
            except (RuntimeError, requests.RequestException):
                print("Could not close local demo session:", role, file=sys.stderr)
            finally:
                client.close()

    def done(self, role, label):
        return self.receipts.get((ACTORS[role], key(label)))

    def post(self, role, label, path, data, version=1):
        prior = self.done(role, label)
        if prior:
            return prior
        prefix = "/platform" if role == "admin" else ROOT
        result = self.request(role, prefix + path, "POST", data,
                              {"If-Match": f'"{version}"', "Idempotency-Key": key(label)})
        self.created += 1
        subject = result.get("id") if isinstance(result, dict) else result
        if not isinstance(subject, str):
            subject = self.one(f"select subject from command_receipt where key='{key(label)}' and actor='{ACTORS[role]}'")
        self.receipts[(ACTORS[role], key(label))] = str(UUID(subject))
        return subject

    def setup(self):
        articles = [
            ("交接班时，先核对哪三个编号？", "饲养管理",
             "先对照舍栏、批次和耳标，再打开本班次任务。若现场位置与任务不符，记录差异并联系管理者核对。"),
            ("一条异常如何走到复查", "兽医科普",
             "上报时区分观察事实和推测。接诊后按任务反馈执行情况，复查时比对原始记录，未完成的事项继续跟进。"),
            ("补传前怎样确认回执", "其他",
             "弱网时先查看草稿状态，再核对回执与原记录。不要把同一条记录作为全新任务重复提交。")]
        for i, (title, topic, body) in enumerate(articles):
            label = f"article-{i}"
            article = self.post("admin", label, "/articles", dict(title="【演示】" + title,
                category=topic, summary=body.split("。")[0], body=body, source="牧知本地演示 · 虚构工作流程"))
            if i < 2:
                self.post("admin", label + "-publish", f"/articles/{article}/publish", dict(reason="本地培训"))
        pens = [PEN]
        for i in (2, 3):
            pens.append(self.post("manager", f"pen-{i}", "/pens",
                        dict(houseId=HOUSE, name=f"演示{i}栏", code=f"DEMO-P{i}")))
        self.locations = []
        for i, pen in enumerate(pens, 1):
            batch = self.post("manager", f"batch-{i}", "/batches", dict(code=f"MZ-DEMO-0{i}"))
            loc = dict(batchId=batch, penId=pen)
            self.locations.append(loc)
            self.post("manager", f"stock-{i}", "/stock-events",
                      dict(target=dict(**loc, version=0), count=20+4*i, reason="演示批次入栏"))
            for j in (1, 2):
                tag = f"MZ-0{i}0{j}"
                animal = self.post("manager", tag, "/animals", dict(earTag=tag, locationVersion=1, **loc))
                if not self.done("manager", tag+"-weight"):
                    path = "/animals/" + animal
                    info = self.request("manager", ROOT + path)
                    self.post("manager", tag+"-weight", path+"/weights",
                              dict(kg=19+i*5+j/2, assignmentId=info["assignmentId"]), info["rowVersion"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--confirm-local-demo", action="store_true", required=True)
    parser.add_argument("--database", default="pighealth")
    parser.add_argument("--port", type=int, default=18080)
    args = parser.parse_args()
    story = Story(args.database, args.port)
    story.check_local()
    try:
        story.login()
        story.setup()
        print("New business commands:", story.created)
    finally:
        story.close()


if __name__ == "__main__":
    main()
