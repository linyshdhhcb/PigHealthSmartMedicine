"""Local-only layout and visibility checks. All API replies are fictional, no writes."""
import json
import os
import re
from pathlib import Path
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright

origin = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/')
if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d+', origin):
    raise ValueError('Expected a loopback Vite URL')
shots = os.environ.get('PIGHEALTH_QA_SHOTS')
excerpt = ('分群后记录原栏和接收栏复点结果。到槽异常观察项用于登记同一批次中未随群采食的个体，'
           '不代表疾病诊断。复查时需对照耳标、栏位、观察时间和到槽数量。\n'
           '交接前，记录人和复核人应分别核对原始记录。如有差异，请在当班记录中注明原因。')
evidence = {'chunkId': 'chunk', 'sourceKey': 'QY-SOP-12', 'revision': 1, 'ordinal': 0,
            'title': '青禾晚班观察与物资台账演练规范', 'body': excerpt,
            'ranges': [{'markdownStart': 0, 'markdownEnd': len(excerpt)}]}
record = {'id': 'obs', 'entryId': 'obs', 'kind': 'DISEASE', 'title': '到槽异常观察项（模拟）',
          'code': 'QY-OBS', 'category': '行为观察', 'aliases': '单次到槽差异', 'revision': 1,
          'summary': '记录单次投料时未随群到槽的个体，供交接班时核对。', 'cautions': '仅用于演练，不能作为疾病诊断。',
          'valid': True, 'status': 'PUBLISHED', 'reviewer': '演练兽医', 'evidence': json.dumps([evidence]),
          'reviewReason': '已与演练资料核对，已注明仅作观察记录。', 'changeReason': '补充晚班观察记录的分类说明。'}
rows = [record, dict(record, id='old', entryId='old', valid=False, code='QY-AM', category='现场记录',
                     title='晨间巡检记录项（模拟）', aliases='早班巡检', status='ARCHIVED'),
        dict(record, id='other', entryId='other', title='交接班核对项（模拟）', category='班次交接',
             aliases='晚班复核', code='QY-PM')]


def styles(locator, *properties):
    return locator.first.evaluate("""(el, names) => {
        const css = getComputedStyle(el)
        return names.map(name => css[name])
    }""", properties)


