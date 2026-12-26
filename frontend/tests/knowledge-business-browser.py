"""Chrome UI exercises for the disposable V96 demo, never a shared database.

Set PIGHEALTH_WEB_URL, PIGHEALTH_QA_API_PORT, PIGHEALTH_QA_WRITE (the
muzhi_qa_demo_* database), and PIGHEALTH_QA_PASSWORD. Do not enable real mail,
reminders or remote models. All mutations use visible controls. No API fixtures.
"""
import os
import re
import secrets
import sys
from pathlib import Path
from time import monotonic
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright

BRAND = Path(__file__).resolve().parents[1] / 'public' / 'brand'


def log(*words):
    print(*words, flush=True)


def button(root, label):
    return root.get_by_role('button', name=label, exact=True).first


def click(root, label):
    button(root, label).click()


def dialog(page):
    return page.locator('.el-dialog:visible').last


def drawer(page):
    return page.locator('.el-drawer:visible').last


def form(root, label):
    return root.locator('.el-form-item').filter(
        has=root.page.locator('label').filter(has_text=re.compile('^' + label + '$')))


def field(root, label, value):
    form(root, label).locator('input:visible, textarea:visible').first.fill(value)


def fill_secret(locator, value):
    # Playwright's timeout log for fill() can include the literal value.
    try:
        locator.fill(value)
    except Exception:
        raise RuntimeError('输入一次性凭据或密码失败，已省略内容') from None


def choose(page, selector, label):
    selector.click()
    page.get_by_role('option', name=label, exact=True).first.click()


def close(page):
    page.keyboard.press('Escape')
    expect(page.locator('.el-dialog:visible,.el-drawer:visible')).to_have_count(0)


def prompt(page, confirm='确认'):
    box = dialog(page)
    box.locator('textarea:visible,input:visible').first.fill(NOTE)
    click(box, confirm)
    expect(box).not_to_be_visible()


def visit(page, title):
    entry = page.get_by_role('menuitem', name=title, exact=True)
    expect(entry).not_to_have_class(re.compile(r'\bis-disabled\b'))
    entry.click()
    expect(entry).to_have_class(re.compile(r'\bis-active\b'))
    page.wait_for_load_state('networkidle', timeout=35000)
    log('进入', title)


def check_width(page):
    for width in (390, 1366):
        page.set_viewport_size({'width': width, 'height': 810})
        page.wait_for_timeout(330)
        assert page.evaluate('document.documentElement.scrollWidth') <= width, width


def login(role, credentials=None):
    page = browser.new_page(viewport={'width': 1366, 'height': 810})
    page.set_default_timeout(60000)
    expect.set_options(timeout=60000)
    page.on('pageerror', lambda error: faults.append(type(error).__name__))

    def observed(response):
        loc = urlsplit(response.url)
        if response.status >= 400 and not (response.status == 401 and loc.path.endswith('/me')):
            faults.append((response.request.method, response.status, loc.path.split('/')[3:4]))

    def local_only(route):
        loc = urlsplit(route.request.url)
        if loc.scheme in ('http', 'https') and (loc.hostname != '127.0.0.1' or loc.port not in ports):
            faults.append('unexpected origin')
            route.abort()
        else:
            route.continue_()

    page.route(re.compile(r'^https?://(?!127\.0\.0\.1:(?:' + '|'.join(map(str, ports)) + ')/)'), local_only)
    pending = {}

    def track(req):
        if '/api/' in req.url:
            pending[req] = monotonic()

    def done(req):
        start = pending.pop(req, None)
        if start and monotonic() - start > 3:
            parts = urlsplit(req.url).path.split('/')
            log('超 3 秒', req.method, parts[3], round(monotonic() - start, 1))

    page.on('request', track)
    page.on('requestfinished', done)
    page.on('requestfailed', done)
    page.on('response', observed)
    page.goto(web.rstrip('/') + '/workspace')
    if credentials:
        account, password, token = credentials
        if token:
            click(page, '激活账号 / 忘记密码')
            fill_secret(page.get_by_placeholder('由平台管理员提供'), token)
            fill_secret(page.get_by_placeholder('至少 12 个字符'), password)
            click(page, '设置密码')
    else:
        account, password = 'demo_' + role, os.environ['PIGHEALTH_QA_PASSWORD']
    page.get_by_placeholder('请输入账号').fill(account)
    fill_secret(page.get_by_placeholder('请输入密码'), password)
    click(page, '登录')
    page.locator('.work-header').wait_for()
    if role in ('worker', 'manager', 'vet'):
        choose(page, page.locator('.work-space'), re.compile('DEMO_LOCAL'))
        page.get_by_role('menuitem', name='智能问答', exact=True).wait_for()
        expect(page.get_by_role('menuitem', name='账号管理')).to_have_count(0)
    if role == 'worker':
        for label in ['知识库', '专业复核', '文章管理', '操作审计']:
            expect(page.get_by_role('menuitem', name=label, exact=True)).to_have_count(0)
    log(role, '登录成功')
    return page


