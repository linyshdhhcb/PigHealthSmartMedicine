"""Build the local V96 story on V96 or V97 through real Web sessions and production commands."""
import argparse
from collections import Counter
from contextlib import ExitStack
import importlib
from pathlib import Path
import re
import uuid
import traceback
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright, expect, Error as PlaywrightError
import psycopg2

ROOT = Path(__file__).resolve().parents[2]
MODULES = ("field", "content", "farm", "work", "east")
ROLES = {"admin", "vet", "worker", "consult", "manager"}


def check(ok, message):
    if not ok:
        raise RuntimeError(message)


def setting(name):
    values = [x.split("=", 1)[1].strip().strip("\"'") for x in
              (ROOT / "deploy/.env").read_text("utf-8-sig").splitlines() if x.startswith(name+"=")]
    check(len(values) == 1 and values[0], "Check local development configuration")
    return values[0]


def demo_password():
    # The documented fixture password only. Never inspect human credentials.
    line = next(x for x in (ROOT / "README.md").read_text("utf8").splitlines() if x.startswith("| demo_manager |"))
    return line.split("|")[3].strip()


class Demo:
    farm = "a2740000-0000-4000-8000-000000000010"
    house, pen = farm[:-2]+"12", farm[:-2]+"13"

    def __init__(self, db, port, browser):
        self.db, self.browser = db, browser
        self.origin = f"http://127.0.0.1:{port}"
        self.pages, self.headers, self.stats = {}, {}, Counter()
        counts = self.rows("""select (select max(version::int) from flyway_schema_history where success),
           (select count(*) from farm where id=%s and code='DEMO_LOCAL' and status='ACTIVE'),
           (select count(*) from identity_binding),
           (select count(*) from reminder_subscription where revoked_at is null),
           (select count(*) from wechat_once where state='WAITING'),
           (select count(*) from account where login_norm=any(%s) and enabled),
           (select count(*) from account), (select count(*) from farm),
           (select count(*) from farm where code='QY-EAST' and status='ACTIVE'),
           current_database()""", (self.farm, ["demo_"+k for k in ROLES]))[0]
        check(counts[0] in (96, 97) and counts[1:] == (1, 0, 0, 0, 5, 5, 2, 1, db.info.dbname),
              "Expected the two local farms and five accounts without bindings or deliveries")
        if counts[0] == 97:
            check(self.rows("""select not exists(select from public.portal_conversation)
                               and not exists(select from public.portal_turn)""") == [(True,)],
                  "Personal portal history must be empty before demo replay")

    def rows(self, sql, params=()):
        with self.db.cursor() as cur:
            cur.execute(sql, params or None)
            return cur.fetchall()

    def page(self, role):
        check(role in ROLES, "Unknown local role")
        if role in self.pages:
            return self.pages[role]
        p = self.browser.new_page(viewport={"width": 1600, "height": 980},
                                  reduced_motion="reduce", service_workers="block")
        p.set_default_timeout(30000)
        p.route("**/*", lambda r: r.continue_() if r.request.url.startswith(self.origin + "/") else r.abort())
        p.goto(self.origin+"/workspace", wait_until="domcontentloaded", timeout=60000)
        check(p.url.startswith(self.origin+"/"), "Expected local browser")
        login = "demo_"+role
        p.get_by_placeholder("请输入账号").fill(login)
        p.get_by_placeholder("请输入密码").fill(demo_password())
        with p.expect_response(lambda r: r.url.endswith("/auth/web-sessions") and r.request.method=="POST") as res:
            p.get_by_role("button", name="登录", exact=True).click()
        check(res.value.ok, f"Local {role} login failed ({res.value.status})")
        sid = str(uuid.UUID(res.value.json()["sessionId"]))
        check(self.rows("""select a.login_norm from device_session s join account a on a.id=s.account_id
             where s.id=%s and s.revoked_at is null and s.channel='WEB'""", (sid,)) == [(login,)],
              "Web backend is not connected to the intended demo database")
        self.pages[role] = p
        self.headers[role] = {"X-PigHealth-Web":"1", "Origin":self.origin, "X-Web-Session-Id":sid,
                              "X-Context-Version":"1"}
        p.locator(".work-space").wait_for()
        if role != "admin":
            p.locator(".work-space").click()
            with p.expect_response(lambda r: r.url.endswith("/me/context") and r.request.method=="PUT") as resp:
                p.get_by_role("option").filter(has_text="DEMO_LOCAL").click()
            check(resp.value.ok, "Could not enter local farm")
            info = resp.value.json()["user"]
            check(info["spaceId"] == self.farm, "Wrong farm")
            self.headers[role]["X-Context-Version"] = str(info["contextVersion"])
            expect(p.locator(".work-space")).to_contain_text("DEMO_LOCAL")
        p.wait_for_load_state("networkidle")
        def observe(r):
            path = urlsplit(r.url).path
            if (r.ok and r.request.method in {"POST","PUT","PATCH","DELETE"}
                    and path.startswith("/api/v1/") and not path.startswith(("/api/v1/auth/", "/api/v1/me/context"))):
                self.stats["ui/"+role] += 1
        p.on("response", observe)
        return p

    def api(self, role, method, path, body=None, version=1, key=None):
        check(path.startswith(("/farms/", "/platform/", "/me/", "/me?", "/catalog/", "/catalog-reviews/")) or path=="/me",
              "Expected relative business path")
        p = self.page(role)
        headers = {**self.headers[role], "Idempotency-Key":str(key or uuid.uuid4()),
                   "Content-Type":"application/json"}
        if version is not None:
            headers["If-Match"] = f'"{version}"'
        r = p.context.request.fetch(self.origin+"/api/v1"+path, method=method, headers=headers,
                                    data=body, max_redirects=0, timeout=30000)
        try:
            data = r.json() if r.body() else None
            if not r.ok:
                code = data.get("code") if isinstance(data, dict) else "UNEXPECTED"
                raise RuntimeError(f"{role} {method} {path.split('?')[0]} HTTP {r.status} {code}")
            if method != "GET":
                self.stats["api/"+role] += 1
            return data
        finally:
            r.dispose()

    def get(self, role, path):
        return self.api(role, "GET", path)

    def post(self, role, path, body=None, version=1):
        return self.api(role, "POST", path, body, version)

    def close(self):
        failed = []
        for role, page in self.pages.items():
            try:
                response = page.context.request.delete(self.origin+"/api/v1/auth/web-sessions/current",
                            headers={**self.headers[role], "Idempotency-Key":str(uuid.uuid4())}, max_redirects=0)
                if not response.ok:
                    failed.append(role)
                response.dispose()
            except PlaywrightError:
                failed.append(role)
            finally:
                page.context.close()
        check(not failed, f"Session cleanup failed for {failed}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--only", choices=MODULES)
    parser.add_argument("--confirm-demo", action="store_true", required=True)
    args = parser.parse_args()
    if not re.fullmatch("[a-z0-9_]{1,26}", args.tag) or args.tag=="seed" or not 5711 <= args.port <= 5799:
        parser.error("Dedicated local demo copy and port required")
    name = "muzhi_qa_demo_rich96_"+args.tag
    with ExitStack() as stack:
        db = psycopg2.connect(host="127.0.0.1", port=15432, user="pighealth", dbname=name,
                              password=setting("DB_PASSWORD"), connect_timeout=4)
        db.set_session(readonly=True, autocommit=True)
        stack.callback(db.close)
        pw = stack.enter_context(sync_playwright())
        browser = pw.chromium.launch(channel="chrome", headless=True)
        stack.callback(browser.close)
        for module in ([args.only] if args.only else MODULES):
            d = Demo(db, args.port, browser)
            print("Starting", module, flush=True)
            try:
                importlib.import_module(module).run(d)
                print(module, dict(d.stats), flush=True)
            finally:
                d.close()


if __name__ == "__main__":
    try:
        main()
    except PlaywrightError as exc:
        trace = [f"{Path(f.filename).name}:{f.lineno}" for f in traceback.extract_tb(exc.__traceback__)
                 if Path(f.filename).parent == Path(__file__).parent]
        detail = next((line for line in str(exc).splitlines() if "waiting for " in line and "locator" in line.lower()), "")
        raise SystemExit(f"{' > '.join(trace)} {str(exc).splitlines()[0][:100]} {detail[:150]}") from None
    except psycopg2.Error as exc:
        raise SystemExit(f"Database check failed ({exc.pgcode or 'connection'})") from None
