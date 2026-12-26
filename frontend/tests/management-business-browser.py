"""Extra V96 manager scenarios. Same disposable-only guard as knowledge-business-browser.py.

Every mutation targets a newly created farm and temporary accounts. The visual
walkthrough of DEMO_LOCAL is read-only. Run sequentially, never against user data.
"""
import importlib.util
import re
from datetime import datetime, timedelta
from pathlib import Path

from playwright.sync_api import expect

spec = importlib.util.spec_from_file_location('qa', Path(__file__).with_name('knowledge-business-browser.py'))
qa = importlib.util.module_from_spec(spec)
spec.loader.exec_module(qa)
login, visit, click, choose = qa.login, qa.visit, qa.click, qa.choose
dialog, drawer, field, command, log = qa.dialog, qa.drawer, qa.field, qa.command, qa.log


def row(page, text):
    return page.locator('tr:visible').filter(has_text=text)


def confirm(page, label='确认'):
    click(dialog(page), label)
    expect(dialog(page)).not_to_be_visible()
    page.wait_for_load_state('networkidle')


def accept(page, token):
    click(page, '处理邀请')
    qa.fill_secret(qa.form(dialog(page), '入场邀请码').locator('input:visible'), token)
    confirm(page, '接受邀请')
    enter(page)


def enter(page):
    choose(page, page.locator('.work-space'), re.compile(qa.TAG))
    expect(page.locator('.work-space')).to_contain_text(qa.TAG)
    expect(page.get_by_role('menuitem', name='工作台', exact=True)).to_be_visible()


def new_farm():
    admin = login('admin')
    manager, account, _, _ = qa.isolated_account(admin, 'm')
    visit(admin, '猪场管理')
    token = command(admin, '登记猪场', inputs={'编码': qa.TAG, '名称': '轮岗演练场' + qa.TAG,
                                          '首任管理者账号': account}, token=True)
    accept(manager, token)
    visit(manager, '场舍')
    command(manager, '新建场舍', inputs={'编码': 'H01', '名称': '轮岗舍'})
    visit(manager, '栏位')
    for index in ('1', '2'):
        click(manager, '新建栏位')
        field(dialog(manager), '编码', 'P0' + index)
        field(dialog(manager), '名称', '轮岗栏' + index)
        choose(manager, dialog(manager).locator('.el-select'), re.compile('H01'))
        confirm(manager)
        expect(row(manager, 'P0' + index)).to_have_count(1)
    visit(manager, '猪群批次')
    command(manager, '新建批次', inputs={'编码': qa.TAG + 'B'})
    visit(manager, '分栏存栏')
    stock(manager, 12)
    return admin, manager


def stock(manager, amount, outgoing=False):
    click(manager, '存栏变动')
    box = dialog(manager)
    if outgoing:
        choose(manager, box.locator('.el-select').first, '出栏')
        choose(manager, box.locator('.el-select').nth(1), '销售')
    pair = box.locator('.pair').first
    choose(manager, pair.locator('.el-select').first, re.compile(qa.TAG + 'B'))
    choose(manager, pair.locator('.el-select').nth(1), re.compile('P01'))
    field(box, '头数', str(amount))
    field(box, '操作原因', qa.NOTE)
    confirm(manager)
    expect(row(manager, qa.TAG + 'B')).to_contain_text(str(12 - amount if outgoing else amount))