def download(page, root, label):
    with page.expect_download() as download_info:
        click(root, label)
    result = download_info.value
    data = result.path().read_bytes()
    assert data
    result.delete()
    return data


def publication(page, row):
    click(row, '入库详情')
    detail = drawer(page)
    detail.get_by_role('tab', name='复核与发布').click()
    expect(detail.locator('.publication-workspace')).to_be_visible()
    return detail


def ask(role, keyword=None, public=False):
    page = login(role)
    visit(page, '智能问答')
    click(page, '新建会话')
    box = dialog(page)
    field(box, '会话名称', NOTE)
    if not keyword:
        box.get_by_text('异常统计', exact=True).click()
    elif public:
        box.get_by_text('仅公共资料', exact=True).click()
    click(box, '创建')
    expect(box).not_to_be_visible()
    selectors = page.locator('.selectors')
    for option in ('仅展示原文', '仅关键词', '保留融合排序'):
        expect(selectors).to_contain_text(option)
    question = page.get_by_placeholder('输入资料问题')
    question.fill(keyword or '当前统计范围共收到多少条上报？')
    click(page, '发送问题')
    message = page.locator('[role=log] article:not(.mine)').last
    source = re.compile('查看原文' if keyword else '业务快照')
    message.get_by_role('button', name=source).first.click(timeout=60000)
    detail = drawer(page)
    expect(detail).to_contain_text(keyword or '有效')
    check_width(page)
    close(page)
    click(message, '有帮助')
    expect(button(message, '有帮助')).to_have_attribute('aria-pressed', 'true')
    click(message, '引用不符')
    expect(button(message, '引用不符')).to_have_attribute('aria-pressed', 'true')
    click(message, '引用不符')
    expect(button(message, '引用不符')).to_have_attribute('aria-pressed', 'false')
    click(message, '生成追问草稿')
    expect(question).not_to_have_value('')
    question.fill('')
    log(role, '仅本地检索、核对引用、提交与撤销反馈、追问草稿')
    return page


