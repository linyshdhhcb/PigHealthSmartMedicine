"""Real Chrome, real UI, disposable V96 database with the V92 browser demo only.

Set PIGHEALTH_WEB_URL and PIGHEALTH_QA_API_PORT to a dedicated loopback instance,
PIGHEALTH_QA_PASSWORD to its demo password and PIGHEALTH_QA_WRITE to the name
of the fresh muzhi_qa_demo_* database. Never point the web proxy at a shared DB.
This test changes business records. Run once per fresh snapshot.
Use --check-medicine to exercise just the two refresh-and-open workflows.
"""
import os
import re
import sys
from datetime import datetime, timedelta
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright


def launch(pw):
    global browser, web, api_port, tag, pages, faults, writes
    web = os.environ['PIGHEALTH_WEB_URL'].rstrip('/')
    api_port = int(os.environ['PIGHEALTH_QA_API_PORT'])
    if (not re.fullmatch(r'http://127\.0\.0\.1:[1-9]\d{4}', web) or
            not 10000 <= api_port < 65536 or
            not re.fullmatch(r'muzhi_qa_demo_[a-z0-9_]+', os.environ.get('PIGHEALTH_QA_WRITE', ''))):
        raise RuntimeError('Requires dedicated loopback ports and explicit disposable database confirmation')
    if not __debug__ or not os.environ.get('PIGHEALTH_QA_PASSWORD'):
        raise RuntimeError('Check the QA password and Python assertions')
    tag = 'HX' + datetime.now().strftime('%H%M%S')
    pages, faults, writes = {}, [], []
    browser = pw.chromium.launch(channel='chrome', headless=True)
    expect.set_options(timeout=60000)
    print('演练编号', tag, flush=True)


def restrict_requests(route):
    location = urlsplit(route.request.url)
    if location.scheme == 'http' and location.netloc in {urlsplit(web).netloc, f'127.0.0.1:{api_port}'}:
        route.continue_()
    else:
        faults.append('blocked unexpected origin')
        route.abort()


def inspect_response(response):
    location = urlsplit(response.url)
    if location.scheme == 'blob' and location.path.startswith(web + '/'):
        return  # A local attachment preview uses a same-origin object URL.
    if location.hostname != '127.0.0.1' or location.port not in {urlsplit(web).port, api_port}:
        faults.append('unexpected origin')
    if response.status == 401 and location.path.endswith('/me'):
        return  # Initial session probe before login.
    if response.status == 404 and re.search('/consultations/[^/]+/access$', location.path):
        return  # A revoked consultation must lose access on the next refresh.
    if response.status >= 400:
        faults.append((response.status, response.request.method))


def select_role(role):
    global p, dialog, drawer, current
    current = role
    if role not in pages:
        page = browser.new_page(viewport={'width': 1536, 'height': 940})
        page.set_default_timeout(60000)
        page.on('pageerror', lambda err: faults.append(type(err).__name__))
        page.route('**/*', restrict_requests)
        page.on('response', inspect_response)
        page.goto(web.rstrip('/') + '/workspace')
        if not page.url.startswith(web + '/') or faults:
            raise RuntimeError('Unexpected origin or page error')
        page.locator('input').first.fill('demo_' + role)
        page.locator('input').nth(1).fill(os.environ['PIGHEALTH_QA_PASSWORD'])
        page.get_by_role('button', name='登录', exact=True).click()
        if role != 'admin':
            page.locator('.work-header .el-select').first.click()
            page.get_by_role('option', name=re.compile('DEMO_LOCAL')).click()
            page.get_by_role('menuitem', name='工作台', exact=True).wait_for()
        else:
            page.get_by_role('menuitem', name='猪场管理', exact=True).wait_for()
        pages[role] = page
        print(role, '登录成功', flush=True)
    p = pages[role]
    dialog = p.locator('.el-dialog:visible').last
    drawer = p.locator('.el-drawer:visible').last


