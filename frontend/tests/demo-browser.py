"""Read-only business walkthrough of the local demo. Requires Playwright and Chrome."""
import os
import re
from playwright.sync_api import sync_playwright, expect

COUNTS = {"admin": 10, "manager": 25, "vet": 20, "worker": 16}
port = os.environ.get("PIGHEALTH_DEMO_WEB_PORT", "5176")
if not re.fullmatch(r"[0-9]{4,5}", port) or not 1024 <= int(port) <= 65535:
    raise ValueError("A loopback development port is required")
URL = "http://127.0.0.1:" + port


def visit(browser, role):
    page = browser.new_page(viewport={"width": 1366, "height": 810})
    page.set_default_timeout(12000)
    errors = []
    page.on("pageerror", lambda error: errors.append(type(error).__name__))

    def inspect(response):
        if response.status >= 400 and "/api/" in response.url:
            if response.status == 401 and response.url.endswith("/me") and not authenticated:
                return
            errors.append((response.request.method, response.status))

    authenticated = False
    page.on("response", inspect)
    page.goto(URL.rstrip('/') + '/workspace')
    page.locator("input").first.fill("demo_" + role)
    page.locator("input").nth(1).fill("123.123")
    page.get_by_role("button", name="登录", exact=True).click()
    if role != "admin":
        # The worker can have more than one farm. Select the snapshot by its code.
        page.locator(".work-header .el-select").first.click()
        page.get_by_role("option", name=re.compile(r"DEMO_LOCAL\b")).click()
    menu = page.locator(".work-navigation .el-menu-item")
    expect(menu).to_have_count(COUNTS[role])
    authenticated = True
    labels = menu.all_inner_texts()
    assert ("智慧养殖大屏" in labels) == (role == "manager")
    assert ("文章管理" in labels) == (role == "admin")
    assert ("接诊队列" in labels) == (role == "vet")
    for title in labels:
        entry = page.get_by_role("menuitem", name=title, exact=True)
        expect(entry).not_to_have_class(re.compile(r"\bis-disabled\b"), timeout=30000)
        print(role, title, flush=True)
        entry.click()
        screen = title == "智慧养殖大屏"
        if screen:
            expect(page.locator(".ds-exit")).to_be_visible()
        else:
            expect(entry).to_have_class(re.compile(r"\bis-active\b"), timeout=15000)
        page.wait_for_load_state("networkidle")
        for width in (390, 1366):
            page.set_viewport_size({"width": width, "height": 810})
            page.wait_for_timeout(250)
            assert page.evaluate("document.documentElement.scrollWidth") <= width, (role, title, width)
        assert not errors, (role, title, errors)
        if screen:
            page.locator(".ds-exit").click()
        if title == "健康科普":
            page.get_by_role("button", name="阅读全文").first.click()
            expect(page.get_by_text("不能替代兽医", exact=False).first).to_be_visible()
            page.keyboard.press("Escape")
        if title == "病例与会诊":
            # The browser snapshot reopens PH-1 for a second round.
            row = page.locator(".case-row").filter(has=page.get_by_text("PH-1", exact=True))
            expect(row.get_by_text("第 2 轮", exact=True)).to_be_visible(timeout=15000)
            view = row.get_by_role("button", name="查看病例 PH-1", exact=True)
            view.click()
            expect(view).to_have_attribute("aria-current", "true")
        if title == "文章管理":
            page.get_by_role("button", name="查看详情").first.click()
            expect(page.get_by_text("文章详情", exact=True)).to_be_visible()
            page.keyboard.press("Escape")
    assert not errors, (role, errors)
    print(role, len(labels), "pages OK", flush=True)
    page.get_by_role("button", name="退出登录").click()
    expect(page.get_by_role("button", name="登录", exact=True)).to_be_visible()
    page.close()


if __name__ == "__main__":
    with sync_playwright() as playwright:
        chrome = playwright.chromium.launch(channel="chrome", headless=True)
        try:
            for account in COUNTS:
                visit(chrome, account)
        finally:
            chrome.close()