def library(public=True):
    owner = login('admin' if public else 'manager')
    visit(owner, '知识库')
    click(owner, '新建知识库')
    box = dialog(owner)
    code = TAG + ('P' if public else 'F')
    title = '值班交接登记说明' + code
    field(box, '库编码', code)
    field(box, '库名称', '值班交接资料' + code)
    choose(owner, box.locator('.el-select'), '全部授权角色')
    click(box, '确认创建')
    expect(box).not_to_be_visible()
    expect(owner.locator('.library')).to_contain_text(code)
    click(owner, '登记文档')
    field(box, '来源标识', code)
    field(box, '文档标题', title)
    text = (f'# {title}\n\n本份材料仅用于离线演练。交接索引编号 {code} 。'
            '交接人和接班人共同核对值班日期、班次、记录编号及尚未完成的事项。'
            '按班次汇总现场记录，逐项交接，记录交接时间。台账由当班人员核实，'
            '如有记录缺失，先咨询上一班次值班人并保留说明。此材料不用于诊疗。')
    if public:
        expect(button(box, '选择原件')).to_be_enabled()
        box.locator('input[type=file]').set_input_files({
            'name': code + '.md', 'mimeType': 'text/markdown', 'buffer': text.encode()})
        expect(box).to_contain_text(code + '.md')
    else:
        box.get_by_text('在线撰写', exact=True).click()
        box.locator('[contenteditable=true]').fill(text, timeout=35000)
    click(box, '提交入库')
    expect(box).not_to_be_visible()
    row = owner.locator('.library article').filter(has_text=title)
    expect(row).to_contain_text('待复核', timeout=45000)
    log('初次登记、解析及分块', code)
    click(row, '主题与有效期')
    field(box, '主题', '值班交接')
    click(box, '保存')
    expect(row).to_contain_text('值班交接 ·')
    click(row, '入库详情')
    detail = drawer(owner)
    expect(detail).to_contain_text('质量概览')
    data = download(owner, detail, '下载原件')
    assert code in data.decode('utf-8')
    click(detail, '预览原件')
    expect(dialog(owner)).to_contain_text(code)
    owner.keyboard.press('Escape')
    expect(dialog(owner)).not_to_be_visible()
    for tab in ('清洗正文', '分块与定位', '复核与发布'):
        detail.get_by_role('tab', name=tab).click()
    choose(owner, detail.locator('.publication-form .el-select').first, 'demo_vet')
    click(detail, '指派复核')
    expect(detail.locator('.document-status')).to_have_text('复核中')
    close(owner)
    vet = login('vet')
    if public:
        choose(vet, vet.locator('.work-space'), '个人空间')
        expect(vet.locator('.work-space')).to_contain_text('个人空间')
        expect(vet.get_by_role('menuitem', name='工作台')).to_have_count(0)
    visit(vet, '专业复核')
    task = vet.locator('article').filter(has_text=title)
    click(task, '核对材料')
    review = drawer(vet)
    expect(review).to_contain_text(code)
    assert download(vet, review, '下载原件') == data
    review.get_by_text('质量报告', exact=True).click()
    review.get_by_text('清洗正文', exact=True).click()
    expect(button(review, '复核通过')).to_be_disabled()
    review.get_by_placeholder('填写复核依据').fill('合成样例，原件和分块均已核对。' + NOTE)
    click(review, '复核通过')
    expect(task).to_have_count(0)
    vet.close()
    click(owner.locator('.library'), '刷新')
    expect(row).to_contain_text('待抽检发布')
    detail = publication(owner, row)
    expect(detail.locator('.publication-form').first).to_contain_text('仅关键词')
    search = detail.get_by_placeholder('输入用于核验')
    search.fill(code)
    click(detail, '查询线上版本')
    expect(detail.locator('.result-summary')).to_contain_text('命中 0 条')
    click(detail, '抽检候选版本')
    expect(detail).to_contain_text('候选已通过抽检', timeout=20000)
    expect(detail).to_contain_text('最近一次抽检')
    detail.get_by_placeholder('记录发布').fill(NOTE)
    click(detail, '发布此版本')
    click(dialog(owner), '确定')
    expect(detail.locator('.document-status')).to_have_text('已发布')
    search.fill(code)
    click(detail, '查询线上版本')
    expect(detail.locator('.retrieval-results')).to_contain_text(code)
    close(owner)
    log('复核、候选抽检、对照和发布', code)
    reader = ask('worker', code, public)
    detail = publication(owner, row)
    detail.get_by_placeholder('记录发布').fill(NOTE)
    click(detail, '撤回')
    click(dialog(owner), '确定')
    expect(detail.locator('.document-status')).to_have_text('已撤回')
    click(reader, '刷新')
    expect(reader.locator('[role=log]')).to_contain_text('回答内容已隐藏')
    log('撤回后重新核验历史引用', code)
    reader.close()
    owner.close()