def visit(role, title):
    select_role(role)
    if drawer.count():
        close_panel()
    entry = p.get_by_role('menuitem', name=title, exact=True)
    expect(entry).not_to_have_class(re.compile(r'\bis-disabled\b'))
    entry.click()
    if title != '智慧养殖大屏':
        expect(entry).to_have_class(re.compile(r'\bis-active\b'))
    if title in {'防疫计划', '处方与用药', '健康巡检'}:
        p.locator('button.is-loading:visible').first.wait_for(state='hidden')
    print(role, title, flush=True)


def button(title, root=None):
    return (root or p).get_by_role('button', name=title, exact=True).first


def click(title, root=None):
    button(title, root).click()


def choose(label, index=0, root=None):
    (root or dialog).locator('.el-select').nth(index).click()
    p.wait_for_timeout(290)
    options = p.get_by_role('option')
    (options.filter(has_text=label) if label else options).first.click()


def row(text, root=None):
    return (root or p).locator('tr:visible').filter(has_text=text).first


def field(label, value, root=None):
    (root or dialog).locator('.el-form-item').filter(has_text=label).locator(
        'input:visible,textarea:visible').first.fill(str(value))


def note(text, root=None):
    (root or dialog).locator('textarea').last.fill(text)


def save(title='确认', root=None, action=''):
    with p.expect_response(lambda r: r.request.method in {'POST', 'PUT', 'DELETE', 'PATCH'}
                           and '/api/' in r.url) as pending:
        click(title, root or dialog)
    result = pending.value
    print(current, action or title, result.status, flush=True)
    assert result.ok, (action or title, result.status)
    writes.append(action or title)
    p.wait_for_timeout(360)
    p.locator('button.is-loading:visible').first.wait_for(state='hidden')


def close_panel():
    drawer.locator('.el-drawer__close-btn').click()
    p.wait_for_timeout(380)


def correct(title, value, reason):
    click(title)
    if value:
        dialog.locator('input').fill(value)
    note(reason)
    save('确认更正', action=title)
    dialog.wait_for(state='hidden')


def verify_snapshot():
    visit('manager', '个体档案')
    expect(button('QY-N01')).to_be_visible()
    visit('manager', '药品库存')
    p.get_by_role('tab', name='批次台账').click()
    expect(row('QY-261226-01')).to_contain_text('21')


def facilities():
    for menu, kind, code, name in (('场舍', '场舍', tag + 'H', '周转舍'),
                                   ('栏位', '栏位', tag + 'P', '周转栏')):
        visit('manager', menu)
        click('新建' + kind)
        field('编码', code)
        field('名称', name + tag)
        if menu == '栏位':
            choose(tag)
        save(action='新建' + kind)
        expect(row(code)).to_contain_text(name)
        p.get_by_label('选择需要更正名称的记录').first.click()
        p.get_by_role('option').filter(has_text=code).click()
        correct('更正名称与历史', '东侧' + name + tag, '交接时补录位置标识')
        expect(row(code)).to_contain_text('东侧')
        for title in ('停用', '启用'):
            click(title, row(code))
            dialog.wait_for()
            if dialog.locator('textarea').count():
                note('空舍栏检查后恢复使用')
            save(action=title + kind)
    visit('manager', '猪群批次')
    click('新建批次')
    field('编码', tag + 'B')
    save(action='新建批次')
    expect(row(tag + 'B')).to_be_visible()


def move(kind, amount, source='', dest=''):
    click('存栏变动')
    dialog.locator('.pair').first.wait_for()
    if kind != '入栏':
        choose(kind)
    if kind == '出栏':
        choose('销售', 1)
    for pair, area in zip(dialog.locator('.pair').all(), [a for a in (source, dest) if a], strict=True):
        choose(tag + 'B', 0, pair)
        choose(area, 1, pair)
    field('头数', amount)
    note('周转批交接复点 · ' + kind)
    save(action=kind)


def stock_adjust(count):
    click('盘点更正', row(tag + 'B'))
    field('正确的变动总头数', count)
    note('盘点复查出入登记表')
    dialog.get_by_text('保留原始记录', exact=False).last.click()
    save(action='盘点更正')


