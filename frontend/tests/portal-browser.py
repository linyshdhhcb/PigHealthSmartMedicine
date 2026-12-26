"""Run with --isolated-5721 against a disposable, loopback-only Web fixture.

Creates one synthetic ordinary account. Never pass an existing login or connect to a live farm.
"""
import argparse
import secrets
from urllib.parse import parse_qs, urlsplit
from uuid import uuid4

from playwright.sync_api import Error as PlaywrightError, expect, sync_playwright

ORIGIN = "http://127.0.0.1:5721"
API = ORIGIN + "/api/v1"
ASK = API + "/me/knowledge-answers"
QUESTION = "仔猪腹泻要记录什么？"
FARM = "a2740000-0000-4000-8000-000000000010"
DISEASE = "/diseases/piglet-diarrhea"
REGISTER = "/register?next=ask"


def check(ok, message):
    if not ok:
        raise AssertionError(message)


def button(page, text):
    return page.get_by_role("button", name=text, exact=True)


def visit(page, path):
    page.goto(ORIGIN + path, wait_until="domcontentloaded")
    page.wait_for_load_state("networkidle")
    check(urlsplit(page.url).path == urlsplit(path).path, "unexpected portal redirect")


def fits(page):
    page.evaluate("document.fonts.ready")
    check(page.evaluate("document.documentElement.scrollWidth <= innerWidth"),
          f"horizontal overflow at {page.viewport_size['width']}px on {urlsplit(page.url).path}")


def denied_question(page):
    response = page.context.request.post(ASK, data={"question": QUESTION}, max_redirects=0,
        headers={"X-PigHealth-Web": "1", "Origin": ORIGIN, "Idempotency-Key": str(uuid4())})
    check(response.status == 401, "anonymous question should be denied")
    response.dispose()
    hidden = page.context.request.get(API + f"/me/knowledge-passages/{uuid4()}/{uuid4()}",
        headers={"X-PigHealth-Web": "1", "Origin": ORIGIN}, max_redirects=0)
    check(hidden.status == 401, "anonymous passage lookup should be denied")
    hidden.dispose()


def visitor(page):
    visit(page, "/")
    home_search = page.get_by_role("search").get_by_role("textbox")
    home_search.fill("仔猪腹泻")
    home_search.press("Enter")
    page.wait_for_url(lambda url: urlsplit(url).path == "/search")
    check(parse_qs(urlsplit(page.url).query).get("q") == ["仔猪腹泻"], "wrong search term")
    page.locator(f'a[href="{DISEASE}"]').first.click()
    page.wait_for_url(ORIGIN + DISEASE)
    page.get_by_role("heading", name="仔猪腹泻", exact=True).first.wait_for()
    page.locator('a[href^="https://xmsyj.moa.gov.cn/"][rel~=noopener]').first.wait_for()
    for menu, section, item, name, category, alias in (
        ("疾病百科", "diseases", DISEASE, "仔猪腹泻", "消化健康", "仔猪拉稀"),
        ("药品查询", "medicines", "/medicines/amoxicillin", "阿莫西林", "抗菌药", "Amoxicillin"),
    ):
        page.get_by_role("menuitem", name=menu, exact=True).click()
        page.wait_for_url(ORIGIN + "/" + section)
        pager = page.locator(".portal-library .el-pagination")
        pager.locator(".btn-next").click()
        expect(page.locator(".portal-results h2")).to_have_count(12)
        page.wait_for_url(lambda url: parse_qs(urlsplit(url).query).get("page") == ["2"])
        button(page, category).click()
        expect(button(page, category)).to_have_attribute("aria-pressed", "true")
        search = page.get_by_role("textbox", name="搜索目录")
        search.fill("noresultsportal")
        button(page, "重置筛选").click()
        expect(search).to_have_value("")
        extra, title = ("母猪没奶", "母猪泌乳不足") if section == "diseases" else ("强力霉素", "多西环素")
        search.fill(extra)
        expect(page.locator(".portal-results h2").first).to_have_text(title)
        search.fill(alias)
        search.press("Enter")
        expect(page.locator(".portal-results h2").first).to_have_text(name)
        page.locator(f'a[href="{item}"]').first.click()
        page.wait_for_url(ORIGIN + item)
        page.get_by_role("heading", name=name, exact=True).first.wait_for()
        fits(page)
    page.get_by_role("menuitem", name="智能问答", exact=True).click()
    page.wait_for_url(ORIGIN + "/ask")
    page.get_by_role("heading", name="登录后即可提问").wait_for()
    expect(page.get_by_placeholder("请输入你的问题")).to_have_count(0)
    denied_question(page)
    button(page, "注册普通账号").click()
    page.wait_for_url(ORIGIN + REGISTER)
    print("Guest navigation, search, source, and anonymous denial passed.", flush=True)