def check(browser, width, dark, admin):
    page = browser.new_page(viewport={'width': width, 'height': 1100 if width > 760 else 844},
                            service_workers='block', reduced_motion='reduce')
    page.set_default_timeout(10000)
    errors = []
    user = {'id': 'user', 'login': 'QA', 'sessionId': 'test', 'admin': admin, 'contextVersion': 1,
            'expiresAt': '2099-01-01T00:00:00Z'}
    if not admin:
        user['spaceId'] = 'farm'
    base = '/platform' if admin else '/farms/farm'
    fixtures = {
        '/me': {'user': user, 'spaces': [] if admin else [{'id': 'farm', 'code': 'QA', 'name': '测试猪场'}],
                'bindings': [] if admin else [{'role': 'WORKER'}]},
        '/me/profile': {'accountId': 'user', 'rowVersion': 1, 'displayName': '演练账号'},
        base + '/inbox-counts': {'pending': 0, 'unread': 0},
        '/farms/farm/directory': {'houses': [], 'pens': []},
        '/platform/dashboard': {'jobs': [], 'farms': [], 'tasks': {'items': []}, 'asOf': '2026-12-27T00:00:00Z'},
        '/platform/model-profiles': [],
        '/platform/catalog-entries': rows, '/farms/farm/diseases': rows, '/farms/farm/medicines': [],
        '/farms/farm/diseases/obs': record, '/farms/farm/diseases/old': rows[1],
    }

    def api(route):
        path = urlsplit(route.request.url).path.removeprefix('/api/v1')
        if route.request.method == 'GET':
            if path in ('/farms/farm/dashboard', '/farms/farm/diseases/other'):
                return route.fulfill(status=403, json={'code': 'ACTION_FORBIDDEN'})
            if path in fixtures:
                return route.fulfill(content_type='application/json', body=json.dumps(fixtures[path]))
        errors.append((route.request.method, path))
        route.abort()

    page.route(re.compile(r'^(?!' + re.escape(origin) + '/)https?://'), lambda route: route.abort())
    page.route(origin + '/api/**', api)
    page.on('pageerror', lambda exc: errors.append(str(exc)))
    page.goto(origin.rstrip('/') + '/workspace')
    page.evaluate("dark => document.documentElement.classList.toggle('dark', dark)", dark)
    typography = ('fontFamily', 'fontSize', 'fontWeight')
    button_style = ('height', 'borderRadius', 'paddingInlineStart', 'backgroundColor', 'color')
    if admin:
        board = page.locator('.board')
        expect(board.locator('.metrics strong')).to_have_count(4)
        reference = {
            'title': styles(board.locator('h1'), *typography),
            'action': styles(board.locator('.filters button.el-button--primary'), *button_style),
            'gap': styles(board, 'rowGap'),
            'actions': styles(board.locator('.shortcuts'), 'columnGap'),
            'radius': styles(board.locator('header'), 'borderRadius'),
            'card': styles(board.locator('.el-card'), 'borderRadius', 'borderTopWidth'),
        }
    page.get_by_role('menuitem', name='疾病与兽药', exact=True).click()
    listing = page.locator('.catalog-list')
    items = listing.locator('article' if width <= 760 else '.el-table__row')
    expect(items).to_have_count(3)
    if admin:
        heading = page.locator('.catalog-page .mz-page-heading')
        assert reference['title'] == styles(heading.locator('h1'), *typography)
        assert reference['action'] == styles(heading.locator('button.el-button--primary'), *button_style)
        assert reference['gap'] == styles(page.locator('.catalog-page'), 'rowGap')
        assert reference['actions'] == styles(heading.locator('.mz-action-group'), 'columnGap')
        assert reference['radius'] == styles(heading, 'borderRadius')
        assert reference['card'] == styles(listing, 'borderRadius', 'borderTopWidth')
        if width <= 760:
            assert listing.locator('.el-select').bounding_box()['height'] >= 44
    expect(listing.get_by_text('编码', exact=True)).to_have_count(int(width > 760))
    assert page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
    drawer = page.get_by_role('dialog')
    theme = 'dark' if dark else 'light'

    def shot(target, name):
        if shots and admin:
            target.screenshot(animations='disabled', path=Path(shots) / f'{name}-{width}-{theme}.png')

    def view(code):
        items.filter(has_text=code).get_by_role('button', name='查看详情').click()

    def close():
        page.keyboard.press('Escape')
        expect(drawer).not_to_be_visible()

    shot(page, 'list')
    query = page.get_by_placeholder('名称、别名或编码')
    query.fill('没有这样的条目')
    expect(listing.get_by_text('暂无匹配条目')).to_be_visible()
    query.fill('单次到槽')
    expect(items).to_have_count(1)
    trigger = items.first.get_by_role('button', name='查看详情')
    trigger.focus()
    expect(trigger).to_be_focused()
    trigger.press('Enter')
    expect(drawer.locator('.catalog-evidence blockquote')).to_have_text(excerpt)
    expect(drawer.locator('.mz-section-title svg').first).to_be_visible()
    expect(drawer.locator('.mz-facts')).to_have_count(2 if admin else 1)
    expect(drawer.get_by_text('演练兽医')).to_have_count(int(admin))
    expect(drawer.get_by_role('button', name='创建新版')).to_have_count(int(admin))
    assert drawer.locator('.el-drawer__body').evaluate('e => e.scrollWidth <= e.clientWidth + 1')
    shot(drawer, 'detail')
    drawer.get_by_role('button', name='全屏', exact=True).click()
    drawer.get_by_role('button', name='还原窗口', exact=True).click()
    close()
    query.clear()
    view('QY-AM')
    expect(drawer).to_contain_text('依据已变更或撤回')
    expect(drawer.locator('blockquote')).to_have_count(0)
    expect(drawer).not_to_contain_text(record['summary'])
    close()
    if not admin:
        view('QY-PM')
        expect(page.locator('.catalog-page .el-alert')).to_contain_text('当前角色无此权限')
        expect(drawer).not_to_be_visible()
    assert not errors, errors
    page.close()
    print(f'Passed width={width} dark={dark} admin={admin}', flush=True)


with sync_playwright() as pw:
    chrome = pw.chromium.launch(channel='chrome', headless=True)
    for size in (1366, 390):
        for night in (False, True):
            check(chrome, size, night, True)
        check(chrome, size, size == 390, False)
    chrome.close()
