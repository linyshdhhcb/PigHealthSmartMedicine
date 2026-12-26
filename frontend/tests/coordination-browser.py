"""Run against a local Vite server with synthetic, in-memory session data."""
import json
import os
from playwright.sync_api import sync_playwright

origin = os.getenv('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/')
with sync_playwright() as browser:
    chrome = browser.chromium.launch(channel='chrome', headless=True)
    for width in (1366, 390):
        p = chrome.new_page(viewport={'width':width,'height':900})
        p.set_default_timeout(7000)
        errors = []
        p.on('pageerror', lambda err:errors.append(str(err)))
        p.route('**/api/v1/**', lambda r:r.abort())
        p.goto(origin+'/tests/coordination-browser.html'+('' if width>400 else '?dark'))
        def click(label):
            p.get_by_role('button',name=label,exact=True).click()
        def sent():
            return json.loads(p.locator('output').text_content())
        p.get_by_text('猪场启停申请',exact=False).click()
        click('邀请演练')
        field = p.get_by_placeholder('请输入已登记账号')
        field.fill('caretaker')
        p.get_by_role('button',name='定位已有成员').wait_for()
        assert p.get_by_role('button',name='确认',exact=True).is_disabled()
        click('定位已有成员')
        p.get_by_text('existing',exact=True).wait_for()
        assert not sent()
        click('示例场 · 申请冻结')
        click('确认')
        assert not sent()
        p.locator('.el-dialog:visible textarea').fill('合成演练')
        click('确认')
        p.locator('.el-dialog:visible').wait_for(state='hidden')
        assert sent()[0]['path']=='/me/farm-changes/farm/freeze'
        p.get_by_text('工作交接 ·',exact=False).click()
        click('撤回')
        assert sent()[1]['path'].endswith('/work-transfers/t1/cancel')
        assert p.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
        click('详情')
        p.get_by_text('previous',exact=False).wait_for()
        click('催办待接诊上报')
        p.locator('.el-dialog:visible textarea').fill('提醒当前接诊人员')
        click('确认')
        p.locator('.el-dialog:visible').wait_for(state='hidden')
        assert sent()[2]['path'].endswith('/work-items/id/nudge') and sent()[2]['version']==9
        assert not errors, errors
        # An inaccessible incident cannot supply a stale detail. Preserve the originating inbox on reload.
        farm = '00000000-0000-4000-8000-000000000001'
        work = '00000000-0000-4000-8000-000000000002'
        p.goto(origin+'/tests/coordination-browser.html?workspace#work/'+farm+'/center/'+work)
        click('查看业务详情')
        p.wait_for_url('**/incidents/00000000-0000-4000-8000-000000000003')
        p.reload()
        click('返回统一待办')
        p.get_by_text('现场复核',exact=False).first.wait_for()
        assert '#work/' not in p.url
        assert not errors, errors
        print('coordination',width,'pass')
        p.close()
    chrome.close()
