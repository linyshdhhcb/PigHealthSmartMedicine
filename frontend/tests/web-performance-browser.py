"""Cold-page benchmark for a loopback Vite production preview and disposable demo API.

See docs/engineering/v96-web-performance.md. The password comes only from the process.
"""
import argparse
import json
import os
import re
from statistics import median
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright


PORT = int(os.environ['PIGHEALTH_WEB_PREVIEW_PORT'])
ORIGIN = f'http://127.0.0.1:{PORT}'
if (not __debug__ or not 10000 <= PORT <= 65535 or not os.environ.get('PIGHEALTH_QA_PASSWORD')
        or not re.fullmatch(r'muzhi_qa_demo_[a-z0-9_]+', os.environ.get('PIGHEALTH_QA_WRITE', ''))):
    raise RuntimeError('Check demo environment before starting')


def sample(browser, *, check=False, worker=False):
    context = browser.new_context(viewport={'width': 1366, 'height': 810})
    page = context.new_page()
    page.set_default_timeout(20000)
    faults, api = [], []

    def response(res):
        path = urlsplit(res.url).path
        if res.status >= 400 and not (path.endswith('/me') and res.status == 401 and not api):
            faults.append(res.status)
        if path.startswith('/api/'):
            api.append(path.rsplit('/', 1)[-1])

    page.on('response', response)
    page.on('pageerror', lambda err: faults.append(type(err).__name__))
    page.route(re.compile(r'^https?://(?!127\.0\.0\.1:' + str(PORT) + '/)'), lambda route: route.abort())
    cdp = context.new_cdp_session(page)
    cdp.send('Network.enable')
    cdp.send('Network.emulateNetworkConditions', {
        'offline': False, 'latency': 40, 'downloadThroughput': 1250000, 'uploadThroughput': 1250000})
    page.add_init_script("""window.clickTime = 0
        document.addEventListener('click', () => window.clickTime = performance.now(), true)""")
    metrics = {}

    def ready(selector, step):
        marker = page.wait_for_function("""selector => {
          const node = document.querySelector(selector)
          if (!node || !node.getClientRects().length) return false
          return { ms: Math.round(performance.now() - window.clickTime) }
        }""", arg=selector)
        metrics[step] = marker.json_value()['ms']

    try:
        if worker:
            page.route('**/api/v1/me', lambda route: route.abort(), times=1)
        page.goto(ORIGIN.rstrip('/') + '/workspace', wait_until='commit')
        if worker:
            retry = page.get_by_role('button', name='重新验证', exact=True)
            retry.wait_for()
            assert page.locator('.live:visible,.sign-in:visible').count() == 0
            retry.click()
        ready('.sign-in input', 'login')
        page.wait_for_load_state('networkidle')
        metrics.update(page.evaluate("""() => {
          const resources = performance.getEntriesByType('resource')
          const scripts = resources.filter(e => e.name.endsWith('.js'))
          return { loginJS: scripts.reduce((n, e) => n + e.decodedBodySize, 0),
            loginResources: resources.length, loginBytes: resources.reduce((n,e) => n + e.encodedBodySize, 0) }
        }"""))
        if check:
            assert not page.evaluate("performance.getEntriesByType('resource').some(e => e.name.includes('WorkspaceView-'))")
        page.locator('input').first.fill('demo_worker' if worker else 'demo_manager')
        page.locator('input').nth(1).fill(os.environ['PIGHEALTH_QA_PASSWORD'])
        page.get_by_role('button', name='登录', exact=True).click()
        ready('.work-header .el-select', 'personal')
        page.wait_for_load_state('networkidle')
        page.locator('.work-header .el-select').first.click()
        page.get_by_role('option', name=re.compile(r'DEMO_LOCAL\b')).click()
        ready('.metrics strong', 'dashboard')
        page.wait_for_load_state('networkidle')
        api.clear()
        for step, title in [('inspection', '健康巡检'), ('incident', '异常上报')]:
            page.get_by_role('menuitem', name=title, exact=True).click()
            ready('.field .el-table__body tr', step)
            page.wait_for_load_state('networkidle')
            assert title == page.locator('.field h1').inner_text().strip()
        metrics['api'] = api.copy()
        assert 'inspection-tasks' in api and 'incidents' in api
        if worker:
            assert page.get_by_role('button', name='分派兽医', exact=True).count() == 0
            assert page.get_by_text('兽医值班', exact=True).count() == 0
            assert page.get_by_role('menuitem', name='接诊队列', exact=True).count() == 0
            page.get_by_role('button', name='临时上报', exact=True).click()
            panel = page.locator('.el-dialog:visible').last
            panel.locator('.el-select').first.wait_for()
            assert api.count('directory') == 1 and 'duty-candidates' not in api
            page.get_by_role('button', name='保存草稿并关闭', exact=True).click()
            panel.wait_for(state='hidden')
            page.route('**/api/v1/me', lambda route: route.abort(), times=1)
            page.reload()
            retry.wait_for()
            assert page.locator('.live:visible,.sign-in:visible').count() == 0
            retry.click()
            page.locator('.work-header .el-select').first.wait_for()
            print('Verified network recovery and worker role boundaries', flush=True)
        elif check:
            assert sorted(api) == ['incidents', 'inspection-tasks']
            assert not page.evaluate("performance.getEntriesByType('resource').some(e => e.name.endsWith('.wasm'))")
            def click(title):
                page.get_by_role('button', name=title, exact=True).first.click()
            for width in (390, 1366):
                page.set_viewport_size({'width': width, 'height': 810})
                page.wait_for_timeout(300)
                assert page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
            api.clear()
            click('临时上报')
            panel = page.locator('.el-dialog:visible').last
            panel.locator('.el-select').first.click()
            page.get_by_role('option').filter(has_text='QY-2612-B').first.click()
            assert api == ['directory']
            click('保存草稿并关闭')
            panel.wait_for(state='hidden')
            api.clear()
            page.get_by_role('menuitem', name='健康巡检', exact=True).click()
            page.get_by_text('巡检计划', exact=True).first.click()
            click('新建计划')
            panel.locator('.el-select').first.click()
            page.get_by_role('option').filter(has_text='QY-2612-B').first.click()
            panel.locator('.el-select').nth(1).click()
            page.get_by_role('option').filter(has_text='demo_worker').first.click()
            assert api.count('directory') == api.count('duty-candidates') == 1
            click('取消')
            panel.wait_for(state='hidden')
            page.reload()
            page.locator('.work-header .el-select').first.wait_for()
            page.get_by_role('menuitem', name='工作台', exact=True).click()
            page.locator('.metrics strong').first.wait_for()
            print('Verified both widths, report, roster, session reload and dashboard', flush=True)
        page.get_by_role('button', name='退出登录', exact=True).click()
        page.locator('.sign-in input').first.wait_for()
        assert not faults
        return metrics
    finally:
        context.close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--check', action='store_true', help='Exercise form options, permissions and retry')
    args = parser.parse_args()
    with sync_playwright() as pw:
        chrome = pw.chromium.launch(channel='chrome', headless=True)
        try:
            print('Chrome', chrome.version, flush=True)
            if args.check:
                sample(chrome, check=True)
                sample(chrome, check=True, worker=True)
                raise SystemExit(0)
            warm = sample(chrome)
            print('warm', json.dumps(warm), flush=True)
            results = []
            for _ in range(5):
                results.append(sample(chrome))
                print(json.dumps(results[-1]), flush=True)
            print('median', json.dumps({k: median(row[k] for row in results)
                                        for k in warm if k != 'api'}))
        except Exception as error:
            import traceback
            print(type(error).__name__, [r.lineno for r in traceback.extract_tb(error.__traceback__)
                                         if r.filename == __file__])
            raise SystemExit(1) from None
        finally:
            chrome.close()