def stock():
    visit('manager', '分栏存栏')
    move('入栏', 12, dest=tag + 'P')
    visit('manager', '存栏流水')
    stock_adjust(11)
    move('转栏', 3, tag + 'P', 'DEMO-P1')
    move('出栏', 8, tag + 'P')
    move('出栏', 3, 'DEMO-P1')
    visit('manager', '猪群批次')
    click('存栏轨迹', row(tag + 'B'))
    expect(drawer).to_contain_text(tag + 'B')
    close_panel()
    click('归档', row(tag + 'B'))
    note('周转完成、无继续在养存栏')
    save(action='归档')


def animals():
    visit('manager', '个体档案')
    click('登记耳标')
    p.get_by_placeholder('填写耳标编号').fill(tag + '01')
    choose('QY-2612-B', root=drawer)
    save('确认登记', drawer)
    if not button('更正耳标与历史').is_visible():
        click(tag + '01')
    p.get_by_placeholder('当前实测体重').fill('29.5')
    save('登记本次体重', drawer)
    correct('更正耳标与历史', tag + '02', '复核耳牌末位')
    correct('更正与历史', '29.15', '秤读数小数点后第二位漏登')
    expect(drawer).to_contain_text('29.15')
    close_panel()
    expect(button(tag + '02')).to_be_visible()


def incident(text, batch='QY-2612-B', location='QY-2612-B'):
    click('临时上报')
    choose(location)
    field('现场描述', text + tag)
    save(action='临时上报')
    selected = p.locator('tr:visible').filter(has_text='待分派').filter(has_text=batch).first
    expect(selected).to_be_visible()
    return re.search('[A-F0-9]{8}', selected.inner_text()).group(0)


def withdraw():
    visit('worker', '异常上报')
    click('临时上报')
    click('保存草稿并关闭', dialog)
    dialog.wait_for(state='hidden')
    key = incident('重复登记水槽复查')
    click('查看', row(key))
    click('撤销上报', drawer)
    expect(button('确认撤销上报', dialog)).to_be_disabled()
    note('现场交接确认同事项重复')
    save('确认撤销上报')
    expect(row(key)).to_contain_text('已撤销')


def claim():
    global report
    report = incident('复点个体 ' + tag + '02，观察到进食节律与同栏不同，提交交接核查')
    visit('manager', '异常上报')
    click('分派兽医', row(report))
    choose('demo_vet')
    note('转本舍责任兽医复核')
    save(action='分派兽医')
    expect(row(report)).to_contain_text('demo_vet')
    visit('vet', '接诊队列')
    click('接诊', row(report))
    save('确认接诊')
    expect(row(report)).to_contain_text('接诊')


def triage(action, reason):
    click('查看', row(report))
    click(action, drawer)
    dialog.locator('textarea').first.fill(reason)
    save('确认' + action)


def caselink():
    visit('vet', '个体档案')
    click(tag + '02')
    click('关联个体', drawer)
    save('确认关联', p)
    correct('更正关联与历史', '', '核实登记耳牌暂时撤销关联')
    expect(drawer).to_contain_text('已撤销关联')
    correct('更正关联与历史', '', '双方复核确认原关联无误')
    expect(drawer).not_to_contain_text('已撤销关联')
    close_panel()


def open_case():
    triage('退回补充', '补充当班复点次数')
    visit('worker', '健康巡检')
    visit('worker', '异常上报')
    click('补充材料', row(report))
    field('现场描述', '当班持续观察两次，个体编号核对一致')
    save(action='补充材料')
    visit('vet', '异常上报')
    visit('vet', '接诊队列')
    triage('新建病例', '按演示流程形成独立病例并保留复查依据')
    caselink()
    visit('vet', '病例与会诊')
    expect(button('耳标 ' + tag + '02')).to_be_visible()


def when(hours):
    return (datetime.now() + timedelta(hours=hours)).strftime('%Y-%m-%d %H:%M:%S')


