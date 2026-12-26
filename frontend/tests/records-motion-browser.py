"""Local Chrome regression for command receipts, directory reads and device removal."""
import os
import re
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright

origin = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/')
if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d+', origin):
    raise ValueError('Expected a loopback Vite URL')


def check(browser, width, reduced):
    page = browser.new_page(viewport={'width': width, 'height': 844}, service_workers='block')
    page.emulate_media(reduced_motion='reduce' if reduced else 'no-preference')
    page.set_default_timeout(12000)
    errors, pending, writes = [], [], []
    farm, old, added, other = [f'00000000-0000-4000-8000-{i:012d}' for i in range(1, 5)]
    base = '/farms/' + farm
    houses = [{'id': old, 'code': 'H01', 'name': '原有场舍', 'enabled': True, 'rowVersion': 1}]
    expires = '2099-01-01T00:00:00Z'
    devices = [{'id': key, 'deviceKey': name, 'channel': 'WEB', 'expiresAt': expires}
               for key, name in [('remote', '模拟设备'), ('current', '本机浏览器')]]
    fixtures = {
        '/me': {'user': {'id': 'user', 'login': 'QA', 'sessionId': 'current', 'spaceId': farm,
                         'admin': False, 'contextVersion': 1, 'expiresAt': expires},
                'spaces': [{'id': farm, 'name': '测试猪场', 'code': 'QA'}],
                'bindings': [{'role': 'FARM_MANAGER'}]},
        '/me/profile': {'accountId': 'user', 'rowVersion': 1, 'displayName': '测试用户'},
        base + '/inbox-counts': {'pending': 0, 'unread': 0},
        base + '/directory': {'houses': houses, 'pens': []},
        base + '/members': [], base + '/invitations': [],
        '/me/sessions': devices, '/me/wechat-bindings': [], '/me/reminders': {'channels': []},
        '/me/managed-farms': [], '/me/farm-changes': [],
    }
    denied = True

    def api(route):
        method = route.request.method
        path = urlsplit(route.request.url).path.removeprefix('/api/v1')
        if method == 'GET' and path in fixtures:
            if path == base + '/directory' and not writes:
                pending.append(route)  # Let the browser render while the first read is outstanding.
                return
            # Playwright drops the default JSON content type for empty arrays.
            return route.fulfill(json=fixtures[path], content_type='application/json')
        writes.append((method, path))
        if method == 'POST' and path == base + '/houses':
            body = route.request.post_data_json
            # Another row appeared on the same read. Only the receipt ID should be highlighted.
            houses.extend([{'id': added, 'code': body['code'], 'name': body['name'], 'enabled': True, 'rowVersion': 1},
                           {'id': other, 'code': 'H03', 'name': '同步场舍', 'enabled': True, 'rowVersion': 1}])
            return route.fulfill(json=added)
        for house in houses:
            if method == 'POST' and path == base + '/houses/' + house['id'] + '/disable':
                if denied:
                    return route.fulfill(status=403, json={'code': 'ACTION_FORBIDDEN'})
                house.update(enabled=False, rowVersion=2)
                return route.fulfill(json=house['id'])
        if method == 'DELETE' and path == '/me/sessions/remote':
            if denied:
                pending.append(route)
                return
            devices.pop(0)
            return route.fulfill(status=204)
        errors.append((method, path))
        route.abort()

    page.route(re.compile(r'^(?!' + re.escape(origin) + '/)https?://'), lambda route: route.abort())
    page.route(origin + '/api/**', api)
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.add_init_script("""window.feedback = []
        window.shifts = []
        window.entries = []
        document.addEventListener('transitionrun', e => {
            if (e.propertyName === 'transform' && e.target.matches('.pair')) entries.push(e.target.className)
        })
        document.addEventListener('animationstart', e => {
            const row = e.target.closest('tr.mz-row-added, tr.mz-row-updated')
            if (row) feedback.push(row.querySelector('td').textContent.trim())
            if (e.animationName === 'mz-fill-gap') shifts.push(e.target.textContent)
        })""")
    records = page.locator('.work-records')
    marked = records.locator('tr.mz-row-added, tr.mz-row-updated')
    dialog = page.locator('.mz-overlay-dialog:visible')
    confirm = dialog.get_by_role('button', name='确认', exact=True)
    row = lambda text: records.locator('tbody tr').filter(has_text=text)

    def disable(code, keyboard=False):
        row(code).get_by_role('button', name='停用', exact=True).click()
        dialog.locator('textarea').fill('测试停用')
        if keyboard:
            confirm.press('Enter')
        else:
            confirm.click()

    def highlight(code, kind, keyboard=False):
        expect(records.locator('tr.mz-row-' + kind)).to_contain_text(code)
        expect(marked).to_have_count(1)
        seen = page.evaluate("""async () => {
            for (let i = 0; i < 4; i++) await new Promise(requestAnimationFrame)
            return feedback.splice(0)
        }""")
        assert set(seen) == (set() if reduced or keyboard else {code}), (code, seen)
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
        expect(dialog).to_have_count(0)

    page.goto(f'{origin}/#work/{farm}/houses/{old}')
    skeleton = page.locator('.work-records[aria-busy="true"] .el-skeleton')
    expect(skeleton).to_be_visible(timeout=15000)
    assert skeleton.evaluate('el => getComputedStyle(el).animationName') == ('none' if reduced else 'mz-reading')
    assert len(pending) == 1
    pending.pop().fulfill(json=fixtures[base + '/directory'])
    expect(row('H01')).to_be_visible()
    expect(records.locator('.el-skeleton')).to_be_hidden()
    expect(marked).to_have_count(0)

    disable('H01')
    expect(dialog.get_by_text('当前角色无此权限')).to_be_visible()
    expect(marked).to_have_count(0)
    expect(row('H01')).to_contain_text('停用')
    dialog.get_by_role('button', name='取消').click()
    expect(dialog).to_have_count(0)
    denied = False
    trigger = page.get_by_role('button', name='新建场舍', exact=True)
    trigger.hover()
    page.mouse.down()
    assert trigger.evaluate("""async el => {
        await Promise.allSettled(el.getAnimations().map(a => a.finished))
        return getComputedStyle(el).transform !== 'none'
    }""") == (not reduced)
    page.mouse.up()
    dialog.get_by_label('编码').click()
    ring = dialog.locator('.el-input').first
    assert ring.evaluate("""el => getComputedStyle(el,'::after').transitionDuration""") == ('0s' if reduced else '0.14s')
    dialog.get_by_label('编码').fill('H02')
    dialog.get_by_label('名称').fill('新增场舍')
    confirm.click()
    highlight('H02', 'added')
    expect(row('H03')).to_be_visible()
    disable('H02')
    highlight('H02', 'updated')
    expect(row('H02')).to_contain_text('启用')
    disable('H03', keyboard=True)
    highlight('H03', 'updated', keyboard=True)
    expect(marked).to_have_count(0)

    page.get_by_role('menuitem', name='登录设备', exact=True).click()
    remote = row('模拟设备')
    remove = remote.get_by_role('button', name='移除设备', exact=True)
    removed = page.get_by_text('已移除设备', exact=True)
    denied = True
    remove.click()
    expect(remote.locator('button.is-loading')).to_have_count(1)
    expect(row('本机浏览器').locator('button.is-loading')).to_have_count(0)
    pending.pop().fulfill(status=403, json={'code': 'ACTION_FORBIDDEN'})
    expect(page.locator('.work-content').get_by_text('当前角色无此权限', exact=True)).to_be_visible()
    expect(remove).to_be_enabled()
    expect(remote).to_have_count(1)
    expect(removed).to_have_count(0)
    denied = False
    remove.click()
    expect(removed).to_be_visible()
    expect(remote).to_have_count(0)
    expect(row('本机浏览器')).to_be_visible()
    moved = page.evaluate("""async () => {
        for (let i = 0; i < 4; i++) await new Promise(requestAnimationFrame)
        return shifts
    }""")
    assert len(moved) == (0 if reduced else 1) and all('本机浏览器' in text for text in moved)

    # Adding/removing a local form item must not submit a command.
    page.get_by_role('menuitem', name='待接受邀请', exact=True).click()
    page.get_by_role('button', name='邀请成员', exact=True).click()
    for label, count, motion in [('添加授权', 2, 'mz-entry-enter-active'), ('移除', 1, 'mz-entry-move')]:
        dialog.get_by_role('button', name=label, exact=True).first.click()
        expect(dialog.locator('.pair')).to_have_count(count)
        seen = page.evaluate("""async () => {
            for (let i = 0; i < 5; i++) await new Promise(requestAnimationFrame)
            await Promise.allSettled(document.getAnimations().filter(a => a.transitionProperty === 'transform')
                .map(a => a.finished))
            return entries.splice(0)
        }""")
        assert not seen if reduced else any(motion in entry for entry in seen), seen
    assert page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
    assert len(writes) == 6 and not errors, (writes, errors)
    page.close()
    print(f'Record feedback passed at {width}px, reduced={reduced}', flush=True)


with sync_playwright() as pw:
    chrome = pw.chromium.launch(channel='chrome', headless=True)
    for width in (1366, 390):
        for reduced in (False, True):
            check(chrome, width, reduced)
    chrome.close()
