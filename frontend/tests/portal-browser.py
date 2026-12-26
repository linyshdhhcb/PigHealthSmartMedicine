"""Run with --isolated-5721 against a disposable, loopback-only Web fixture.

Creates synthetic ordinary accounts. Never pass an existing login or connect to a live farm.
"""
import argparse
import json
import re
import secrets
from urllib.parse import parse_qs, urlsplit
from uuid import uuid4

from playwright.sync_api import Error as PlaywrightError, expect, sync_playwright

ORIGIN = "http://127.0.0.1:5721"
API = ORIGIN + "/api/v1"
ASK = API + "/me/knowledge-answers"
HISTORY = API + "/me/portal-conversations"
STREAM = HISTORY + "/stream"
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
    headers = {"X-PigHealth-Web": "1", "Origin": ORIGIN, "Accept": "text/event-stream, application/json"}
    for denial in (page.context.request.get(HISTORY, headers=headers),
                   page.context.request.post(STREAM, headers=headers, data={
                       "question": QUESTION, "requestId": str(uuid4()), "version": 0})):
        check(denial.status == 401, "anonymous history access")
        denial.dispose()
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
    return account, password, headers


def isolation(page, headers, generated):
    def history(client, h):
        response = client.get(HISTORY, headers=h)
        check(response.ok and "no-store" in response.headers["cache-control"], "expected private list")
        return response.json()

    first = page.context.request
    check(not history(first, headers), "fresh reader should have no history")
    if generated:
        page.get_by_placeholder("请输入你的问题").fill("母猪没奶要观察哪些变化？")
        with page.expect_response(lambda r: r.url == STREAM) as open_stream:
            button(page, "发送").click()
        check(open_stream.value.ok, "expected the stream to open")
        with page.expect_response(lambda r: r.url.startswith(HISTORY + "/streams/") and
                                  r.request.method == "DELETE") as stopped:
            button(page, "停止生成").click()
        check(stopped.value.status == 204, "stop was rejected")
        expect(page.locator(".ask-stream")).to_have_count(0)
        button(page, "新建对话").click()
    payload = {"conversationId": None, "version": 0, "question": "不要读取本场工作台", "requestId": str(uuid4())}
    for _ in range(2):
        result = first.post(STREAM, headers=headers, data=payload)
        check(result.ok and "event: completed" in result.text(), "new turn or replay failed")
    rows = history(first, headers)
    check(len(rows) == 1 and rows[0]["turnCount"] == 1, "duplicate or cancelled turn persisted")
    mine = rows[0]
    url = HISTORY + "/" + mine["id"]
    other = page.context.browser.new_context(viewport={"width": 390, "height": 844}, service_workers="block")
    other.route("**/*", lambda route: route.continue_() if route.request.url.startswith(ORIGIN + "/") else route.abort())
    try:
        second = other.new_page()
        visit(second, REGISTER)
        _, _, h = signup(second)
        check(not history(other.request, h), "second user saw another reader's history")
        button(second, "历史会话").click()
        expect(second.locator(".ask-history-item")).to_have_count(0)
        attempts = [
            other.request.get(url, headers=h),
            other.request.patch(url, headers=h, data={"title": "无权修改", "version": mine["version"]}),
            other.request.post(STREAM, headers=h, data={**payload, "conversationId": mine["id"],
                                                       "version": mine["version"]}),
            other.request.delete(url + "?version=" + str(mine["version"]), headers=h),
        ]
        check(all(r.status == 404 and payload["question"] not in r.text() for r in attempts),
              "foreign history read, rename, append or delete did not fail closed")
        check(not history(other.request, h), "denied operations changed the other user's account")
        check(history(first, headers) == rows, "owner's data changed after denied request")
        sign_out(second)
    finally:
        other.close()
    button(page, "刷新历史").click()
    page.locator(".ask-history-item", has_text=payload["question"]).click()
    expect(page.locator(".ask-turn")).to_have_count(1)
    page.set_viewport_size({"width": 320, "height": 844})
    fits(page)
    button(page, "历史会话").click()
    fits(page)
    page.set_viewport_size({"width": 1366, "height": 900})
    stale = first.patch(url, headers=headers, data={"title": "过期改名", "version": mine["version"] + 1})
    check(stale.status == 409, "stale edit was not refused")
    button(page, "删除会话").click()
    button(page, "确认删除").click()
    expect(page.locator(".ask-history-item")).to_have_count(0)
    check(not history(first, headers) and first.get(url, headers=headers).status == 404,
          "history reappeared after delete or cancel")
    sign_out(page)
    print("Two ordinary accounts, isolation, version checks, replay and deletion passed.", flush=True)