def date(label, value, root=None):
    box = (root or dialog).locator('.el-form-item').filter(has_text=label).locator('input').first
    box.fill(value)
    box.press('Enter')
    box.press('Tab')


def clinical_note(title, text):
    click(title)
    dialog.wait_for()
    editor = dialog.locator('[contenteditable=true]')
    if title in {'待核实项', '会诊意见'}:
        editor.first.click()
        p.keyboard.insert_text(text)
    else:
        note(text)
    save('确认提交', action=title)
    dialog.wait_for(state='hidden')
    expect(p.get_by_text(text, exact=False).first).to_be_visible()


def consult():
    clinical_note('现场事实', '模拟交接复点两次，耳标末两位 02')
    clinical_note('待核实项', '请核实交班清单记录与本次登记是否一致')
    click('邀请会诊')
    choose('demo_consult')
    field('会诊目的', '请核实两条交接记录')
    date('授权截止', when(4))
    save('确认提交', action='邀请会诊')
    visit('consult', '病例与会诊')
    clinical_note('会诊意见', '模拟交接记录可相互印证，已标记待复核')
    select_role('vet')
    click('刷新')
    expect(p.get_by_text('模拟交接记录可相互印证', exact=False).first).to_be_visible()
    click('撤销会诊')
    save('确认提交', action='撤销会诊')
    clinical_note('专业确认', '演示批次清单核对完整，可提交交班复核演练')


def plan():
    click('拟定方案')
    choose('青禾育成二栏', 1)
    choose('demo_worker', 2)
    field('工作内容', '核对现场耳牌与交班记录 ' + tag)
    field('反馈项', '确认耳牌、批次、现场登记一致')
    date('执行截止', when(1))
    date('复查时间', when(3))
    save('确认提交', action='拟定方案')
    for title in ('签发方案', '暂停方案', '确认恢复'):
        click(title)
        if title != '签发方案':
            field('变更原因', '交班清单复核' if title == '暂停方案' else '清单完整')
        save('确认提交', action=title)


def care():
    visit('worker', '处置任务')
    click('查看', row('QY-2612-B'))
    expect(drawer).to_contain_text(tag)
    click('开始执行')
    save('确认提交', action='开始执行')
    click('全部完成')
    field('实际对象', '青禾育成二栏 ' + tag + '02')
    field('已完成事项', '现场复核完成')
    note('清单与耳牌相符')
    save('确认提交', action='任务反馈')


def draft():
    global case_no
    visit('vet', '病例与会诊')
    expect(button('耳标 ' + tag + '02')).to_be_visible()
    case_no = p.get_by_text(re.compile(r'^PH-\d+$')).first.inner_text().strip()
    click('起草处方')
    choose('演示批次清单核对完整', 0, drawer)
    choose('QY-2612-B', 1, drawer)
    choose('原栏', 2, drawer)
    choose('demo_worker', 3, drawer)
    field('开具依据', '仅演练多角色确认，不实际用药', drawer)
    choose('青禾模拟口服液', 4, drawer)
    field('执行要求', '仅登记虚构样品包装供培训核对，禁止实际用药', drawer)
    field('限制项及解除条件', '测试包装不得使用，复核后解除台账限制', drawer)
    date('有效期至', when(12), drawer)
    save('保存草稿', drawer)


def rx_action(title, text):
    note(text, drawer)
    click(title, drawer)
    save(title, dialog)


def rx_open(role):
    visit(role, '处方与用药')
    click(case_no + ' · V1')
    expect(drawer).to_contain_text(case_no)


