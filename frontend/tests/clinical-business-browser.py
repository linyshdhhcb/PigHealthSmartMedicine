"""Real Chrome clinical regression against an isolated local V96 demo only.

Same opt-in environment and demo identities as farm-business-browser.py. Run once
per disposable rehearsal. No database, API client, WeChat, or external services.
"""
import base64
import importlib.util
import re
import sys
import traceback
from pathlib import Path

from playwright.sync_api import expect, sync_playwright


spec = importlib.util.spec_from_file_location('farm', Path(__file__).with_name('farm-business-browser.py'))
ui = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ui)

# Synthetic one-pixel fixture used by miniapp/tests/mobile-replay.mjs.
PHOTO = base64.b64decode(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII='
)


def visit(role, title):
    ui.select_role(role)
    active = ui.p.get_by_role('menuitem', name=title, exact=True)
    same = 'is-active' in (active.get_attribute('class') or '')
    ui.visit(role, title)
    if same:
        ui.click('刷新')
        ui.p.locator('button.is-loading:visible').first.wait_for(state='hidden')


def upload():
    with ui.p.expect_response(lambda r: r.request.method == 'POST' and r.url.endswith('/files')) as result:
        ui.dialog.locator('input[type=file]').set_input_files({
            'name': 'synthetic-check.png', 'mimeType': 'image/png', 'buffer': PHOTO,
        })
    assert result.value.ok
    expect(ui.dialog).to_contain_text('图片 1 ·')
    ui.writes.append('上传虚构图片')


def report(label, image=False):
    visit('worker', '异常上报')
    ui.click('临时上报')
    ui.choose('QY-2612-B')
    ui.field('现场描述', label + ' · ' + ui.tag)
    if image:
        upload()
    with ui.p.expect_response(lambda r: r.request.method == 'POST' and r.url.endswith('/incidents')) as result:
        ui.save(action='临时上报')
    key = result.value.json()['id'][:8].upper()
    assert re.fullmatch('[A-F0-9]{8}', key)
    expect(ui.row(key)).to_be_visible()
    print(label, key, flush=True)
    return key


def assign(key, vet='vet'):
    visit('manager', '异常上报')
    ui.click('分派兽医', ui.row(key))
    ui.choose('demo_' + vet)
    ui.note('青禾育成二栏交接复核 · ' + ui.tag)
    ui.save(action='分派兽医')
    expect(ui.row(key)).to_contain_text('demo_' + vet)
    visit(vet, '接诊队列')
    ui.click('接诊', ui.row(key))
    expect(ui.dialog).to_contain_text(key)
    ui.save('确认接诊')


def inspect(role, key):
    visit(role, '接诊队列' if role in {'vet', 'consult'} else '异常上报')
    ui.click('查看', ui.row(key))
    expect(ui.drawer).to_contain_text(ui.tag)


def triage(key, label, reason, role='vet', option=None, feedback=None):
    inspect(role, key)
    ui.click(label, ui.drawer)
    expect(ui.dialog).to_contain_text(key)
    expect(ui.button('确认' + label, ui.dialog)).to_be_disabled()
    if option:
        ui.choose(option)
    ui.dialog.locator('textarea').first.fill(reason)
    if feedback:
        ui.field('给上报人的反馈', feedback)
    ui.save('确认' + label)


def view_photo():
    with ui.p.expect_response(lambda r: r.request.method == 'GET' and r.url.endswith('/content')) as response:
        ui.click('查看图片（1）', ui.drawer)
    assert response.value.ok and response.value.body() == PHOTO
    expect(ui.drawer.locator('img[src^="blob:"]').first).to_be_visible()
    print('附件回读一致', flush=True)


def start():
    original = report('交班核对发现料槽记录时间与现场巡查单不一致', image=True)
    assign(original)
    inspect('vet', original)
    view_photo()
    ui.close_panel()
    duplicate = report('同班人员再次登记同一料槽核对事项')
    assign(duplicate)
    triage(duplicate, '判定重复', '两次记录的栏位、班次和核对事项相同', option=original)
    inspect('worker', duplicate)
    expect(ui.drawer).to_contain_text('原件进度')
    ui.close_panel()
    return original


def review(key, reopen):
    triage(key, '关闭异常', '按首次核对结果归档', feedback='交班记录已核对，请在班末复看')
    triage(key, '申请复核', '交班后发现补充记录，需要再核一遍', role='worker')
    if reopen:
        triage(key, '重新接诊', '补充材料已到，重新核对完整交接链')
    else:
        triage(key, '维持关闭', '原记录与值班登记相符', feedback='复核已完成，维持原处理结果')
        inspect('worker', key)
        expect(ui.drawer).to_contain_text('复核已完成，维持原处理结果')
        ui.close_panel()