def check_citations(turn, answer):
    references = {item["key"]: item for item in answer["references"]}
    marker = re.compile(r"\[(K\d+)\]")
    keys = marker.findall(answer["answer"])
    check(set(keys) == set(references), "citation keys and sources disagree")
    expect(turn.locator("p")).to_have_text(marker.sub("", answer["answer"]))
    icons = turn.locator("p .ask-citation")
    sources = turn.locator(".ask-references a, .ask-references button")
    expect(icons).to_have_count(len(keys))
    expect(sources).to_have_count(len(references))
    def check_link(link, ref):
        expect(link.locator("svg")).to_be_visible()
        if ref["kind"] != "PUBLICATION":
            section = "diseases" if ref["kind"] == "DISEASE" else "medicines"
            expect(link).to_have_attribute("href", f'/{section}/{ref["slug"]}')

    for index, key in enumerate(keys):
        icon = icons.nth(index)
        check_link(icon, references[key])
        check(references[key]["title"] in (icon.get_attribute("aria-label") or ""),
              "citation icon does not identify its source")
    for index, ref in enumerate(references.values()):
        source = sources.nth(index)
        check_link(source, ref)
        expect(source).to_have_text(ref["title"])


def ask(page, question, mode):
    page.get_by_placeholder("请输入你的问题", exact=False).fill(question)
    with page.expect_response(lambda r: r.url == STREAM and r.request.method == "POST", timeout=90000) as sent:
        button(page, "发送").click()
    check(sent.value.ok, "question rejected for ordinary user")
    check("text/event-stream" in sent.value.headers["content-type"] and
          "no-store" in sent.value.headers["cache-control"], "unsafe streaming response")
    frames = [event.splitlines() for event in sent.value.body().decode().split("\n\n") if event.strip()]
    events = [(block[0].split(":", 1)[1].strip(), json.loads(block[1].split(":", 1)[1])) for block in frames]
    check(events[0][0] == "stage" and events[-1][0] == "completed", "stream interrupted")
    answer = events[-1][1]["turn"]["answer"]
    if mode == "GENERATED":
        draft = "".join(data["text"] for name, data in events if name == "delta")
        check(draft == answer["answer"], "draft and completed answer disagree")
    check(answer["mode"] == mode and bool(answer["answer"]), "unexpected answer mode")
    check_citations(page.locator(".ask-turn").last, answer)
    if mode == "GENERATED":
        check(bool(answer["references"]), "generated answer missing citations")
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
    ref = page.locator(f'.ask-turn p .ask-citation[href="{DISEASE}"]').first
    ref.wait_for()
    for width in (390, 320, 1366):
        page.set_viewport_size({"width": width, "height": 860})
        fits(page)
    ref.focus()
    ref.press("Enter")
    page.wait_for_url(ORIGIN + DISEASE)
    page.get_by_role("heading", name="仔猪腹泻", exact=True).first.wait_for()
    page.go_back()
    page.wait_for_url(ORIGIN + "/ask")
    expect(page.locator(".ask-turn")).to_have_count(1)
    button(page, "重命名").click()
    page.get_by_label("会话标题", exact=True).fill("观察问题回顾")
    button(page, "保存").click()
    row = page.locator(".ask-history-item", has_text="观察问题回顾")
    row.wait_for()
    button(page, "新建对话").click()
    expect(page.locator(".ask-turn")).to_have_count(0)
    row.click()
    expect(page.locator(".ask-turn")).to_have_count(1)
    check_citations(page.locator(".ask-turn").first, result)
    more = ask(page, "那还有哪些表现要特别注意？", mode)
    check(any(r["slug"] == "piglet-diarrhea" for r in more["references"]), "failed to resume previous subject")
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
    row.click()
    expect(page.locator(".ask-turn")).to_have_count(4)
    button(page, "删除会话").click()
    button(page, "确认删除").click()
    expect(row).to_have_count(0)
    expect(page.locator(".ask-turn")).to_have_count(0)
    result = ask(page, "什么是兽药休药期？", mode)
    check(any(r["kind"] == "MEDICINE" and r["slug"] == "withdrawal-period"
              for r in result["references"]), "missing medication reference")
    page.locator('.ask-references a[href="/medicines/withdrawal-period"]').first.wait_for()
    if handbook:
        result = ask(page, "到槽数量应核对什么？", mode)
        check(any(ref["kind"] == "PUBLICATION" for ref in result["references"]), "missing public document")
        with page.expect_response(lambda r: "/me/knowledge-passages/" in r.url) as passage:
            page.locator(".ask-turn").last.locator("p button.ask-citation").first.click()
        check(passage.value.ok and "no-store" in passage.value.headers["cache-control"], "unexpected cache policy")
        expect(page.locator(".portal-passage")).to_contain_text("到槽数量")
        page.keyboard.press("Escape")
        expect(page.locator(".portal-passage")).to_have_count(0)
    button(page, "删除会话").click()
    button(page, "确认删除").click()
    expect(page.locator(".ask-turn")).to_have_count(0)
    sign_out(page)
    print("Streaming, citations, follow-up, rename, new session, resume, delete and sign-out passed.", flush=True)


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
    parser.add_argument("--isolation", action="store_true", help="Use two ordinary readers and check ownership and replay")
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
            account, password, headers = signup(page)
            if args.isolation:
                isolation(page, headers, args.generated)
            else:
                member(page, account, password, "GENERATED" if args.generated else "RETRIEVAL", args.handbook)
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