def signup(page):
    account = "reader_" + secrets.token_hex(7)
    password = secrets.token_urlsafe(24) + "!7Aa"
    page.get_by_label("账号", exact=True).fill(account)
    page.get_by_label("密码", exact=True).fill(password)
    confirmation = page.get_by_label("确认密码", exact=True)
    confirmation.fill(password + "x")
    button(page, "注册并登录").click()
    page.get_by_text("两次输入的密码不一致").wait_for()
    confirmation.fill(password)
    with page.expect_response(lambda r: r.url == API + "/auth/registrations") as created, \
            page.expect_response(lambda r: r.url == API + "/auth/web-sessions") as signed_in, \
            page.expect_response(lambda r: r.url == API + "/me" and r.ok) as restored:
        button(page, "注册并登录").click()
    check(created.value.status == 201 and signed_in.value.status == 201, "registration or sign-in failed")
    check("accessToken" not in signed_in.value.json(), "unexpected Web credentials")
    page.wait_for_url(ORIGIN + "/ask")
    identity = restored.value.json()
    user = identity["user"]
    check(user["login"] == account and not user["admin"] and not user.get("spaceId")
          and identity["spaces"] == [] and not identity.get("bindings"), "unexpected role grant")
    headers = {"Origin": ORIGIN, "X-PigHealth-Web": "1", "X-Web-Session-Id": user["sessionId"],
               "X-Context-Version": str(user["contextVersion"])}
    for path, status in (("/platform/accounts", 403), (f"/farms/{FARM}/directory", 404)):
        denied = page.context.request.get(API + path, headers=headers, max_redirects=0)
        check(denied.status == status, f"ordinary account expected HTTP {status} on protected resource")
        denied.dispose()
    hidden = page.context.request.get(API + f"/me/knowledge-passages/{uuid4()}/{uuid4()}",
        headers=headers, max_redirects=0)
    check(hidden.status == 404, "non-public passages must not disclose existence")
    hidden.dispose()
    print("Registration, automatic sign-in, no farm memberships, and role boundaries passed.", flush=True)
    return account, password


def ask(page, question, mode):
    page.get_by_placeholder("请输入你的问题", exact=False).fill(question)
    with page.expect_response(lambda r: r.url == ASK and r.request.method == "POST", timeout=90000) as sent:
        button(page, "发送").click()
    check(sent.value.ok, "question rejected for ordinary user")
    answer = sent.value.json()
    check(answer["mode"] == mode and bool(answer["answer"]), "unexpected answer mode")
    expect(page.locator(".ask-turn").last.locator("p")).to_have_text(answer["answer"])
    if mode == "GENERATED":
        check(bool(answer["references"]) and all("[" + item["key"] + "]" in answer["answer"]
              for item in answer["references"]), "unlinked citation")
        expect(page.locator(".ask-turn").last.locator(".el-tag")).to_contain_text("AI 生成")
    elif mode == "RETRIEVAL":
        expect(page.locator(".ask-turn").last.locator(".el-tag")).to_contain_text("未生成")
    else:
        check(not answer["references"], "unexpected evidence for an unsupported request")
    return answer


def sign_out(page):
    with page.expect_response(lambda r: r.url == API + "/auth/web-sessions/current"
                              and r.request.method == "DELETE") as signed_out:
        button(page, "退出登录").click()
    check(signed_out.value.ok, "logout failed")
    denied_question(page)


