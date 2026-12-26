"""Run against local Vite with synthetic component data only."""
import json
import os
from playwright.sync_api import sync_playwright

url = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/') + '/tests/operations-browser.html?'
with sync_playwright() as pw:
    browser = pw.chromium.launch(channel='chrome', headless=True)
    for width, theme in [(1366, ''), (390, 'dark')]:
        page = browser.new_page(viewport={'width': width, 'height': 800})
        page.set_default_timeout(9000)
        errors, files = [], []
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.on('download', lambda f: files.append(f))
        page.goto(url + theme)
        button = lambda name: page.get_by_role('button', name=name, exact=True)
        button('环境设备 · 1 台超时').click()
        page.get_by_text('1 台设备疑似离线', exact=False).wait_for()
        button('定位栏位').click()
        page.locator('.el-drawer:visible').wait_for(state='hidden')
        button('健康预警').click()
        assert button('确认已核实').is_disabled()
        page.get_by_placeholder('填写转办原因、核实依据或误报原因').fill('测试核实')
        assert button('转交主诊').is_disabled()
        page.get_by_placeholder('同日同位置异常关联的在办病例号').fill('QA-1')
        button('转交主诊').click()
        page.get_by_text('已关联病例并转交主诊兽医').wait_for()
        page.get_by_placeholder('填写转办原因、核实依据或误报原因').fill('核实')
        button('确认已核实').click()
        page.keyboard.press('Escape')
        page.locator('.el-drawer:visible').wait_for(state='hidden')
        button('退供').click()
        assert button('登记退供').is_disabled()
        page.locator('section input').nth(0).fill('1')
        page.locator('section input').nth(1).fill('合成测试')
        button('登记退供').click()
        button('召回批号').click()
        page.locator('section input').first.fill('测试召回')
        button('核对召回').click()
        button('取消').last.click()
        page.locator('.el-message-box:visible').wait_for(state='hidden')
        actions = json.loads(page.locator('output').inner_text())
        assert actions[-1]['receiptId'] == 'original' and actions[-1]['action'] == 'RETURN'
        assert len(actions) == 3 and actions[0]['caseNo'] == 'QA-1'
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
        page.goto(url + theme + '&case')
        with page.expect_download() as download:
            button('导出结案摘要').click()
        data = json.loads(download.value.path().read_text(encoding='utf-8'))
        assert data['caseNo'] == 'QA-1' and 'PRIVATE' not in str(data)
        page.goto(url + theme + '&case&revoked')
        button('导出结案摘要').click()
        page.get_by_text('病例状态或访问权限已变化', exact=False).wait_for()
        page.goto(url + theme + '&model')
        button('调用记录').click()
        page.get_by_text('本页可核算小计 ¥0.00001962',exact=False).wait_for()
        page.goto(url + theme + '&library')
        button('主题与有效期').click()
        modal = page.locator('.el-dialog:visible')
        assert button('保存').is_disabled()
        modal.get_by_role('textbox').first.fill('健康巡检')
        button('保存').click()
        page.get_by_text('健康巡检 · 2030-01-01').wait_for()
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
        assert len(files) == 1 and not errors, errors
        print(width, 'ok')
        page.close()
    browser.close()