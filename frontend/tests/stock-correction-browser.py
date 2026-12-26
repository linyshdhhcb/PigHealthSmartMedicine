"""Synthetic pages only. No account, external service, or real database required."""
import os
import json
from playwright.sync_api import sync_playwright

url = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/') + '/tests/stock-correction-browser.html?'
with sync_playwright() as pw:
    browser = pw.chromium.launch(channel='chrome', headless=True)
    for width, theme in [(1366, ''), (390, 'dark')]:
        page = browser.new_page(viewport={'width': width, 'height': 840})
        page.set_default_timeout(6000)
        errors = []
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.route('**/api/v1/**', lambda route: route.abort())
        button = lambda name: page.get_by_role('button', name=name, exact=True)
        commands = lambda: json.loads(page.locator('output').text_content())
        def assert_width():
            assert page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
        page.goto(url + theme)
        page.get_by_text('1 项待指定',exact=False).wait_for()
        button('首次入库前设阈值').click()
        modal = page.locator('.el-dialog:visible')
        modal.locator('.el-select').click()
        page.get_by_role('option').first.click()
        page.get_by_placeholder('与实际入库一致，如瓶、盒、mL').fill('盒')
        page.get_by_placeholder('非负数，最多三位小数').fill('2')
        button('保存阈值').click()
        page.get_by_text('药品和单位已有库存分组',exact=False).wait_for()
        assert commands()==[]
        page.get_by_placeholder('与实际入库一致，如瓶、盒、mL').fill('瓶')
        button('保存阈值').click()
        modal.wait_for(state='hidden')
        first = commands()[0]
        assert first['version']==0 and first['body']['medicineEntryId']=='entry' and first['body']['unit']=='瓶'
        page.get_by_role('tab',name='批次台账').click()
        button('更多操作').click()
        for name in ('入库','出库'):
            assert page.get_by_role('menuitem',name=name,exact=True).is_disabled()
        assert page.get_by_role('menuitem',name='盘点').is_enabled()
        page.keyboard.press('Escape')
        assert_width()
        page.goto(url + theme + '&animals')
        page.locator('.el-select').first.click()
        page.get_by_role('option').first.click()
        button('更正名称与历史').click()
        page.get_by_placeholder('填写正确的场舍名称').fill('新名称')
        button('确认更正').click()
        page.get_by_text('请填写不同的更正值及原因').wait_for()
        assert commands()==[]
        modal.locator('textarea').fill('测试更正')
        button('确认更正').click()
        modal.wait_for(state='hidden')
        assert commands()[0]['path'].endswith('/corrections/HOUSE/house')
        button('T-001').click()
        for name, target, value in [('更正耳标与历史','TAG/pig','T-002'), ('更正与历史','WEIGHT/sample','15.25'), ('更正关联与历史','CASE/link','VOID')]:
            button(name).click()
            if value!='VOID':
                modal.locator('input').fill(value)
            modal.locator('textarea').fill('合成原因')
            button('确认更正').click()
            modal.wait_for(state='hidden')
            event=commands()[-1]
            assert event['path'].endswith('/corrections/'+target) and event['version']==2 and event['body']['replacement']==value
        assert_width()
        assert not errors, errors
        page.close()
        print('OK',width)
    browser.close()