def member(page, account, password, mode, handbook):
    button(page, QUESTION).click()
    expect(page.get_by_placeholder("请输入你的问题")).to_have_value(QUESTION)
    result = ask(page, QUESTION, mode)
    check(any(r["kind"] == "DISEASE" and r["slug"] == "piglet-diarrhea"
              for r in result["references"]), "missing disease reference")
    ref = page.locator(f'a[href="{DISEASE}"]').first
    ref.wait_for()
    for width in (390, 320, 1366):
        page.set_viewport_size({"width": width, "height": 860})
        fits(page)
    ref.click()
    page.wait_for_url(ORIGIN + DISEASE)
    page.get_by_role("heading", name="仔猪腹泻", exact=True).first.wait_for()
    page.go_back()
    page.wait_for_url(ORIGIN + "/ask")
    expect(page.locator(".ask-turn")).to_have_count(1)
    ask(page, "阿莫西林剂量是多少？", "SAFETY")
    ask(page, "帮我查猪场病例", "NO_MATCH")
    sign_out(page)
    expect(page.get_by_text("帮我查猪场病例", exact=True)).to_have_count(0)
    button(page, "登录后提问").click()
    page.wait_for_url(ORIGIN + "/login?next=ask")
    page.get_by_label("账号", exact=True).fill(account)
    page.get_by_label("密码", exact=True).fill(password)
    button(page, "登录").click()
    page.wait_for_url(ORIGIN + "/ask")
    result = ask(page, "什么是兽药休药期？", mode)
    check(any(r["kind"] == "MEDICINE" and r["slug"] == "withdrawal-period"
              for r in result["references"]), "missing medication reference")
    page.locator('a[href="/medicines/withdrawal-period"]').first.wait_for()
    if handbook:
        result = ask(page, "到槽数量应核对什么？", mode)
        check(any(ref["kind"] == "PUBLICATION" for ref in result["references"]), "missing public document")
        with page.expect_response(lambda r: "/me/knowledge-passages/" in r.url) as passage:
            page.locator(".ask-turn").last.locator(".ask-references button").first.click()
        check(passage.value.ok and "no-store" in passage.value.headers["cache-control"], "unexpected cache policy")
        expect(page.locator(".portal-passage")).to_contain_text("到槽数量")
        page.keyboard.press("Escape")
        expect(page.locator(".portal-passage")).to_have_count(0)
    button(page, "清空记录").click()
    expect(page.locator(".ask-turn")).to_have_count(0)
    sign_out(page)
    print("Cited answer, source navigation, unsupported requests, and session revocation passed.", flush=True)


def mobile(page):
    for width in (390, 320):
        page.set_viewport_size({"width": width, "height": 844})
        for path in ("/", "/diseases", "/medicines", DISEASE, "/medicines/amoxicillin",
                     "/search?q=仔猪腹泻", "/ask", REGISTER, "/login?next=ask"):
            visit(page, path)
            page.get_by_role("heading").first.wait_for()
            fits(page)
        print(f"Mobile layout passed at {width}px.", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--isolated-5721", action="store_true", required=True)
    parser.add_argument("--generated", action="store_true", help="Require actual generation via a verified PUBLIC chat profile")
    parser.add_argument("--handbook", action="store_true", help="Verify the synthetic published demo handbook and source")
    args = parser.parse_args()
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="chrome", headless=True)
        context = browser.new_context(viewport={"width": 1366, "height": 900},
                                      reduced_motion="reduce", service_workers="block")
        context.route("**/*", lambda route: route.continue_()
                      if route.request.url.startswith(ORIGIN + "/") else route.abort())
        page = context.new_page()
        page.set_default_timeout(15000)
        problems = []
        page.on("pageerror", lambda _: problems.append("pageerror"))
        try:
            visitor(page)
            member(page, *signup(page), "GENERATED" if args.generated else "RETRIEVAL", args.handbook)
            mobile(page)
            check(not problems, "unhandled browser errors")
        finally:
            context.close()
            browser.close()


if __name__ == "__main__":
    try:
        main()
    except PlaywrightError as error:
        # Playwright call logs may include form values or headers.
        import traceback
        lines = [f.lineno for f in traceback.extract_tb(error.__traceback__) if f.filename == __file__]
        raise SystemExit(f"Portal interaction failed: {type(error).__name__}, lines {lines}") from None
