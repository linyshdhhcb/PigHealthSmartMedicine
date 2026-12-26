"""Additional UI paths after farm-business-browser.py on the same disposable snapshot."""
from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import sys

from playwright.sync_api import expect, sync_playwright


spec = spec_from_file_location('field', Path(__file__).with_name('farm-business-browser.py'))
u = module_from_spec(spec)
old_setting = sys.dont_write_bytecode
try:
    sys.dont_write_bytecode = True
    spec.loader.exec_module(u)
finally:
    sys.dont_write_bytecode = old_setting
lot = 'QY-261226-01'


def reversal():
    u.visit('manager', '药品库存')
    u.p.get_by_role('tab', name='批次台账').click()
    expect(u.row(lot)).to_contain_text('20 瓶')
    u.click('更多操作', u.row(lot))
    u.p.get_by_role('menuitem', name='入库', exact=True).click()
    u.field('变动数量', '2')
    u.note('待核对包装数量 ' + u.tag)
    u.save('确认登记', action='入库后校对')
    expect(u.row(lot)).to_contain_text('22 瓶')
    u.click('流水', u.row(lot))
    u.click('冲销', u.row(u.tag, u.drawer))
    u.note('同批样品重复登记，冲销最后一笔')
    u.save('确认登记', action='手工库存冲销')
    expect(u.row(u.tag, u.drawer)).to_contain_text('已冲销')
    expect(u.row(lot)).to_contain_text('20 瓶')
    expect(u.button('冲销', u.drawer)).to_have_count(0)


def stock_source():
    u.click('来源详情 →', u.drawer)
    for amount, comment in [('2', '培训样品核对包装数量'), ('1', '现场复点确认实际仅一瓶')]:
        u.click('更正库存关联', u.drawer)
        u.drawer.get_by_placeholder('实际数量').fill(amount)
        u.field('库存更正原因', comment, u.drawer)
        u.click('确认库存更正', u.drawer)
        u.save('确认库存更正')
        expect(u.drawer).to_contain_text(comment)
    u.close_panel()
    if u.drawer.count():
        u.close_panel()
    expect(u.row(lot)).to_contain_text('20 瓶')


def new_case():
    u.animals()
    u.visit('worker', '异常上报')
    u.claim()
    u.triage('新建病例', '核对交班实物与登记差异')
    u.caselink()
    u.visit('vet', '病例与会诊')
    expect(u.button('耳标 ' + u.tag + '02')).to_be_visible()
    u.clinical_note('专业确认', '演示批次清单核对完整，模拟二次审核')


def prescription_return():
    u.draft()
    u.choose('demo_consult', root=u.drawer)
    u.rx_action('提交复核', '独立核查包装记录')
    u.rx_open('consult')
    u.rx_action('退回修订', '请补充模拟包装核对说明')
    u.select_role('vet')
    u.close_panel()
    u.click('刷新')
    expect(u.row(u.case_no)).to_contain_text('已退回')
    u.click(u.case_no + ' · V1')
    u.click('另建修订版', u.drawer)
    u.choose('演示批次清单核对完整', 0, u.drawer)
    u.choose('QY-2612-B', 1, u.drawer)
    u.choose('原栏', 2, u.drawer)
    u.choose('demo_worker', 3, u.drawer)
    u.field('开具依据', '补全演示样品核对流程', u.drawer)
    u.choose('青禾模拟口服液', 4, u.drawer)
    u.field('执行要求', '培训包装逐袋登记，严禁实际用药', u.drawer)
    u.field('限制项及解除条件', '仅供演示，核查后解除登记限制', u.drawer)
    u.date('有效期至', u.when(10), u.drawer)
    u.save('保存草稿', u.drawer, '另建处方修订版')
    expect(u.drawer).to_contain_text('V2')
    u.choose('demo_consult', root=u.drawer)
    u.rx_action('提交复核', '补充说明后再次提交')
    expect(u.drawer).to_contain_text('待复核')
    u.rx_action('撤回处方', '培训任务结束，撤回未生效演示处方')
    expect(u.drawer).to_contain_text('已撤回')
    u.close_panel()
    expect(u.row(u.case_no + ' · V1')).to_contain_text('已退回')
    expect(u.row(u.case_no + ' · V2')).to_contain_text('已撤回')
    u.visit('worker', '处方与用药')
    expect(u.row('PH-2 · V1')).to_be_visible()
    expect(u.row(u.case_no)).to_have_count(0)
    u.pages.pop('consult').close()


def window(hours):
    u.drawer.get_by_placeholder('开始时间').fill(u.when(-0.1))
    end = u.drawer.get_by_placeholder('结束时间')
    end.fill(u.when(hours))
    end.press('Enter')
    end.press('Tab')


