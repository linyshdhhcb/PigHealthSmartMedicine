"""Exercise login against loopback Vite with synthetic API responses only."""
import os
import re
import secrets
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright

origin = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/')
if not __debug__ or not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d+', origin):
    raise ValueError('Expected a loopback Vite URL and enabled Python assertions')


def fill_secret(field, value):
    try:
        field.fill(value)
    except Exception:
        # Playwright fill timeouts can include the literal value.
        raise RuntimeError('输入合成凭据失败，已省略内容') from None


def check_scene(page):
    def expect_motion(state):
        page.wait_for_function("""state => {
            const layers = document.querySelector('.pasture').getAnimations({subtree: true})
            return state === 'static' ? !layers.length :
                layers.length > 0 && layers.every(layer => layer.playState === state)
        }""", arg=state)

    def background():
        return page.locator('.panorama').evaluate('node => getComputedStyle(node).backgroundImage')

    expect_motion('running')
    page.get_by_role('button', name='暂停牧场动画').click()
    expect_motion('paused')
    current = background()
    switch = page.get_by_role('button', name='切换牧场昼夜')
    switch.click()
    assert background() != current
    expect_motion('paused')
    switch.click()
    assert background() == current
    page.get_by_role('button', name='播放牧场动画').press('Enter')
    expect_motion('running')
    page.emulate_media(reduced_motion='reduce')
    expect_motion('static')
    expect(page.get_by_role('button', name='暂停牧场动画')).to_be_hidden()
    page.emulate_media(reduced_motion='no-preference')
    expect_motion('running')


def check(page):
    session = {'sessionId': 'test', 'expiresAt': '2099-01-01T00:00:00Z'}
    fixtures = {
        '/me': {'user': {**session, 'id': 'user', 'login': 'QA_user', 'admin': False,
                         'contextVersion': 1}, 'spaces': [], 'bindings': []},
        '/me/profile': {'accountId': 'user', 'rowVersion': 1, 'displayName': '测试用户'},
        '/me/inbox-counts': {'pending': 0, 'unread': 0},
        '/review-assignments': [{'id': 'task', 'title': '合成资料', 'revision': 1,
                                 'sourceKey': 'QA', 'expiresAt': session['expiresAt']}],
    }
    errors, writes, artwork = [], [], []
    login, reset = '/auth/web-sessions', '/auth/password-resets'
    allow_reset = allow_login = signed_in = False

    def intercept(route):
        nonlocal signed_in
        req = route.request
        path = urlsplit(req.url).path
        if not req.url.startswith(origin + '/'):
            errors.append('unexpected origin')
            return route.abort()
        if req.method == 'GET' and not path.startswith('/api'):
            if req.resource_type == 'image' and path.startswith('/brand/login/'):
                artwork.append(path)
            return route.continue_()
        path = path.removeprefix('/api/v1')
        if req.method == 'GET' and path == '/me' and not signed_in:
            return route.fulfill(status=401, json={})
        if req.method == 'GET' and signed_in and path in fixtures:
            return route.fulfill(json=fixtures[path])
        if req.method == 'POST' and path in (login, reset):
            writes.append(path)
            if path == reset:
                if allow_reset:
                    return route.fulfill(status=204)
                return route.fulfill(status=400, json={'code': 'INVALID_CHALLENGE'})
            if not allow_login:
                return route.fulfill(status=401, json={'code': 'INVALID_CREDENTIALS'})
            signed_in = True
            return route.fulfill(status=201, json=session)
        errors.append('unexpected API request')
        route.abort()

    page.route('**/*', intercept)
    page.on('pageerror', lambda error: errors.append(type(error).__name__))
    page.set_default_timeout(15000)
    page.emulate_media(reduced_motion='no-preference')
    page.goto(origin.rstrip('/') + '/workspace')
    expect(page.locator('.sign-in')).to_be_visible()
    check_scene(page)
    button = lambda label: page.get_by_role('button', name=label, exact=True)
    account = page.get_by_placeholder('请输入账号')
    password = page.get_by_placeholder('请输入密码')
    account.fill('QA_user')
    fill_secret(password, secrets.token_urlsafe(16))
    password.press('Enter')
    expect(page.get_by_text('账号或密码错误，或账号不可用')).to_be_visible()
    expect(page.locator('.live')).to_have_count(0)

    button('激活账号 / 忘记密码').click()
    code = page.get_by_placeholder('由平台管理员提供')
    new_password = page.get_by_placeholder('至少 12 个字符')
    assert not new_password.input_value()
    value = secrets.token_urlsafe(16)
    fill_secret(code, secrets.token_urlsafe(16))
    fill_secret(new_password, value)
    button('设置密码').click()
    expect(page.get_by_text('激活码无效或已过期')).to_be_visible()
    expect(page.locator('.live')).to_have_count(0)

    allow_reset = True
    fill_secret(code, secrets.token_urlsafe(16))
    button('设置密码').click()
    expect(button('登录')).to_be_disabled()
    assert not password.input_value()
    expect(account).to_have_value('QA_user')
    assert writes == [login, reset, reset] and not signed_in
    assert artwork, 'Expected login art on the signed-out page'

    allow_login = True
    fill_secret(password, value)
    button('登录').click()
    expect(page.locator('.work-header .profile-name')).to_have_text('测试用户', timeout=15000)
    expect(page.locator('.sign-in')).to_have_count(0)

    artwork.clear()
    page.reload()
    expect(page.locator('.work-header .profile-name')).to_have_text('测试用户', timeout=15000)
    page.wait_for_load_state('networkidle')
    assert not artwork, 'Signed-in reload downloaded login art'
    assert writes == [login, reset, reset, login]
    assert not errors, errors


with sync_playwright() as pw:
    chrome = pw.chromium.launch(channel='chrome', headless=True)
    check(chrome.new_page(service_workers='block'))
    chrome.close()
    print('Passed scene controls, login, password reset and signed-in reload')