def handover():
    admin, manager = new_farm()
    stock(manager, 2, outgoing=True)
    visit(manager, '存栏流水')
    movement = row(manager, qa.TAG + 'B').filter(has_text='入栏')
    click(movement, '盘点更正')
    box = dialog(manager)
    field(box, '正确的变动总头数', '11')
    field(box, '操作原因', qa.NOTE)
    box.get_by_text('已有后续记录，申请历史核查').click()
    box.get_by_text('确认申请核查', exact=False).click()
    confirm(manager)
    visit(manager, '历史更正核查')
    expect(row(manager, qa.TAG)).to_contain_text('待核查')
    visit(manager, '猪群批次')
    click(row(manager, qa.TAG), '归档')
    expect(box).to_contain_text('历史更正核查')
    expect(qa.button(box, '确认')).to_be_disabled()
    click(box, '取消')
    log('入栏 12、销售出栏 2、历史更正核查待办、阻止批次归档')

    successor, account, _, _ = qa.isolated_account(admin, 'n')
    visit(manager, '管理交接')
    command(manager, '发起交接', inputs={'接任人账号': account})
    visit(successor, '管理交接')
    command(successor, '取消交接', row(successor, qa.TAG))
    expect(row(successor, qa.TAG)).to_have_count(0)
    click(manager, '刷新')
    expect(row(manager, qa.TAG)).to_have_count(0)
    command(manager, '发起交接', inputs={'接任人账号': account})
    click(successor, '刷新')
    command(successor, '接受交接', row(successor, qa.TAG))
    expect(row(successor, qa.TAG)).to_contain_text('待平台复核')
    expect(successor.get_by_role('menuitem', name='成员与分工')).to_have_count(0)
    visit(admin, '管理交接')
    command(admin, '确认交接', row(admin, qa.TAG))
    expect(row(admin, qa.TAG)).to_have_count(0)
    manager.reload()
    expect(manager.locator('.work-space')).to_contain_text('个人空间')
    expect(manager.get_by_role('menuitem', name='成员与分工')).to_have_count(0)
    successor.reload()
    enter(successor)
    visit(successor, '成员与分工')
    expect(row(successor, account)).to_contain_text('管理者')
    log('取消、再次发起、接受、平台确认、原管理者退出、新管理者入场')

    visit(successor, '历史更正核查')
    review = row(successor, qa.TAG)
    click(review, '核查差异')
    box = dialog(successor)
    expect(box).to_contain_text('提交申请时')
    expect(box).to_contain_text('当前')
    choose(successor, box.locator('.el-select'), '核实差异并留档')
    field(box, '核查意见', '已核对交接清单，仅记录，不更改账面头数。')
    confirm(successor)
    expect(review).to_contain_text('已核实')
    click(review, '查看核查')
    expect(box).to_contain_text('结案时')
    expect(box).to_contain_text('已核对交接清单')
    click(box, '取消')
    visit(successor, '分栏存栏')
    expect(row(successor, qa.TAG).locator('td').nth(2)).to_have_text('10')
    log('新管理者核查结案，原存栏 10 头未改变')


def visual():
    page = login('manager')
    page.set_viewport_size({'width': 1600, 'height': 980})
    visit(page, '3D 智慧猪场')
    expect(page.locator('.farm-metrics')).to_be_visible()
    shell = page.get_by_test_id('farm-3d')
    canvas = shell.locator('canvas')
    expect(canvas.or_(page.locator('.flat-farm'))).to_be_visible()
    if canvas.is_visible():
        for mode in ('平移', '旋转'):
            shell.get_by_text(mode, exact=True).click()
            rect = canvas.bounding_box()
            x, y = rect['x'] + rect['width'] * .5, rect['y'] + rect['height'] * .5
            page.mouse.move(x, y)
            page.mouse.down()
            page.mouse.move(x + 30, y + 12, steps=4)
            page.mouse.up()
        for action in ('放大场景', '缩小场景', '俯视', '重置'):
            click(shell, action)
        log('三维画布拖动、缩放、俯视、重置')
    else:
        log('当前 Chrome 使用平面回退')
    page.get_by_placeholder('搜索场舍、栏位').fill('DEMO-P1')
    page.locator('.tree-row').filter(has_text='DEMO-P1').click()
    if canvas.is_visible():
        click(shell, '聚焦选中')
    page.get_by_text('平面列表', exact=True).click()
    page.locator('.flat-pen').filter(has_text='DEMO-P1').click()
    click(page, '查看栏位档案')
    expect(page.locator('.smart-farm-source-row')).to_contain_text('DEMO-P1')
    log('场景查找、平面列表与栏位档案定位')
    page.get_by_role('menuitem', name='智慧养殖大屏').click()
    expect(page.locator('.ds-kpis')).to_contain_text('当前账面存栏')
    for period in ('近 14 日', '近 30 日', '近 7 日'):
        choose(page, page.locator('.ds-period'), period)
        expect(page.locator('.ds-period')).to_contain_text(period)
        expect(page.locator('.ds-kpis')).to_be_visible()
    click(page, '刷新业务快照')
    expect(qa.button(page, '刷新业务快照')).to_be_enabled()
    stage = page.locator('.ds-stage')
    expect(stage.locator('canvas').or_(stage.locator('.ds-stage-fallback'))).to_be_visible()
    if stage.locator('canvas').is_visible():
        for action in ('放大三维场景', '缩小三维场景', '复位'):
            click(stage, action)
        log('大屏三维操作')
    else:
        log('大屏使用平面回退')
    page.locator('.ds-distrib-row button').first.click()
    expect(qa.button(page, '场舍明细 →')).to_be_visible()
    for graph in page.locator('.ds-trends svg[tabindex]').all():
        graph.press('ArrowRight')
        graph.press('ArrowLeft')
    click(page, '切换全屏')
    expect(qa.button(page, '切换全屏')).to_contain_text('还原')
    click(page, '切换全屏')
    expect(qa.button(page, '切换全屏')).to_contain_text('全屏')
    click(page, '场舍明细 →')
    expect(page.locator('.smart-farm-source-row')).to_be_visible()
    page.get_by_role('menuitem', name='智慧养殖大屏').click()
    click(page, '退出大屏')
    expect(page.get_by_role('menuitem', name='工作台')).to_have_class(re.compile('is-active'))
    log('大屏切换周期、刷新、定位场舍、趋势键盘、全屏与返回')