def article():
    owner = login('admin')
    visit(owner, '文章管理')
    check_width(owner)
    click(owner, '新建文章')
    panel = drawer(owner)
    title = '交接记录常见项目' + TAG
    expect(button(panel, '保存文章')).to_be_disabled()
    panel.get_by_placeholder('请输入文章标题').fill(title)
    choose(owner, panel.locator('.el-select'), '饲养管理')
    panel.get_by_placeholder('概括文章内容').fill('介绍值班登记与交接注意事项。')
    panel.get_by_placeholder('资料名称、作者或出处').fill(NOTE)
    panel.locator('[contenteditable=true]').fill('独立演练：请核对交接台账的日期和记录编号。', timeout=35000)
    panel.locator('input[type=file]').first.set_input_files(BRAND / 'pig.jpg')
    expect(button(panel, '替换封面')).to_be_visible()
    panel.get_by_placeholder('配图说明').fill('值班登记图例')
    panel.locator('input[type=file]').last.set_input_files(BRAND / 'pig.jpg')
    expect(panel.locator('[contenteditable=true] img[alt=值班登记图例]')).to_be_visible()
    click(panel, '保存文章')
    expect(panel.locator('.article-reading')).to_contain_text(title)

    def transition(action, after):
        click(panel, action)
        prompt(owner, '确认' + action)
        expect(button(panel, after)).to_be_visible()

    transition('发布', '撤回')
    reader = login('worker')
    visit(reader, '健康科普')
    area = reader.locator('.article-page')
    reader.get_by_placeholder('搜索标题或摘要').fill(TAG)
    click(area, '查询')
    row = area.locator('.article-row').filter(has_text=TAG)
    click(row, '阅读全文')
    reading = drawer(reader)
    expect(reading.locator('.article-body')).to_contain_text('交接台账')
    image = reading.locator('.article-body img')
    expect(image).to_be_visible()
    expect(image).to_have_attribute('alt', '值班登记图例')
    expect(button(reading, '编辑')).to_have_count(0)
    check_width(reader)
    close(reader)
    transition('撤回', '编辑')
    click(area, '查询')
    expect(row).to_have_count(0)
    click(panel, '编辑')
    panel.get_by_placeholder('概括文章内容').fill('本示例已更正并留档。')
    click(panel, '保存文章')
    expect(panel.locator('.article-reading')).to_contain_text('本示例已更正并留档')
    transition('归档', '恢复草稿')
    transition('恢复草稿', '编辑')
    transition('归档', '恢复草稿')
    log('图文发布、养殖人员查看、撤回后不可见、编辑、归档、恢复与再次归档')


def export_csv(page, kind):
    click(page, '导出 CSV')
    panel = drawer(page)
    click(panel, '申请并生成')
    row = panel.locator('article').filter(has_text=kind).first
    data = download(page, row, '下载 CSV')
    assert ',' in data.decode('utf-8-sig')
    log(kind, '申请生成与下载验证')
    close(page)


def audit():
    admin = login('admin')
    visit(admin, '操作审计')
    check_width(admin)
    export_csv(admin, '审计汇总')


def profile(member, account):
    click(member, '进入个人中心')
    area = member.locator('.profile-page')
    expect(area).to_contain_text(account)
    field(area, '昵称', TAG)
    field(area, '真实姓名', '演练接班人')
    field(area, '个人简介', NOTE)
    email = member.get_by_placeholder('可选，联系邮箱')
    if email.is_editable():
        email.fill('invalid-address')
        expect(button(area, '保存资料')).to_be_disabled()
        email.fill('test@example.invalid')
    click(area, '保存资料')
    expect(member.locator('.profile-name')).to_have_text(TAG)
    field(area, '昵称', '临时输入')
    click(area, '重置')
    expect(member.get_by_placeholder('设置展示昵称')).to_have_value(TAG)
    area.locator('input[type=file]').set_input_files(BRAND / 'pig.jpg')
    expect(button(area, '恢复默认')).to_be_visible()
    click(area, '刷新资料')
    expect(area.locator('.profile-large-avatar img')).to_be_visible()
    check_width(member)
    click(area, '恢复默认')
    click(dialog(member), '确定')
    expect(button(area, '恢复默认')).not_to_be_visible()
    click(area, '返回工作区')
    log('独立账号资料、邮箱格式校验、头像与资料刷新')