def open_case(key):
    triage(key, '新建病例', '连续两班观察需分步复点，建立演练病例')
    inspect('worker', key)
    case = re.search(r'PH-\d+', ui.drawer.inner_text()).group()
    print('本次新建病例', case, flush=True)
    ui.close_panel()
    return case


def select_case(case):
    visit('vet', '病例与会诊')
    ui.click('查看病例 ' + case)
    expect(ui.p.locator('.detail-heading')).to_have_text(case)


def consult(case):
    select_case(case)
    ui.clinical_note('现场事实', '两次交接记录的时间需统一复核 · ' + ui.tag)
    ui.clinical_note('专业确认', '演示交班点位和记录已经核实，按班次核对后反馈 · ' + ui.tag)


def plan(case, revision):
    expect(ui.p.locator('.detail-heading')).to_have_text(case)
    ui.click('拟定新版' if revision > 1 else '拟定方案')
    ui.choose('青禾育成二栏', 1)
    ui.choose('demo_worker', 2)
    ui.field('工作内容', f'第 {revision} 版，逐项核对班次记录和交接时间 · ' + ui.tag)
    ui.field('反馈项', '核实班次记录并登记结果')
    ui.date('执行截止', ui.when(1))
    ui.date('复查时间', ui.when(3))
    if revision > 1:
        ui.field('变更原因', '原单据交接受阻，改由新清单复点')
    ui.save('确认提交', action='拟定方案 V' + str(revision))
    ui.click('签发新版' if revision > 1 else '签发方案')
    expect(ui.dialog).to_contain_text(ui.tag)
    ui.save('确认提交', action='签发方案 V' + str(revision))


def task(case, role, revision):
    visit(role, '处置任务')
    title = f'{case} · V{revision} · 任务 1'
    ui.click('查看', ui.row(title))
    expect(ui.drawer).to_contain_text(title)
    expect(ui.drawer).to_contain_text(ui.tag)


def feedback(label, content, photo=False):
    ui.click(label, ui.drawer)
    ui.field('实际对象', '青禾育成二栏交接表 · ' + ui.tag)
    ui.field('已完成事项', content)
    if label == '报告受阻':
        ui.field('原因', '旧版交接单缺少后半页，先交回主诊核实')
    else:
        ui.field('结果', '现场班次已核对 · ' + ui.tag)
    if photo:
        upload()
    ui.save('确认提交', action=label)
    expect(ui.drawer).to_contain_text(content)


def begin():
    ui.click('开始执行', ui.drawer)
    ui.save('确认提交', action='开始执行')
    expect(ui.button('部分完成', ui.drawer)).to_be_visible()


def block_and_replace(case):
    task(case, 'worker', 1)
    begin()
    feedback('部分完成', '完成交班簿前半页复点')
    feedback('报告受阻', '后半页暂缺，记录核对中断', photo=True)
    expect(ui.drawer.locator('h2').first).to_contain_text('受阻')
    select_case(case)
    plan(case, 2)
    expect(ui.p.get_by_text('旧版待终止', exact=True)).to_be_visible()


def reconcile(case):
    task(case, 'worker', 1)
    expect(ui.button('全部完成', ui.drawer)).to_have_count(0)
    feedback('历史补传', '补传此前核对交班簿的记录')
    expect(ui.drawer).to_contain_text('待核实')
    select_case(case)
    expect(ui.p.get_by_text('待核实 1 条', exact=True)).to_be_visible()
    expect(ui.button('记录复查')).to_be_disabled()
    task(case, 'vet', 1)
    with ui.p.expect_response(lambda r: r.request.method == 'GET' and r.url.endswith('/content')) as result:
        ui.click('查看图片', ui.drawer)
    assert result.value.ok and result.value.body() == PHOTO
    ui.click('核实反馈', ui.drawer)
    ui.field('原因', '前半页记录与现场交接一致')
    ui.save('确认提交', action='核实历史反馈')
    expect(ui.drawer).to_contain_text('已核实')
    ui.click('终止任务', ui.drawer)
    ui.field('原因', '旧清单已保留，未完成内容改由新版承接')
    ui.save('确认提交', action='终止旧任务')
    expect(ui.drawer.locator('h2').first).to_contain_text('已撤销')


def finish(case):
    task(case, 'worker', 2)
    begin()
    feedback('全部完成', '新交接单已由两班人员共同复点')
    select_case(case)
    ui.click('记录复查')
    expect(ui.dialog).to_contain_text(case)
    ui.field('复查结果', '两版记录都已核对，交接班次相符')
    ui.field('遗留事项', '无待处理事项')
    ui.field('后续安排', '下一班复看登记')
    ui.choose('可结案')
    ui.save('确认提交', action='复查新版')
    ui.click('正式结案')
    expect(ui.dialog).to_contain_text(case)
    ui.field('结案结论', '交接记录和受阻补传均已核对')
    ui.field('给报告人和管理者的摘要', '交接核对结束')
    ui.save('确认提交', action='正式结案')
    ui.click('重开病例')
    expect(ui.dialog).to_contain_text(case)
    ui.field('变更原因', '次班交接表补齐，开启第二轮核查')
    ui.save('确认提交', action='重开病例')
    expect(ui.p.locator('.case-row.selected')).to_contain_text('第 2 轮')
    expect(ui.p.locator('.detail-heading')).to_have_text(case)


