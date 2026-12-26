"""Run against local Vite. All API responses are synthetic, with no login or writes."""
import os
import re
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright

origin = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/')
if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d+', origin):
    raise ValueError('Expected a loopback Vite URL')


def check(browser, width, dark, reduced):
    page = browser.new_page(viewport={'width': width, 'height': 844}, service_workers='block')
    page.emulate_media(reduced_motion='reduce' if reduced else 'no-preference')
    page.set_default_timeout(12000)
    errors, roles = [], []
    denied = False
    fixtures = {
        '/me': {
            'user': {'id': 'user', 'login': 'QA', 'sessionId': 'test', 'spaceId': 'farm',
                     'admin': False, 'contextVersion': 1, 'expiresAt': '2099-01-01T00:00:00Z'},
            'spaces': [{'id': 'farm', 'code': 'QA', 'name': '测试猪场'}], 'bindings': roles,
        },
        '/me/profile': {'accountId': 'user', 'rowVersion': 1, 'displayName': '测试用户'},
        '/farms/farm/inbox-counts': {'pending': 0, 'unread': 0},
        '/farms/farm/directory': {'houses': [], 'pens': []},
        '/farms/farm/dashboard': {
            'asOf': '2026-12-26T00:00:00Z', 'from': '2026-12-01', 'to': '2026-12-26',
            'timezone': 'Asia/Shanghai', 'houses': [], 'tasks': {'items': []},
            'inspections': {'total': 2, 'timely': 1},
            'incidents': {'total': 1, 'unassigned': 1, 'supplements': 0},
            'acceptance': {'total': 0, 'median': None, 'pending': 1},
            'reviews': {'total': 0, 'overdue': 0},
        },
    }

    def api(route):
        path = urlsplit(route.request.url).path.removeprefix('/api/v1')
        if route.request.method != 'GET' or path not in fixtures:
            errors.append((route.request.method, path))
            return route.abort()
        if path == '/me' and not roles:
            return route.fulfill(status=401, json={})
        if path.endswith('/dashboard') and denied:
            return route.fulfill(status=403, json={'code': 'ACTION_FORBIDDEN'})
        route.fulfill(json=fixtures[path])

    page.route(re.compile(r'^(?!' + re.escape(origin) + '/)https?://'), lambda route: route.abort())
    page.route(origin + '/api/**', api)
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.add_init_script("""window.moves = []
        document.addEventListener('transitionrun', e => {
            if (e.propertyName !== 'transform') return
            if (e.target.matches('.sign-in h2 span')) moves.push('title')
            if (e.target.matches('.board .shortcut-move')) moves.push('shortcuts')
            if (e.target.closest('.shortcut-order')) moves.push('order')
            if (e.target.matches('.metrics strong')) moves.push(e.target.textContent)
            if (e.target.matches('.work-navigation') && e.pseudoElement === '::after') moves.push('nav')
        })""")

    def open_page():
        page.goto(origin)
        page.evaluate("dark => document.documentElement.classList.toggle('dark', dark)", dark)

    def check_moves(*expected, optional=False):
        # Vue enters on the second frame. Let transitions finish before reversing the action.
        moves = page.evaluate("""async () => {
            for (let i = 0; i < 4; i++) await new Promise(requestAnimationFrame)
            await Promise.allSettled(document.getAnimations()
                .filter(a => a.transitionProperty === 'transform').map(a => a.finished))
            return moves.splice(0)
        }""")
        if moves or not optional:
            assert set(moves) == (set() if reduced else set(expected)), (expected, moves)
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')

    button = lambda label: page.get_by_role('button', name=label, exact=True)
    item = lambda label: page.get_by_role('menuitem', name=label, exact=True)
    open_page()
    expect(page.locator('.sign-in h2')).to_be_visible()
    check_moves('title', optional=True)
    button('激活账号 / 忘记密码').click()
    expect(page.locator('.sign-in h2')).to_have_text('激活账号或重置密码')
    expect(button('设置密码')).to_be_disabled()
    check_moves('title')
    button('返回登录').press('Enter')
    expect(page.locator('.sign-in h2')).to_have_text('登录牧知')
    expect(button('激活账号 / 忘记密码')).to_be_focused()
    expect(button('登录')).to_be_disabled()
    check_moves()

    roles.append({'role': 'WORKER'})
    open_page()
    expect(page.locator('.metrics strong')).to_have_count(4, timeout=15000)
    expect(item('成员与分工')).to_have_count(0)
    expect(item('接诊队列')).to_have_count(0)
    expect(page.get_by_role('radiogroup', name='首页快捷入口排序')).to_have_count(0)
    check_moves('50.0%', '1', '暂无样本', '0')
    # Only the changed metric should move. Pressing Enter updates it instantly.
    inspections = fixtures['/farms/farm/dashboard']['inspections']
    inspections['timely'] = 2
    button('刷新概览').click()
    expect(button('按时完成率 100.0%')).to_be_enabled()
    check_moves('100.0%')
    inspections['timely'] = 1
    button('刷新概览').press('Enter')
    expect(button('按时完成率 50.0%')).to_be_enabled()
    check_moves()
    denied = True
    button('刷新概览').click()
    page.get_by_text('当前角色无此权限', exact=True).wait_for()
    expect(page.locator('.metrics strong')).to_have_count(0)

    denied = False
    roles.append({'role': 'FARM_MANAGER'})
    open_page()
    expect(page.locator('.metrics strong')).to_have_count(4, timeout=15000)
    expect(item('成员与分工')).to_have_count(1)
    check_moves('50.0%', '1', '暂无样本', '0')
    first = page.locator('.board header button').first
    expect(first).to_have_text('智慧养殖大屏')
    page.get_by_text('养殖', exact=True).click()
    expect(first).to_have_text('今日巡检')
    check_moves('shortcuts', 'order')
    page.keyboard.press('ArrowLeft')
    expect(first).to_have_text('智慧养殖大屏')
    expect(page.get_by_role('radio', name='管理', exact=True)).to_be_focused()
    check_moves()

    item('场舍').click()
    expect(page.locator('.mz-page-heading h1')).to_have_text('场舍')
    check_moves('nav', optional=True)  # The previous item may be outside the scrolled menu.
    item('栏位').click()
    expect(page.locator('.mz-page-heading h1')).to_have_text('栏位')
    check_moves('nav')
    item('场舍').press('Enter')
    expect(page.locator('.mz-page-heading h1')).to_have_text('场舍')
    expect(item('场舍')).to_be_focused()
    expect(item('场舍')).to_have_attribute('aria-current', 'page')
    expect(item('场舍')).to_have_css('outline-style', 'solid')
    assert item('场舍').evaluate("""item => {
        const nav = item.parentElement.getBoundingClientRect(), box = item.getBoundingClientRect()
        return box.left >= nav.left - 1 && box.right <= nav.right + 1
    }""")
    check_moves()
    assert not errors, errors
    page.close()
    print(f'Passed width={width} dark={dark} reduced={reduced}', flush=True)


with sync_playwright() as pw:
    chrome = pw.chromium.launch(channel='chrome', headless=True)
    for width, dark in [(1366, False), (390, True)]:
        check(chrome, width, dark, reduced=False)
        check(chrome, width, not dark, reduced=True)
    chrome.close()