def command(page, title, row=None, inputs=None, token=False):
    click(row or page, title)
    box = dialog(page)
    expect(box).to_contain_text(title)
    for label, value in (inputs or {}).items():
        field(box, label, value)
    if box.locator('textarea:visible').count():
        field(box, '操作原因', NOTE)
    click(box, '确认')
    value = None
    if token:
        value = box.get_by_label('一次性凭据').input_value()
        assert value
        click(box, '已保存并关闭')
    expect(box).not_to_be_visible()
    page.wait_for_load_state('networkidle', timeout=30000)
    log(title, '完成')
    return value


def isolated_account(admin, suffix=''):
    visit(admin, '账号管理')
    account = 'qa_' + TAG.lower() + suffix
    password = secrets.token_urlsafe(20) + 'Aa1'
    command(admin, '创建账号', inputs={'登录账号': account}, token=True)
    row = admin.locator('tr:visible').filter(has_text=account)
    expect(row).to_have_count(1)
    token = command(admin, '重发验证码', row, token=True)
    member = login('temporary', (account, password, token))
    expect(member.get_by_role('menuitem', name='账号管理')).to_have_count(0)
    click(admin, '刷新')
    expect(button(row, '授予管理权')).to_be_enabled()
    return member, account, password, row


def governance():
    admin = login('admin')
    member, account, password, row = isolated_account(admin)
    profile(member, account)
    other = login('temporary', (account, password, None))
    command(admin, '全部下线', row)
    for page in [member, other]:
        page.reload()
        expect(button(page, '登录')).to_be_visible()
        page.close()
    command(admin, '停用', row)
    command(admin, '启用', row)
    command(admin, '授予管理权', row)
    try:
        temporary = login('temporary', (account, password, None))
        visit(temporary, '账号管理')
        mine = temporary.locator('tr:visible').filter(has_text=account)
        expect(mine).to_have_count(1)
        expect(button(mine, '撤销管理权')).to_have_count(0)
    finally:
        command(admin, '撤销管理权', row)
    temporary.reload()
    expect(button(temporary, '登录')).to_be_visible()
    temporary.close()
    member = login('temporary', (account, password, None))
    expect(member.get_by_role('menuitem', name='账号管理')).to_have_count(0)
    command(admin, '停用', row)
    log('双会话失效、重新登录、停用启用、授权撤权与权限边界')