def check_title(case):
    """Read the manager inbox after deployment. Do not change the selected work."""
    assert re.fullmatch(r'PH-\d+', case)
    ui.select_role('manager')
    with ui.p.expect_response(lambda r: '/work-items?' in r.url and r.request.method == 'GET') as response:
        ui.p.locator('.work-messages button').first.click()
    title = '病例重新评估 · ' + case
    items = response.value.json()['items']
    match = [x for x in items if x['kind'] == 'CASE' and x['title'] == title]
    assert len(match) == 1
    target = ui.p.get_by_text(title, exact=True).locator('xpath=ancestor::tr')
    expect(target).to_have_count(1)
    with ui.p.expect_response(lambda r: r.url.endswith('/work-items/' + match[0]['workId'])) as detail:
        ui.click('详情', target)
    assert detail.value.json()['title'] == title
    expect(ui.drawer).to_contain_text(title)
    assert not ui.faults
    print('列表和详情均保留病例编号', case, flush=True)


def handover(case):
    select_case(case)
    selected = ui.p.locator('.case-row.selected button[id^="case-view-"]')
    case_id = selected.get_attribute('id').removeprefix('case-view-')
    ui.select_role('manager')
    with ui.p.expect_response(lambda r: '/work-items?' in r.url and r.request.method == 'GET') as response:
        ui.p.locator('.work-messages button').first.click()
    entries = response.value.json()['items']
    owned = [x for x in entries if x['kind'] == 'CASE' and x['sourceId'] == case_id]
    assert len(owned) == 1 and owned[0]['login'] == 'demo_vet'
    title = owned[0]['title']
    assert title == '病例重新评估 · ' + case
    reason = '次班接任核对 · ' + ui.tag
    for action in ('请求复查', '发起交接'):
        target = ui.p.get_by_text(title, exact=True).locator('xpath=ancestor::tr')
        expect(target).to_have_count(1)
        expect(target).to_contain_text('demo_vet')
        with ui.p.expect_response(lambda r: re.search('/work-items/[a-f0-9-]+$', r.url)) as detail:
            ui.click('详情', target)
        assert detail.value.url.endswith('/work-items/' + owned[0]['workId'])
        assert detail.value.json()['sourceId'] == case_id
        ui.click(action, ui.drawer)
        if action == '发起交接':
            ui.choose('demo_consult')
        ui.field('操作原因', reason)
        ui.save(action=action)
    ui.select_role('consult')
    ui.p.locator('.work-messages button').first.click()
    ui.p.locator('.el-collapse-item__header').filter(has_text='工作交接').click()
    ui.click('接收', ui.row(reason))
    ui.save('确定', ui.p.locator('.el-popconfirm:visible'), action='接收病例交接')
    visit('consult', '病例与会诊')
    ui.click('查看病例 ' + case)
    expect(ui.p.locator('.case-row.selected')).to_contain_text('责任兽医 demo_consult')
    expect(ui.p.locator('.case-row.selected')).to_contain_text('第 2 轮')


def run():
    if len(sys.argv) == 3 and sys.argv[1] == '--check-title':
        check_title(sys.argv[2])
        return
    if sys.argv[1:]:
        raise ValueError('Unknown option')
    key = start()
    triage(key, '转交', '原班次交接结束，请管理员复核后重新分派')
    assign(key)
    review(key, reopen=True)
    case = open_case(key)
    consult(case)
    plan(case, 1)
    block_and_replace(case)
    reconcile(case)
    finish(case)
    separate = report('班次清单备注缺少交接人签字')
    assign(separate)
    review(separate, reopen=False)
    handover(case)
    assert not ui.faults
    assert len(ui.writes) == 42
    print('操作完成', len(ui.writes), flush=True)


if __name__ == '__main__':
    with sync_playwright() as pw:
        ui.launch(pw)
        try:
            run()
        except Exception as error:
            # Playwright exceptions can include input values. Report only the failing step.
            steps = [(s.name, s.lineno) for s in traceback.extract_tb(error.__traceback__)
                     if s.filename == __file__]
            print('回归失败', type(error).__name__, steps, '成功回执', len(ui.writes), '请求错误', ui.faults)
            raise SystemExit(1) from None
        finally:
            ui.browser.close()