def invite(admin, manager, suffix, vet=False):
    member, account, _, _ = qa.isolated_account(admin, suffix)
    visit(manager, '成员与分工')
    click(manager, '邀请成员')
    box = dialog(manager)
    field(box, '受邀人账号', account)
    grants = box.locator('.pair .el-select')
    if vet:
        choose(manager, grants.first, '兽医')
        box.get_by_text('已核实', exact=False).click()
    choose(manager, grants.nth(1), re.compile('P01'))
    if vet:
        expect(qa.button(box, '确认')).to_be_disabled()
        box.get_by_text('已核实', exact=False).click()
        expect(qa.button(box, '确认')).to_be_enabled()
    click(box, '确认')
    token = box.get_by_label('一次性凭据').input_value()
    assert token
    click(box, '已保存并关闭')
    expect(box).not_to_be_visible()
    accept(member, token)
    click(manager, '刷新')
    expect(row(manager, account)).to_contain_text('兽医' if vet else '养殖人员')
    log('临时成员接受邀请并进入责任区')
    return member, account


def date(page, label, hours):
    control = qa.form(dialog(page), label).locator('input').first
    control.fill((datetime.now() + timedelta(hours=hours)).strftime('%Y-%m-%d %H:%M:%S'))
    control.press('Enter')
    control.press('Tab')


def inbox(page):
    page.locator('.work-messages button').first.click()
    expect(page.get_by_role('heading', name='统一待办')).to_be_visible()
    page.wait_for_load_state('networkidle')


def roster():
    admin, manager = new_farm()
    first, one = invite(admin, manager, 'a')
    second, two = invite(admin, manager, 'b')
    inbox(manager)
    title = '轮岗回执' + qa.TAG
    click(manager, '分派任务')
    box = dialog(manager)
    field(box, '任务名称', title)
    date(manager, '截止时间', 3)
    choose(manager, box.locator('.el-select'), re.compile(one + '.*P01'))
    confirm(manager)
    task = row(manager, title)
    expect(task).to_contain_text(one)
    log('指定第一名养殖人员处理轮岗回执')

    visit(manager, '成员与分工')
    member = row(manager, one)
    click(member, '调整授权')
    area = box.locator('.pair .el-select').nth(1)
    expect(box).to_contain_text('预计影响 0 项未结工作')
    choose(manager, area, re.compile('P02'))
    expect(box).to_contain_text('预计影响 1 项未结工作')
    expect(box).to_contain_text('岗位或责任区不再覆盖')
    expect(box).to_contain_text(two)
    choose(manager, area, re.compile('P01'))
    expect(box).to_contain_text('预计影响 0 项未结工作')
    choose(manager, area, re.compile('P02'))
    confirm(manager)
    inbox(first)
    expect(row(first, title)).to_have_count(0)
    inbox(manager)
    expect(task).to_contain_text('待改派')
    log('调岗预览来回切换、同区域候选、失去原区域权限并释放待办')
    click(task, '详情')
    click(drawer(manager), '改派')
    choose(manager, box.locator('.el-select'), re.compile(two))
    field(box, '操作原因', qa.NOTE)
    confirm(manager)
    expect(task).to_contain_text(two)
    inbox(second)
    expect(row(second, title)).to_contain_text(two)
    log('改派至第二名养殖人员，管理者和接收人核对负责人')

    visit(manager, '成员与分工')
    click(member, '调整授权')
    choose(manager, area, re.compile('P01'))
    confirm(manager)
    inbox(manager)
    click(task, '详情')
    click(drawer(manager), '发起交接')
    choose(manager, box.locator('.el-select'), re.compile(one))
    reason = '签收回执' + qa.TAG
    field(box, '操作原因', reason)
    confirm(manager)
    expect(task).to_contain_text(two)
    first.reload()
    inbox(first)
    first.get_by_text('工作交接 · 1 项待接收').click()
    offer = row(first, reason)
    click(offer, '接收')
    first.locator('.el-popconfirm:visible .el-button--primary').click()
    expect(offer).to_have_count(0)
    mine = row(first, title)
    expect(mine).to_contain_text(one)
    manager.reload()
    inbox(manager)
    manager.get_by_text('工作交接 · 0 项待接收').click()
    expect(row(manager, reason)).to_contain_text('已接收')
    expect(task).to_contain_text(one)
    click(mine, '详情')
    click(drawer(first), '办结')
    field(dialog(first), '办理结果', '已验收轮岗凭据')
    confirm(first)
    expect(mine).to_have_count(0)
    log('恢复授权、发起交接、接收前保留原负责人、签收和办结')
    visit(manager, '成员与分工')
    command(manager, '暂停', member)
    click(member, '重新授权')
    choose(manager, area, re.compile('P01'))
    confirm(manager)
    expect(qa.button(member, '调整授权')).to_be_visible()
    command(manager, '退场', member)
    first.reload()
    expect(first.locator('.work-space')).to_contain_text('个人空间')
    log('暂停、重新授权、退场、原成员失去场内访问')