def prepare_partial():
    u.visit('vet', '防疫计划')
    u.click('拟定计划')
    u.field('计划编号', u.tag, u.drawer)
    u.field('计划名称', '交接核验' + u.tag, u.drawer)
    u.choose('QY-2612-B', root=u.drawer)
    u.field('复查要求', '分班点验演示档案，核实各班记录合计', u.drawer)
    window(3)
    u.choose('青禾育成二栏', 1, u.drawer)
    u.field('目标头数', 17, u.drawer)
    u.save('保存草稿', u.drawer)
    u.click('确认整批计划', u.drawer)
    u.save('确认整批计划')
    u.drawer.wait_for(state='hidden')
    u.preventive_step('manager', '派发任务')


def grant_preview():
    u.visit('manager', '成员与分工')
    u.click('调整授权', u.row('demo_worker'))
    expect(u.dialog).to_contain_text('预计影响 0 项未结工作')
    u.choose('演示一栏', 1)
    expect(u.dialog).to_contain_text('青禾育成二栏')
    expect(u.dialog).to_contain_text('防疫')
    u.click('添加授权', u.dialog)
    u.choose('青禾育成二栏', 3)
    expect(u.dialog).to_contain_text('预计影响 0 项未结工作')
    u.choose('演示一舍', 3)
    expect(u.dialog).to_contain_text('预计影响 0 项未结工作')
    u.click('取消', u.dialog)
    expect(u.row('demo_worker')).to_contain_text('演示一舍')
    print('调岗预览已核对，取消不保存', flush=True)


def partial_record(amount, note):
    u.visit('worker', '防疫计划')
    u.click('交接核验' + u.tag)
    u.field('本次完成头数', amount, u.drawer)
    u.date('实际发生时间', u.when(0), u.drawer)
    u.note(note, u.drawer)
    u.click('提交现场记录', u.drawer)
    u.save('提交现场记录')
    u.drawer.wait_for(state='hidden')


def reschedule():
    partial_record('7', '首班完成 7 份清单，10 份待交班核对')
    expect(u.row(u.tag)).to_contain_text('7 / 17')
    u.visit('vet', '防疫计划')
    u.click('交接核验' + u.tag)
    u.click('调整剩余任务', u.drawer)
    expect(u.drawer).to_contain_text('剩余 10 头')
    window(5)
    u.choose('青禾育成二栏', root=u.drawer)
    u.field('调整原因', '后班复核，延长清单点验时间', u.drawer)
    u.click('确认调整', u.drawer)
    u.save('确认调整')
    u.drawer.wait_for(state='hidden')
    expect(u.row(u.tag)).to_contain_text('V2')
    u.preventive_step('manager', '派发任务')
    partial_record('10', '第二班核对 10 份，累计 17 份')
    expect(u.row(u.tag)).to_contain_text('17 / 17')
    u.preventive_step('vet', '复查完成')
    expect(u.row(u.tag)).to_contain_text('已复查')


def task_record(action, text, attach=False):
    u.click(action, u.drawer)
    if action != '开始执行':
        u.field('实际对象', '二栏演示个体 ' + u.tag + '02')
        u.field('已完成事项', text)
        u.note('换班请重新分派' if action == '报告受阻' else '已按交班材料逐项校对')
    if attach:
        upload = Path(__file__).resolve().parents[1] / 'public/brand/pig.jpg'
        u.dialog.locator('input[type=file]').set_input_files(upload)
        expect(u.dialog).to_contain_text('图片 1')
    u.save('确认提交', action=action)


def blocked_care():
    u.visit('vet', '病例与会诊')
    expect(u.button('耳标 ' + u.tag + '02')).to_be_visible()
    u.plan()
    u.visit('worker', '处置任务')
    u.click('查看', u.row(u.case_no))
    task_record('开始执行', '')
    task_record('部分完成', '先核对耳号')
    task_record('报告受阻', '耳号核对完成，登记单待后班提供')
    expect(u.drawer).to_contain_text('受阻')
    u.visit('manager', '处置任务')
    u.click('查看', u.row(u.case_no))
    u.click('分派', u.drawer)
    u.choose('demo_worker')
    u.note('材料补齐，重新分派本栏负责人')
    u.save('确认提交', action='受阻任务重新分派')
    expect(u.drawer).to_contain_text('待执行')
    u.select_role('worker')
    u.close_panel()
    u.click('刷新')
    expect(u.row(u.case_no)).to_contain_text('待执行')
    u.click('查看', u.row(u.case_no))
    task_record('开始执行', '')
    task_record('全部完成', '本轮记录完成')
    task_record('历史补传', '补充模拟留档图片，使用项目小猪标识作占位', True)
    expect(u.drawer).to_contain_text('待核实')
    u.visit('vet', '处置任务')
    u.choose('已完成', root=u.p.locator('.mz-list-toolbar'))
    u.click('查看', u.row(u.case_no))
    u.click('查看图片', u.drawer)
    expect(u.drawer.locator('.el-image img').first).to_be_visible()
    u.click('核实反馈', u.drawer)
    u.note('已确认补录留档与原完成记录一致')
    u.save('确认提交', action='核实历史反馈')
    expect(u.drawer).to_contain_text('已核实')
    u.followup()
    u.click('重开病例')
    u.field('变更原因', '演练结案后补查交接档案')
    u.save('确认提交', action='重开病例')
    expect(u.p.get_by_text('第 2 轮 · 评估中', exact=False).first).to_be_visible()