def farm():
    admin = login('admin')
    member, account, _, _ = isolated_account(admin)
    visit(admin, '猪场管理')
    name = '交接演练场' + TAG
    invitation = command(admin, '登记猪场', inputs={'编码': TAG, '名称': name, '首任管理者账号': account}, token=True)
    click(member, '处理邀请')
    fill_secret(form(dialog(member), '入场邀请码').locator('input:visible'), invitation)
    click(dialog(member), '接受邀请')
    expect(dialog(member)).not_to_be_visible()
    visit(member, '登录设备')
    member.get_by_text(re.compile('猪场启停申请')).first.click()
    member.get_by_role('button', name=name + ' · 申请冻结').wait_for()
    visit(admin, '工作台')
    click(admin, '导出授权')
    grant = drawer(admin).locator('article').filter(has_text=account)
    expect(grant).to_have_count(1)
    click(grant, '授权导出')
    prompt(admin)
    expect(button(grant, '撤销授权')).to_be_visible()
    choose(member, member.locator('.work-space'), re.compile(TAG))
    visit(member, '工作台')
    click(member, '高级数据分析')
    export_csv(member, '高级健康分析')
    member.get_by_text('每日趋势与明细', exact=True).click()
    export_csv(member, '每日趋势')
    click(grant, '撤销授权')
    prompt(admin)
    expect(button(grant, '授权导出')).to_be_visible()
    close(admin)
    click(member, '导出 CSV')
    expect(drawer(member)).to_contain_text('需要平台管理员单独授予导出权限')
    expect(button(drawer(member), '下载 CSV')).to_have_count(0)
    close(member)
    choose(member, member.locator('.work-space'), '个人空间')
    expect(member.get_by_role('menuitem', name='工作台')).to_have_count(0)
    visit(member, '登录设备')
    member.get_by_text(re.compile('猪场启停申请')).first.click()
    for action, outcome in [('申请冻结', '驳回'), ('申请冻结', '同意并执行'), ('申请恢复', '同意并执行')]:
        click(member, name + ' · ' + action)
        prompt(member)
        expect(member.locator('tr:visible').filter(has_text=name).first).to_contain_text('待平台处理')
        visit(admin, '账号管理')
        visit(admin, '猪场管理')
        admin.get_by_text(re.compile('猪场启停申请')).first.click()
        request = admin.locator('tr:visible').filter(has_text=name).filter(has_text='待平台处理')
        click(request, outcome)
        prompt(admin)
        expect(request).to_have_count(0)
        member.reload()
        visit(member, '登录设备')
        member.get_by_text(re.compile('猪场启停申请')).first.click()
        expected = '已驳回' if outcome == '驳回' else '已同意'
        expect(member.locator('tr:visible').filter(has_text=name).first).to_contain_text(expected)
        log(action, expected)
    visit(admin, '猪场管理')
    target = admin.locator('tr:visible').filter(has_text=name).filter(has_text='正常')
    command(admin, '冻结', target)
    target = admin.locator('tr:visible').filter(has_text=name).filter(has_text='紧急接任')
    command(admin, '恢复', target)


def run(scenarios=None):
    global browser, web, ports, faults, TAG, NOTE
    web = os.environ['PIGHEALTH_WEB_URL'].rstrip('/')
    api_port = int(os.environ['PIGHEALTH_QA_API_PORT'])
    if (not re.fullmatch(r'http://127\.0\.0\.1:[1-9]\d{4}', web) or
            not 10000 <= api_port < 65536 or
            not re.fullmatch(r'muzhi_qa_demo_[a-z0-9_]+', os.environ.get('PIGHEALTH_QA_WRITE', ''))):
        raise RuntimeError('Requires dedicated loopback ports and explicit disposable database confirmation')
    ports = {urlsplit(web).port, api_port}
    groups = scenarios or {
        'governance': governance,
        'farm': farm,
        'article': article,
        'audit': audit,
        'public': library,
        'private': lambda: library(False),
        'stats': lambda: ask('manager'),
    }
    if (not os.environ.get('PIGHEALTH_QA_PASSWORD') or not __debug__ or
            any(key not in groups for key in sys.argv[1:])):
        raise RuntimeError('Check the QA password, scenario names and Python assertions')
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel='chrome', headless=True)
        for scenario in (sys.argv[1:] or groups):
            TAG = 'QA' + secrets.token_hex(5).upper()
            NOTE = '独立演示库界面回归 ' + TAG
            faults = []
            log(TAG, scenario)
            try:
                groups[scenario]()
                assert not faults, faults
                log('通过', scenario)
            except Exception as error:
                # Playwright errors can echo form values and one-time credentials.
                log('回归失败', type(error).__name__, '异常响应', faults)
                raise SystemExit(1) from None
            finally:
                for context in browser.contexts:
                    context.close()
        browser.close()


if __name__ == '__main__':
    run()