def shifts():
    admin, manager = new_farm()
    worker, _ = invite(admin, manager, 'w')
    vet, vet_name = invite(admin, manager, 'v', vet=True)
    visit(manager, '异常上报')
    manager.get_by_text('兽医值班', exact=True).click()
    box = dialog(manager)
    shift = row(manager, vet_name).filter(has_text='未开始')
    for hour in (1, 4):
        click(manager, '安排值班')
        choose(manager, box.locator('.el-select'), vet_name)
        date(manager, '开始时间', hour)
        date(manager, '结束时间', hour + 2)
        confirm(manager)
        expect(shift).to_have_count(1)
        if hour == 1:
            click(shift, '取消值班')
            field(box, '操作原因', '临时调班，延后值班时间')
            confirm(manager)
            expect(row(manager, vet_name)).to_contain_text('已撤销')
    expect(row(manager, vet_name)).to_have_count(2)
    log('兽医值班安排、取消、改期重排与历史保留')

    visit(worker, '异常上报')
    click(worker, '临时上报')
    batch = qa.TAG + 'B'
    choose(worker, dialog(worker).locator('.el-select'), re.compile(batch))
    field(dialog(worker), '现场描述', '交接清单中一处重复记录待确认 ' + qa.TAG)
    confirm(worker)
    report = row(worker, batch)
    expect(report).to_contain_text('待分派')
    manager.get_by_text('异常列表', exact=True).click()
    target = row(manager, batch)
    click(target, '分派兽医')
    choose(manager, box.locator('.el-select'), vet_name)
    field(box, '操作原因', '当前时段由轮岗兽医接收')
    confirm(manager)
    expect(target).to_contain_text(vet_name)
    expect(target).to_contain_text('待接诊')
    log('无当班兽医时上报进入待分派，管理者手动指定责任兽医')
    inbox(manager)
    task = row(manager, vet_name)
    click(task, '详情')
    click(drawer(manager), '催办待接诊上报')
    field(box, '操作原因', '换班前提醒核对待处置事项')
    confirm(manager)
    expect(task).to_contain_text(vet_name)
    inbox(vet)
    vet.get_by_text('通知', exact=True).click()
    nudge = row(vet, '管理者催办')
    expect(nudge).to_contain_text('未读')
    click(nudge, '详情')
    expect(drawer(vet)).to_contain_text(vet_name)
    qa.close(vet)
    expect(nudge).not_to_contain_text('未读')
    log('催办后责任人未变，兽医站内通知未读、查看、已读')
    click(worker, '刷新')
    expect(report).to_contain_text('待接诊')
    click(report, '查看')
    click(drawer(worker), '撤销上报')
    field(dialog(worker), '撤销原因', '已核实交接重复登记，由原上报人撤销')
    confirm(worker, '确认撤销上报')
    expect(report).to_contain_text('已撤销')
    log('原上报人撤销临时演练上报，保留记录')


if __name__ == '__main__':
    qa.run({'handover': handover, 'visual': visual, 'roster': roster, 'shifts': shifts})