def triage_extra():
    original = u.report
    u.visit('worker', '异常上报')
    u.claim()
    u.click('查看', u.row(u.report))
    u.click('判定重复', u.drawer)
    u.choose(original)
    u.note('同一耳牌、同一交接事项重复上报')
    u.save('确认判定重复')
    u.visit('worker', '健康巡检')
    u.visit('worker', '异常上报')
    expect(u.row(u.report)).to_contain_text('已判重')
    u.report = u.incident('饮水表读数与上次交接单不一致，请核对')
    u.visit('manager', '健康巡检')
    u.visit('manager', '异常上报')
    u.click('分派兽医', u.row(u.report))
    u.choose('demo_vet')
    u.note('当班复点')
    u.save(action='分派复点事项')
    u.visit('vet', '异常上报')
    u.visit('vet', '接诊队列')
    u.click('接诊', u.row(u.report))
    u.save('确认接诊')
    u.click('查看', u.row(u.report))
    u.click('关闭异常', u.drawer)
    u.field('处理原因', '核对后确认表格行号错位')
    u.field('给上报人的反馈', '已核对交接单，现场无异常')
    u.save('确认关闭异常')
    u.select_role('worker')
    u.click('刷新')
    expect(u.row(u.report)).to_contain_text('已关闭')
    u.triage('申请复核', '请求复核登记表另一个时段')
    u.select_role('vet')
    u.click('刷新')
    expect(u.row(u.report)).to_contain_text('待复核')
    u.click('查看', u.row(u.report))
    u.click('维持关闭', u.drawer)
    u.field('处理原因', '交班表两个时段复核完毕')
    u.field('给上报人的反馈', '再次核对无误，已反馈')
    u.save('确认维持关闭')
    u.select_role('worker')
    u.click('刷新')
    expect(u.row(u.report)).to_contain_text('已关闭')


def stock_review():
    u.visit('manager', '存栏流水')
    source = u.p.locator('tr:visible').filter(has_text='QY-2612-B').filter(has_text='入栏').first
    u.click('盘点更正', source)
    u.field('正确的变动总头数', '16')
    u.note('回查演示差异，检查后续单据 ' + u.tag)
    u.dialog.get_by_text('已有后续记录，申请历史核查').click()
    u.dialog.get_by_text('保留原始记录', exact=False).last.click()
    u.save(action='历史更正核查申请')
    u.visit('manager', '历史更正核查')
    u.click('核查差异', u.row(u.tag))
    expect(u.dialog).to_contain_text('QY-2612-B')
    u.choose('驳回申请')
    u.note('核查反映交接重计，原流水 17 头准确，驳回模拟更正')
    u.save(action='驳回更正')
    u.click('查看核查', u.row(u.tag))
    expect(u.dialog).to_contain_text('原流水 17 头准确')
    u.dialog.locator('.el-dialog__close').first.click()
    u.visit('manager', '分栏存栏')
    expect(u.row('QY-2612-B')).to_contain_text('17')


def shift():
    u.visit('manager', '异常上报')
    u.p.get_by_text('兽医值班', exact=True).click()
    u.click('安排值班')
    u.choose('demo_consult')
    u.date('开始时间', u.when(1))
    u.date('结束时间', u.when(2))
    u.save(action='安排值班')
    u.click('取消值班', u.row('demo_consult'))
    u.note('排班演练结束，取消尚未开始的班次')
    u.save(action='取消值班')
    expect(u.row('demo_consult')).to_contain_text('已撤销')


def run():
    for stage in (reversal, stock_source, new_case, prescription_return, prepare_partial,
                  grant_preview, reschedule, blocked_care, triage_extra, stock_review, shift):
        print(stage.__name__, flush=True)
        stage()
    assert not u.faults, u.faults
    print('成功回执', len(u.writes), flush=True)


if __name__ == '__main__':
    with sync_playwright() as playwright:
        u.launch(playwright)
        try:
            run()
        except Exception as error:
            print('回归失败', type(error).__name__, '成功回执', len(u.writes), '请求错误', u.faults)
            raise SystemExit(1) from None
        finally:
            u.browser.close()