def rx():
    rx_action('提交复核', '申请独立复核')
    visit('manager', '成员与分工')
    expect(p.get_by_text('1 项待指定', exact=False).first).to_be_visible()
    select_role('vet')
    choose('demo_consult', root=drawer)
    rx_action('指定复核人', '指定覆盖本舍的独立复核人')
    rx_open('consult')
    rx_action('复核通过并派发', '仅演练资料与批次核对')
    expect(row(case_no)).not_to_contain_text('待复核')
    pages.pop('consult').close()
    rx_open('worker')
    choose('QY-261226-01', root=drawer)
    p.get_by_placeholder('实际数量').fill('1')
    date('实际发生时间', when(0), drawer)
    for label in ('已核对舍栏、批次和版本', '已核对限制项'):
        drawer.get_by_text(label).click()
    rx_action('记录实际执行', '仅扣减培训演示台账')
    select_role('vet')
    if drawer.count():
        close_panel()
    click('刷新')
    expect(row(case_no)).to_contain_text('待核实限制')
    click(case_no + ' · V1')
    rx_action('确认解除限制', '模拟包装已登记，不涉及实际用药')
    expect(drawer).to_contain_text('限制已解除')
    close_panel()


def inventory():
    visit('manager', '药品库存')
    click('首次入库前设阈值')
    choose('青禾模拟口服液')
    field('库存计量单位', '盒')
    field('最低可用数量', '7')
    save('保存阈值')
    expect(row('盒')).to_contain_text('缺货')
    click('新批号入库')
    choose('青禾模拟口服液')
    field('实际包装批号', tag)
    field('库存计量单位', '盒')
    field('变动数量', '6')
    note('演示样品包装待核对')
    save('确认登记', action='新批号入库')
    p.get_by_role('tab', name='批次台账').click()
    p.locator('#lot-filter').fill(tag)
    for title, qty in [('核实效期', ''), ('入库', '3'), ('出库', '1'), ('盘点', '7')]:
        click('更多操作', row(tag))
        p.get_by_role('menuitem', name=title, exact=True).click()
        if title == '核实效期':
            date('实际有效期', when(24 * 20)[:10])
            note('核对演练外包装日期')
            save('确认核实效期')
        else:
            field('实际盘点数量' if title == '盘点' else '变动数量', qty)
            note('演练交接' + title)
            save('确认登记', action='药品' + title)
    expect(row(tag)).to_contain_text('7 盒')
    click('流水', row(tag))
    click('关联采购', drawer)
    field('供应商', '青禾演示供应点', drawer)
    field('采购单号', tag, drawer)
    field('原因', '核对模拟采购台账', drawer)
    save('保存采购', drawer)
    click('退供', drawer)
    field('退供数量', '1', drawer)
    field('原因', '演示包装破损退供', drawer)
    save('登记退供', drawer)
    click('召回批号', drawer)
    field('原因', '演示供应点发出测试召回通知', drawer)
    click('核对召回', drawer)
    save('确认召回')
    expect(drawer).to_contain_text('已召回')
    close_panel()
    click('更多操作', row(tag))
    for label in ('出库', '入库'):
        expect(p.get_by_role('menuitem', name=label, exact=True)).to_be_disabled()
    p.keyboard.press('Escape')
    p.get_by_role('tab', name='库存预警').click()
    expect(p.locator('body')).to_contain_text('缺货')
    p.get_by_role('tab', name='库存统计').click()


def health():
    extras = []
    if datetime.now().date().isoformat() != '2026-12-26':
        # Alert counts exclude withdrawn reports and do not span local calendar days.
        visit('worker', '异常上报')
        extras.append(incident('交班演练，同栏饮水记录待复点'))
        extras.append(incident('交班演练，邻栏料槽登记待复点', 'QY-2612-A', '演示一栏'))
    visit('manager', '工作台')
    click('健康预警')
    for n in (0, 1):
        drawer.locator('.el-input-number input').nth(n).fill('2')
    save('保存规则', drawer)
    cards = drawer.locator('.el-card')
    pen = cards.filter(has_text='青禾育成二栏').first
    pen.locator('input').fill(case_no)
    note('同栏交接核实，由主诊接手', pen)
    save('转交主诊', pen)
    house = cards.filter(has_text='跨栏异常').first
    note('场内复核无跨栏关联，培训记录归档', house)
    save('标记误报', house)
    close_panel()
    visit('vet', '工作台')
    click('健康预警')
    note('已对照病例和交班记录复核', drawer)
    save('确认已核实', drawer)
    close_panel()
    for key in extras:
        select_role('worker')
        click('查看', row(key))
        click('撤销上报', drawer)
        note('完成跨栏告警演练，现场复核登记无异常')
        save('确认撤销上报')
        expect(row(key)).to_contain_text('已撤销')


