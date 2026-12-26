"""Synthetic catalog and source lifecycle. Same isolation requirements as knowledge-business-browser.py."""
import importlib.util
from datetime import date, timedelta
from pathlib import Path

from playwright.sync_api import expect

spec = importlib.util.spec_from_file_location('qa', Path(__file__).with_name('knowledge-business-browser.py'))
qa = importlib.util.module_from_spec(spec)
spec.loader.exec_module(qa)
login, visit, click, choose = qa.login, qa.visit, qa.click, qa.choose
dialog, drawer, field, log = qa.dialog, qa.drawer, qa.field, qa.log


def source(admin, vet, number):
    box = dialog(admin)
    code = qa.TAG
    if number == 1:
        visit(admin, '知识库')
        click(admin, '新建知识库')
        field(box, '库编码', code)
        field(box, '库名称', '目录归档演练' + code)
        choose(admin, box.locator('.el-select'), '全部授权角色')
        click(box, '确认创建')
        expect(admin.locator('.library')).to_contain_text(code)
        click(admin, '登记文档')
        field(box, '来源标识', code)
    else:
        click(admin.locator('.library article').filter(has_text=code).first, '上传新版')
    title = '目录归档演练' + code + '第' + str(number) + '版'
    field(box, '文档标题', title)
    payload = (f'# {title}\n\n离线软件演练索引 {code} 。虚构条目用于测试目录归档、查询与撤回。'
               '登记员按编号、分类、名称及别名交叉核对，复核员检查目录版本及引用位置。'
               '资料管理员登记复核结果，定期查看目录状态并核对当前版本。本材料不用于诊疗。')
    expect(qa.button(box, '选择原件')).to_be_enabled()
    box.locator('input[type=file]').set_input_files({
        'name': code + '.md', 'mimeType': 'text/markdown', 'buffer': payload.encode()})
    expect(box).to_contain_text(code + '.md')
    click(box, '提交入库')
    row = admin.locator('.library article').filter(has_text=title)
    expect(row).to_contain_text('待复核', timeout=35000)
    log('解析完成', title)
    publish(admin, vet, row, title)
    return row


def publish(admin, vet, row, title, renewal=False, rollback=False):
    detail = qa.publication(admin, row)
    choose(admin, detail.locator('.publication-form .el-select').first, 'demo_vet')
    if renewal:
        day(detail.get_by_placeholder('选择新的有效期末日'), 7)
    click(detail, '指派续审' if renewal else '指派复核')
    expect(detail.locator('.document-status')).to_have_text('复核中')
    qa.close(admin)
    visit(vet, '专业复核')
    click(vet, '刷新任务')
    task = vet.locator('article').filter(has_text=title)
    click(task, '核对材料')
    proof = drawer(vet)
    expect(proof).to_contain_text(qa.TAG)
    if renewal:
        expect(proof).to_contain_text('同原件续审')
    proof.get_by_text('清洗正文', exact=True).click()
    proof.get_by_placeholder('填写复核依据').fill('合成软件目录登记材料，已核对原文。')
    click(proof, '复核通过')
    expect(task).to_have_count(0)
    click(admin.locator('.library'), '刷新')
    expect(row).to_contain_text('待抽检发布')
    detail = qa.publication(admin, row)
    expect(detail.locator('.publication-form').first).to_contain_text('仅关键词')
    detail.get_by_placeholder('输入用于核验').fill(qa.TAG)
    click(detail, '抽检候选版本')
    expect(detail).to_contain_text('候选已通过抽检', timeout=20000)
    detail.get_by_placeholder('记录发布').fill(qa.NOTE)
    click(detail, '回退至此版本' if rollback or renewal else '发布此版本')
    click(dialog(admin), '确定')
    expect(detail.locator('.document-status')).to_have_text('已发布')
    qa.close(admin)
    log('已抽检发布', title)


def day(control, offset):
    control.fill((date.today() + timedelta(days=offset)).isoformat())
    control.press('Enter')
    control.press('Tab')


def setup():
    admin, vet = login('admin'), login('vet')
    choose(vet, vet.locator('.work-space'), '个人空间')
    expect(vet.locator('.work-space')).to_contain_text('个人空间')
    expect.set_options(timeout=12000)
    admin.set_default_timeout(12000)
    vet.set_default_timeout(12000)
    return admin, vet


def lifecycle():
    admin, vet = setup()
    row = source(admin, vet, 1)
    title = '目录归档演练' + qa.TAG + '第1版'
    source(admin, vet, 2)
    publish(admin, vet, row, title, rollback=True)
    click(row, '主题与有效期')
    field(dialog(admin), '主题', '虚构目录归档')
    day(qa.form(dialog(admin), '有效期末日（北京时间）').locator('input'), -1)
    click(dialog(admin), '保存')
    expect(row).to_contain_text('已到期')
    publish(admin, vet, row, title, renewal=True)
    withdraw_source(admin)