def followup():
    visit('vet', '病例与会诊')
    click('记录复查')
    field('复查结果', '复点与反馈材料一致')
    field('遗留事项', '无待办')
    field('后续安排', '日常巡检')
    choose('可结案')
    save('确认提交', action='记录复查')
    click('正式结案')
    field('结案结论', '交接验证结束，资料齐全')
    field('给报告人和管理者的摘要', '演练交接完成')
    save('确认提交', action='正式结案')
    expect(button('重开病例')).to_be_visible(timeout=20000)
    with p.expect_download() as downloaded:
        click('导出结案摘要')
    assert not downloaded.value.failure()


def preventive_step(role, title):
    visit(role, '防疫计划')
    click('交接核验' + tag)
    if role == 'manager':
        choose('demo_worker', root=drawer)
    elif role == 'worker':
        field('本次完成头数', '17', drawer)
        date('实际发生时间', when(0), drawer)
        note('按清单核对完成', drawer)
    else:
        note('17 头交接材料核对完成', drawer)
    click(title, drawer)
    save(title)


def prevention():
    visit('vet', '防疫计划')
    click('拟定计划')
    field('计划编号', tag, drawer)
    field('计划名称', '交接核验' + tag, drawer)
    choose('QY-2612-B', root=drawer)
    field('复查要求', '培训演练核对耳号、栏位和交班单', drawer)
    drawer.get_by_placeholder('开始时间').fill(when(-0.25))
    end = drawer.get_by_placeholder('结束时间')
    end.fill(when(4))
    end.press('Enter')
    end.press('Tab')
    choose('青禾育成二栏', 1, drawer)
    field('目标头数', 17, drawer)
    save('保存草稿', drawer)
    click('确认整批计划', drawer)
    save('确认整批计划')
    drawer.wait_for(state='hidden')
    for role, title in [('manager', '派发任务'), ('worker', '提交现场记录'), ('vet', '复查完成')]:
        preventive_step(role, title)


def inspections():
    visit('manager', '健康巡检')
    p.get_by_text('巡检计划', exact=True).first.click()
    click('新建计划')
    field('计划名称', '交班巡检' + tag)
    choose('QY-2612-B')
    choose('demo_worker', 1)
    field('检查项', '交接核对\n给水设施')
    save(action='新建巡检计划')
    for action in ('暂停计划', '恢复计划'):
        click('查看', row(tag))
        click(action, drawer)
        note('交班前核对排班')
        save(action=action)
    visit('worker', '健康巡检')
    click('开始巡检', row(tag))
    save(action='开始巡检')
    click('填写巡检', row(tag))
    field('观察数量', '17')
    for item in dialog.locator('.el-radio-button').filter(has_text='正常').all():
        item.click()
    field('巡检备注', '现场清单已复点')
    save(action='填写巡检')
    expect(row(tag)).to_contain_text('已完成')
    p.get_by_text('巡检记录', exact=True).first.click()
    click('追加更正', row(tag))
    field('更正内容', '清单交接完成，实点数量不变')
    note('补全班次记录')
    save(action='追加更正')


def messages():
    select_role('manager')
    p.locator('.work-messages button').first.click()
    click('分派任务')
    field('任务名称', '交接回执' + tag)
    date('截止时间', when(3))
    choose(re.compile('demo_worker.*青禾育成二栏'))
    save(action='分派任务')
    click('详情', row('交接回执' + tag))
    expect(drawer).to_contain_text('demo_worker')
    close_panel()
    select_role('worker')
    p.locator('.work-messages button').first.click()
    click('详情', row('交接回执' + tag))
    click('办结', drawer)
    field('办理结果', '已按交接清单逐项核实')
    save(action='办结')
    p.get_by_text('通知', exact=True).first.click()
    notice = row('交接回执' + tag)
    expect(notice).to_contain_text('未读')
    click('详情', notice)
    close_panel()
    expect(notice).not_to_contain_text('未读')
    visit('manager', '操作审计')
    p.get_by_placeholder('操作账号').fill('demo_worker')
    click('查询')
    click('详情', row('demo_worker'))
    expect(drawer).to_contain_text('demo_worker')
    close_panel()