def withdraw_source(admin):
    visit(admin, '知识库')
    choose(admin, admin.locator('.library .el-select').first, '目录归档演练' + qa.TAG)
    scope = admin.locator('.library article').filter(has_text='目录归档演练' + qa.TAG)
    live = scope.filter(has_text='已发布')
    expect(live).to_have_count(1)
    detail = qa.publication(admin, live)
    detail.get_by_placeholder('记录发布').fill(qa.NOTE)
    detail.get_by_text('包含该来源所有版本').click()
    click(detail, '撤回')
    expect(dialog(admin)).to_contain_text('撤回此来源所有版本')
    click(dialog(admin), '确定')
    expect(detail.locator('.document-status')).to_have_text('已撤回')
    qa.close(admin)
    expect(live).to_have_count(0)
    log('已撤回演练来源', qa.TAG)


def catalog():
    admin, vet = setup()
    source(admin, vet, 1)
    worker = login('worker')
    expect.set_options(timeout=12000)
    worker.set_default_timeout(12000)
    visit(admin, '疾病与兽药')
    visit(vet, '目录复核')
    visit(worker, '疾病与兽药')
    for kind, suffix in [('疾病', 'D'), ('兽药', 'M')]:
        code = qa.TAG + suffix
        for page in (admin, worker):
            page.get_by_role('tab', name=kind + '目录').click()
        expect(qa.button(worker, '新增' + kind)).to_have_count(0)
        click(admin, '新增' + kind)
        editor = drawer(admin)
        field(editor, '编码', code)
        field(editor, '名称', '虚构' + kind + '目录演示' + code)
        category = qa.form(editor, '分类').locator('input').first
        category.fill('仅演练' + qa.TAG)
        admin.get_by_role('option', name='仅演练' + qa.TAG).click()
        field(editor, '别名', '演练别名' + code)
        editor.locator('[contenteditable=true]').first.fill('虚构目录，仅用于检索演练。')
        editor.locator('[contenteditable=true]').last.fill('严禁用作实际业务依据。')
        editor.get_by_placeholder('按资料名称').fill(qa.TAG)
        click(editor, '检索依据')
        click(editor.locator('article').filter(has_text=qa.TAG), '引用')
        expect(qa.button(editor, '引用')).to_be_disabled()
        for revision in (1, 2):
            choose(admin, qa.form(editor, '复核兽医').locator('.el-select'), 'demo_vet')
            click(editor, '提交复核')
            expect(editor).not_to_be_visible()
            admin.get_by_placeholder('名称、别名或编码').fill(code)
            item = admin.locator('.catalog-list .el-table__row, .catalog-list article').filter(has_text=code).filter(has_text='V' + str(revision))
            expect(item).to_contain_text('待复核')
            click(vet, '刷新')
            vet.get_by_placeholder('名称、别名或编码').fill(code)
            task = vet.locator('.catalog-list .el-table__row, .catalog-list article').filter(has_text=code)
            click(task, '核对材料')
            proof = drawer(vet)
            expect(proof).to_contain_text('分块')
            expect(qa.button(proof, '通过复核')).to_be_disabled()
            proof.get_by_placeholder('复核意见').fill('补全演示说明' if revision == 1 else '复核完成，仅供软件演练')
            click(proof, '退回修改' if revision == 1 else '通过复核')
            expect(task).to_have_count(0)
            click(admin, '刷新')
            expect(item).to_contain_text('已退回' if revision == 1 else '待发布')
            click(item, '查看详情')
            if revision == 1:
                click(editor, '创建新版')
                editor.locator('[contenteditable=true]').first.fill('补全演示说明，虚构目录仅用于检索演练。')
        log(kind, '已退回、创建修订版并通过')
        worker.get_by_placeholder('名称、别名或编码').fill(code)
        click(worker, '刷新')
        expect(worker.get_by_text('暂无匹配条目')).to_be_visible()
        expect(qa.button(editor, '发布目录')).to_be_disabled()
        editor.get_by_placeholder('变更原因').fill(qa.NOTE)
        click(editor, '发布目录')
        expect(item).to_contain_text('已发布')
        click(worker, '刷新')
        worker.get_by_placeholder('名称、别名或编码').fill('演练别名' + code)
        hit = worker.locator('.catalog-list .el-table__row, .catalog-list article').filter(has_text=code)
        click(hit, '查看详情')
        expect(drawer(worker)).to_contain_text('补全演示说明')
        expect(drawer(worker)).to_contain_text('分块')
        expect(qa.button(drawer(worker), '创建新版')).to_have_count(0)
        qa.close(worker)
        click(item, '查看详情')
        editor.get_by_placeholder('变更原因').fill(qa.NOTE)
        click(editor, '撤回目录')
        click(dialog(admin), '确定')
        expect(item).to_contain_text('已撤回')
        click(worker, '刷新')
        expect(worker.get_by_text('暂无匹配条目')).to_be_visible()
        log(kind, '发布、别名检索、依据定位、撤回后不可见')
    withdraw_source(admin)


def checked(scenario):
    def run():
        try:
            scenario()
        except Exception as failure:
            import traceback
            log('失败位置', [frame.lineno for frame in traceback.extract_tb(failure.__traceback__)
                         if frame.filename == __file__])
            raise
    return run


if __name__ == '__main__':
    qa.run({'catalog': checked(catalog), 'lifecycle': checked(lifecycle)})