def request_farm_change(target, reason):
    visit('manager', '登录设备')
    p.get_by_text('猪场启停申请', exact=False).first.click()
    click('交接演练' + tag + ' · 申请' + target)
    note(reason)
    save(action='申请' + target)
    expect(row('交接演练' + tag)).to_contain_text('待平台处理')


def process_request(action):
    visit('admin', '猪场管理')
    p.get_by_text('猪场启停申请', exact=False).first.click()
    candidate = p.locator('tr:visible').filter(has_text='交接演练' + tag).filter(has_text='待平台处理')
    click(action, candidate)
    note('核实仅为本次演练所建空场')
    save(action=action)
    expect(candidate).to_have_count(0)
    expect(row('交接演练' + tag)).to_contain_text('已同意')
    visit('admin', '账号管理')


def farm_changes():
    for role in ('worker', 'vet'):
        pages.pop(role).close()
    visit('admin', '猪场管理')
    click('登记猪场')
    field('编码', tag)
    field('名称', '交接演练' + tag)
    p.get_by_placeholder('请输入已登记账号').fill('demo_manager')
    save(action='登记专用测试场')
    code = p.locator('input[aria-label="一次性凭据"]').input_value()
    click('已保存并关闭', dialog)
    visit('admin', '账号管理')
    select_role('manager')
    click('处理邀请')
    dialog.locator('input[type="password"]').fill(code)
    del code
    save('接受邀请')
    choose(tag, root=p.locator('.work-header'))
    expect(p.locator('.work-header .el-select')).to_contain_text(tag)
    request_farm_change('冻结', '演练场封存核查')
    # Leave the fresh empty farm before the administrator revokes its access.
    choose('个人空间', root=p.locator('.work-header'))
    expect(p.locator('.work-header .el-select')).to_contain_text('个人空间')
    process_request('同意并执行')
    select_role('manager')
    p.reload()
    request_farm_change('恢复', '场内核查完成恢复演练')
    process_request('同意并执行')


def verify_medicine_pages():
    for role, title in [('vet', '防疫计划'), ('worker', '处方与用药')]:
        visit(role, title)
        for width in [1366, 390]:
            p.set_viewport_size({'width': width, 'height': 850})
            click('刷新')
            target = (button('拟定计划') if role == 'vet' else
                      p.get_by_role('button', name=re.compile(r'PH-\d+ · V\d+')).first)
            target.click()
            drawer.wait_for()
            if role == 'vet':
                expect(drawer).to_contain_text('计划名称')
            else:
                expect(drawer).to_contain_text('执行')
            close_panel()
            assert p.evaluate('document.documentElement.scrollWidth <= innerWidth + 1')
            print(title, width, '刷新后可打开', flush=True)
        p.set_viewport_size({'width': 1536, 'height': 940})


def run():
    if sys.argv[1:] == ['--check-medicine']:
        verify_medicine_pages()
        assert not faults, faults
        return
    if sys.argv[1:]:
        raise ValueError('Unknown option')
    for stage in (verify_snapshot, facilities, stock, animals, withdraw, claim, open_case,
                  consult, plan, care, draft, rx, inventory, health, followup, prevention,
                  inspections, messages, verify_medicine_pages, farm_changes):
        print(stage.__name__, flush=True)
        stage()
    assert not faults, faults
    print('成功回执', len(writes), flush=True)


if __name__ == '__main__':
    with sync_playwright() as playwright:
        launch(playwright)
        try:
            run()
        except Exception as error:
            # Browser exceptions may contain input values, including invitation codes.
            print('回归失败', type(error).__name__, '成功回执', len(writes), '请求错误', faults)
            raise SystemExit(1) from None
        finally:
            browser.close()
