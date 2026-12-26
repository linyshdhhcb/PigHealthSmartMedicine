"""Web replay of editorial work, stock movements and non-medicated records checks."""

from datetime import datetime, timedelta, timezone
from decimal import Decimal
import re
from urllib.parse import quote


def stamp(hours=0):
    return (datetime.now(timezone.utc) + timedelta(hours=hours)).isoformat()


def run(d):
    articles(d)
    catalog(d)
    inventory(d)
    prevention(d)


def denied(d, role, path, status):
    try:
        d.get(role, path)
    except RuntimeError as exc:
        if f" HTTP {status} " in str(exc):
            return
        raise
    raise RuntimeError(f"Unexpected read access for {role} to {path}")


def submit(page, button, path):
    """Wait for the actual form POST. Never submit a second time after an ambiguous result."""
    with page.expect_response(lambda r: r.request.method == "POST" and r.url.endswith("/api/v1" + path)) as sent:
        button.click()
    if not sent.value.ok:
        raise RuntimeError(f"Web form {path} failed, HTTP {sent.value.status}")
    return sent.value.json() if sent.value.body() else None


def open_panel(page, title):
    page.get_by_role("menuitem", name=title, exact=True).and_(page.locator(":not(.is-disabled)")).click()
    page.get_by_role("heading", name=title, exact=True).first.wait_for()


# Category, title, standfirst, original notes, desired editorial state.
ARTICLES = [
    ("饲养管理", "交班簿里最容易漏掉的三件事",
     "把未办完的事交给下一班时，写清最后一次核对、剩下的工作和接手人。",
     "晚班看到“一舍已查”，还是不知道该去哪个栏。把记录写成“16 时 40 分，一舍第二栏，交接单上六枚耳标，现场牌卡只找到五枚，尚差一枚”。\n\n"
     "接班人先读原单，再写自己的核查时间。若下一班在夹页找到第六张牌卡，就在原单补上位置、核对结果和交接双方，不必新开一条同名记录。",
     "PUBLISHED"),
    ("生物安全", "访客登记和工具借用怎样对上同一趟来访",
     "访客签退后工具仍挂在借用表上，值班人员可以从来访单号查起。",
     "维修人员同一天可能往返两次。早班来访单登记到场时段、事由、陪同岗位和借用物品编号，下午再次来访另记一单。工具借用表引用相应的来访单号。\n\n"
     "离场时逐件勾销已归还物品。若照明灯转交给晚班，交接簿要写明接收岗位和约定归还时间，不能把访客签退时间当成工具归还时间。",
     "PUBLISHED"),
    ("营养健康", "两批饲料同日交接，余量怎么记",
     "同一车送到的货也可能分属两个批号，先按包装标识分开记账。",
     "库房当班收进十二袋，其中前一个批号四袋，后一个批号八袋。收货表保留两行，各自附上送货单的行号。领出三袋时，先抄下实物上的批号再核减。\n\n"
     "若两张表都写着“余九袋”，也要核对每个批号的余量。已开袋的货物单列实际称量值和单位，交班时不要把它四舍五入成整袋。",
     "PUBLISHED"),
    ("兽医科普", "同一头猪被两班记下，复核时怎样辨别",
     "用耳标、时间和当时所在栏位核对前后记录，保留两次观察的区别。",
     "早班记在一栏，晚班记在二栏，耳标末三位却相同。先回到两份原单，核对完整耳标和观察时刻，再查看两次观察之间的转栏交接。\n\n"
     "确定为同一个体后，在后一次记录注明前单编号以及本次新看到的情况。耳标模糊时保留“待核”，把两份记录交给负责复核的人，不凭末三位合并。",
     "PUBLISHED"),
    ("其他", "风机报修后，如何确认修的是哪一台",
     "设备换过位置，旧编号仍可能出现在维修单里。用固定资产号把前后两张单连起来。",
     "一舍东侧有两台同型号风机。报修单写清资产号、安装位置、发现时间和面板显示，并标明谁在现场见到。只有转述时，注明转述来源。\n\n"
     "维修回单到达后，先查资产号。若位置和原单不同，补充移位记录，再由接班人注明回单号及验收状态。现场还没有复核时，保留“待验收”。",
     "PUBLISHED"),
    ("疾病防控", "防疫档案里，计划数和完成数为什么会不同",
     "按目标栏核对本次新增和历次累计，避免把未核实的头数填成已完成。",
     "一份档案核验单列了十七头，第一轮找到十五份签收记录。先登记十五份，另两份注明缺少哪一页、交由谁继续查找。\n\n"
     "下一班补齐两份时，只在新一轮反馈里登记两份。复查人应当能沿着原计划看到两次反馈合计十七份，并能找到缺页补齐的说明。档案齐全只表示资料核对结束。",
     "PUBLISHED"),
    ("饲养管理", "转栏后，两边的栏牌要分别核对",
     "原栏少了六头，接收栏多了六头，还要确认两边写的是同一批次。",
     "分群交接时，在同一张交接单上分别写下原栏转出前后的头数和接收栏转入前后的头数。两栏都保留批次号、现场复点人和时间。\n\n"
     "接收栏原来已有另一批猪时，按批次分行记录。若栏牌只写了总数，先查交接单和批次分布，再把待复点的差额交给当班负责人。",
     "PUBLISHED"),
    ("其他", "盘点遇到多记的出库单，先找最后一笔流水",
     "通过原单号区分重复出库、实物退回与盘点差异。",
     "一张领用单对应两笔相同数量的出库时，先核对原单号、批号和实际领走的包装数。若最后一笔确为重复登记，冲销时注明重复的单号，留下可回查的两条流水。\n\n"
     "如果领用人后来把物品送回，保留原出库记录，另记返还凭据。盘点表则填写现场实际数，备注差异来源，交接人可以按流水逐笔复算。",
     "PUBLISHED"),
    ("兽医科普", "手机补录观察，如何区分拍摄时间和提交时间",
     "现场记录因网络中断迟交时，保留原始时间线，方便后续复核。",
     "早班在七点十五分做了记录，回到办公室八点十分才恢复网络。先查系统中是否已有这次提交的回执，再核对草稿里的栏号、耳标和现场时刻。\n\n"
     "补录时说明延迟的原因。若附件由同事转交，询问原记录人拍摄时刻；时间仍无法确认，就在说明里标记未知。系统显示的上传时间不能代替现场时间。",
     "PUBLISHED"),
    ("生物安全", "交接柜钥匙换班时，哪些借还记录需要留到次日",
     "为跨班借用保留一个未结条目，下一班只需补上归还结果。",
     "钥匙柜里的备用钥匙被夜班领走后，在借用表写下柜号、钥匙编号、领取岗位和用途。交班时对照实物逐个查验，仍在外借的列入未结清单。\n\n"
     "次日归还时，请接收人在原单登记时间和编号。如果只是从一个岗位转交另一个岗位，应保留转交双方和时间，避免在柜内实物仍缺失时提前结单。",
     "PUBLISHED"),
    ("其他", "资料柜改号后，旧交接单该放在哪里",
     "用一份柜号对照表，帮助查找改号前的纸质记录。",
     "将旧柜号、现柜号、档案起止日期和交接人记在同一行。纸质单据上的原编号保持原样。\n\n"
     "检查时分别抽取改号前后的一张单据，从索引回查到实际柜位，记录哪一段日期还缺少接收签字。",
     "DRAFT"),
    ("饲养管理", "临时交班点的纸质单据交接办法",
     "栏舍值班室临时调整期间，纸质单据统一从临时交班点签收。",
     "交班前按当日班次整理纸质单据，记录每一叠的首尾单号和页数。临时交班点接收人当面核对并签字。\n\n"
     "值班室恢复使用后，由当班负责人将临时存放的单据移回原柜，并在清单上补记移交时间。",
     "WITHDRAWN"),
]


def article_forms(page, article):
    page.get_by_role("button", name="新建文章", exact=True).first.click()
    page.get_by_placeholder("请输入文章标题").fill(article["title"])
    page.locator(".el-drawer:visible .el-select__wrapper").click()
    page.get_by_role("option", name=article["category"], exact=True).click()
    page.get_by_placeholder("概括文章内容").fill(article["summary"])
    page.get_by_role("textbox", name="文章正文", exact=True).fill(article["body"])
    page.get_by_placeholder("资料名称、作者或出处").fill(article["source"])
    ident = submit(page, page.get_by_role("button", name="保存文章"), "/platform/articles")
    page.get_by_role("button", name="发布", exact=True).click()
    prompt = page.locator(".el-dialog:visible")
    prompt.locator("textarea").fill(f"班组阅读材料已核对，归入{article['category']}。")
    submit(page, prompt.get_by_role("button", name="确认发布"), f"/platform/articles/{ident}/publish")
    page.get_by_role("button", name="撤回", exact=True).wait_for()
    page.keyboard.press("Escape")
    page.locator(".article-reading").wait_for(state="hidden")


def articles(d):
    page = d.page("admin")
    open_panel(page, "文章管理")
    base = "/platform/articles"
    existing = {a["title"]: a for a in d.get("admin", base + "?size=50")["items"]}
    for i, (category, title, summary, body, state) in enumerate(ARTICLES):
        article = dict(category=category, title=title, summary=summary, body=body,
                       source="牧知原创 · 青禾演示场班组记录手册（虚构示例）")
        old = existing.get(title)
        if old and old["status"] == state:
            continue
        if i < 3 and not old:
            article_forms(page, article)
            continue
        ident = old["id"] if old else d.post("admin", base, article)
        if state != "DRAFT" and (not old or old["status"] == "DRAFT"):
            d.post("admin", f"{base}/{ident}/publish", dict(reason=f"班组阅读材料已核对，归入{category}。"))
        if state == "WITHDRAWN":
            d.post("admin", f"{base}/{ident}/withdraw", dict(reason="值班室已恢复使用，临时交班措施到期。"), 2)
    farm_path = f"/farms/{d.farm}/articles"
    visible = d.get("worker", farm_path + "?size=50")["items"]
    titles = {a["title"] for a in visible}
    editorial = {a["title"]: a for a in d.get("admin", base + "?size=50")["items"]}
    for _, title, _, body, state in ARTICLES:
        article = editorial[title]
        if article["status"] != state or (title in titles) != (state == "PUBLISHED"):
            raise RuntimeError("Farm article visibility does not match the publication decisions")
        detail = farm_path + "/" + article["id"]
        if state != "PUBLISHED":
            denied(d, "worker", detail, 404)
        elif "".join(d.get("worker", detail)["body"].split()) != "".join(body.split()):
            raise RuntimeError(f"Article text missing for {title}")


CATALOG = [
    ("QYRECOUNT", "分群后复点差异（模拟）", "分群交接", "原栏与接收栏复点不符",
     "用来标记分群后原栏和接收栏复点记录无法对应的情况。分别保留两边的复点结果。",
     "PUBLISHED", "手册要求同时保留原栏与接收栏记录，差额原因仍须另行核对。"),
    ("QYTAG", "观察记录耳标待核（模拟）", "记录复查", "耳标与栏位待核",
     "已有观察记录，但耳标与当时所在栏位尚未核对，复查时应能查回同一时刻的记录。",
     "PUBLISHED", "关联的是观察记录中的耳标与栏位，未将身份差异解释为疾病。"),
    ("QYTIME", "观察时间缺项（模拟）", "记录复查", "现场时间待补",
     "复查到槽差异时，登记表仅有转录时间，原观察时刻待核实。",
     "APPROVED", "原手册明确要求复查观察时间，此分类可供补齐记录使用。"),
    ("QYTOTAL", "同批到槽数量待核（模拟）", "到槽观察", "到槽数待复点",
     "同一批次的两份观察表对到槽数量记录不同，需对照观察时刻和栏位。",
     "IN_REVIEW", ""),
]


def catalog(d):
    evidence = d.get("admin", "/platform/catalog-evidence?query=" + quote("分群后"))
    source = next(x for x in evidence if "青禾演示场" in x["body"] and "到槽数量" in x["body"])
    reviewer = next(x["id"] for x in d.get("admin", "/platform/catalog-reviewers") if x["login"] == "demo_vet")
    path = "/platform/catalog-entries"
    existing = {x["code"]: x for x in d.get("admin", path)}
    for code, title, category, aliases, summary, state, reason in CATALOG:
        item = existing.get(code)
        if item is None:
            ident = d.post("admin", path, dict(
                kind="DISEASE", code=code, title=title, category=category, aliases=aliases, summary=summary,
                cautions="仅用于青禾演示场的观察记录分类，不代表疾病诊断或处置建议。",
                reviewerId=reviewer, expiresAt=stamp(96),
                evidence=[dict(buildId=source["buildId"], chunkId=source["chunkId"])]))
            item = dict(id=ident, status="IN_REVIEW")
        if state != "IN_REVIEW" and item["status"] == "IN_REVIEW":
            d.post("vet", f"/catalog-reviews/{item['id']}/decisions", dict(decision="APPROVE", reason=reason))
        if state == "PUBLISHED" and item["status"] != state:
            d.post("admin", f"/platform/catalog-revisions/{item['id']}/publish",
                   dict(reason=f"{category}核对条目通过复核，发布供演练使用。"), 2)
    actual = {x["code"]: x for x in d.get("admin", path)}
    visible = {x["code"] for x in d.get("worker", f"/farms/{d.farm}/diseases")}
    for code, _, _, _, _, state, _ in CATALOG:
        if actual[code]["status"] != state or (code in visible) != (state == "PUBLISHED"):
            raise RuntimeError(f"Unexpected catalog distribution for {code}")
        if state != "PUBLISHED":
            denied(d, "worker", f"/farms/{d.farm}/diseases/{actual[code]['id']}", 404)


# Only the existing fictional product. Quantities count sealed packages, never doses.
# Lot number, opening quantity, days until expiry, receipt description, expected balance, movements.
STOCK = [
    ("QY-J01", 12, None, "交班柜签收一箱，外箱效期字样模糊，待核原单", 12, []),
    ("QY-J02", 16, 5, "退供区清点旧包装，临期明细已交库管核对", 4, [
        ("RETURN", 12, "按原收货单退回十二瓶，余四瓶另待接收签字")]),
    ("QY-J03", 24, 150, "西库一号架补货，两箱按瓶交接", 21, [
        ("ISSUE", 3, "领用单 LX-031，班组台账演练取走三瓶"),
        ("ISSUE", 3, "交接簿转录 LX-031，暂记三瓶"),
        ("REVERSAL", None, "复核 LX-031，第二笔为同单重复录入，保留首笔"),
        ("COUNT", 21, "西库一号架复盘，账实一致")]),
    ("QY-J04", 8, 42, "培训物料单 PX-04 分两车到库，第一车签收", 15, [
        ("RECEIPT", 8, "PX-04 第二车签收，与首批同批号"),
        ("COUNT", 15, "拆包复点少一瓶，差额单 PD-04 交接收岗核对")]),
    ("QY-J05", 6, 22, "展示柜退库，清点可退供包装", 0, [
        ("RETURN", 6, "展示结束，整批按原收货单退供")]),
    ("QY-J06", 20, 90, "南库复核签收单，登记二十瓶", 5, [
        ("RECALL", None, "供方通知外包装编号重印，演练批次暂停普通收发"),
        ("RETURN", 15, "按召回交接单退供十五瓶，其余五瓶待下一趟交接")]),
    ("QY-J07", 10, 2, "近效期专区交接，十瓶等待核单", 10, [
        ("COUNT", 10, "交班双方复点十瓶，已列入临期核对清单")]),
    ("QY-J08", 36, 210, "东架三箱演练物资到库，核对包装签收", 27, [
        ("ISSUE", 6, "领用单 LX-081，交给一舍作台账演练"),
        ("ISSUE", 3, "领用单 LX-082，现场展示台领出三瓶"),
        ("COUNT", 27, "东架两整箱及三瓶散装，与领用存根相符")]),
]


def stock_form(page, base, number, amount, reason):
    open_panel(page, "药品库存")
    page.get_by_role("button", name="新批号入库", exact=True).click()
    dialog = page.locator(".el-dialog:visible")
    dialog.locator(".el-select__wrapper").click()
    page.get_by_role("option", name=re.compile("青禾模拟口服液")).click()
    dialog.locator(".el-form-item").filter(has_text="实际包装批号").locator("input").fill(number)
    dialog.locator(".el-form-item").filter(has_text="库存计量单位").locator("input").fill("瓶")
    dialog.get_by_placeholder("最多三位小数").fill(str(amount))
    dialog.locator("textarea").fill(reason)
    ident = submit(page, dialog.get_by_role("button", name="确认登记"), base + "/lots")
    dialog.wait_for(state="hidden")
    return ident


def inventory(d):
    base = f"/farms/{d.farm}/medicine-stock"
    for role in ("worker", "vet"):
        denied(d, role, base + "/lots", 403)
    medicine = next(x for x in d.get("manager", base + "/medicines") if x["title"] == "青禾模拟口服液")
    today = datetime.now(timezone(timedelta(hours=8))).date()
    existing = {x["lotNo"]: x for x in d.get("manager", base + "/lots")}
    for index, (number, amount, days, reason, balance, operations) in enumerate(STOCK):
        if number in existing:
            ident = existing[number]["id"]
        elif index == 0:
            ident = stock_form(d.page("manager"), base, number, amount, reason)
        else:
            ident = d.post("manager", base + "/lots", dict(
                medicineRevisionId=medicine["id"], lotNo=number, unit="瓶",
                expiresOn=(today + timedelta(days=days)).isoformat(), quantity=str(amount), reason=reason))
        path = f"{base}/lots/{ident}"
        receipt = min(d.get("manager", path + "/supply"), key=lambda x: x["version"])
        if not receipt.get("reference"):
            d.post("manager", path + "/supply", dict(
                action="PURCHASE", receiptId=receipt["receiptId"], supplier="青禾教学物资站（虚构）",
                reference="SH-" + number, reason="按签收存根补齐供方和收货单编号"))
        for kind, quantity, note in operations:
            lot = next(x for x in d.get("manager", base + "/lots") if x["id"] == ident)
            events = d.get("manager", path + "/events")
            if kind == "RETURN" and Decimal(str(receipt["returned"])) == quantity:
                continue
            if any(item["reason"] == note for item in events) or (kind == "RECALL" and lot.get("recallReason")):
                continue
            args = dict(reason=note)
            if quantity is not None:
                args["quantity"] = str(quantity)
            if kind in ("RECALL", "RETURN"):
                if kind == "RETURN":
                    args["receiptId"] = receipt["receiptId"]
                d.post("manager", path + "/supply", dict(action=kind, **args), lot["rowVersion"])
            else:
                if kind == "REVERSAL":
                    args["reversedEventId"] = events[0]["id"]
                d.post("manager", path + "/events", dict(kind=kind, **args), lot["rowVersion"])
        row = next(x for x in d.get("manager", base + "/lots") if x["id"] == ident)
        ledger = d.get("manager", path + "/events")
        if Decimal(str(row["balance"])) != balance or sum(Decimal(str(e["delta"])) for e in ledger) != balance:
            raise RuntimeError(f"Unbalanced stock for {number}")
        if bool(row.get("recallReason")) != any(kind == "RECALL" for kind, *_ in operations):
            raise RuntimeError(f"Unexpected recall state for {number}")
    overview = d.get("manager", base + "/overview?days=7")
    group = next(g for g in overview["groups"] if g["title"] == medicine["title"] and g["unit"] == "瓶")
    if float(group["minimumBalance"] or 0) != 36:
        d.api("manager", "PUT", base + "/thresholds", dict(
            medicineEntryId=group["medicineEntryId"], unit="瓶", minimumBalance="36"), group["thresholdVersion"])


# Archive checks only. A1 and A2 are the two real positions of the same batch in the fixture.
# Code, title, review criteria, offset in hours, target rows (position, head count, final state,
# first feedback count, field note, review/cancellation note).
PLANS = [
    ("QY-A-REG", "一栏防疫档案签收页抽核", "抽取十二份登记表，逐头对照签收日期与班次。", 0, [
        ("A1", 12, "CLOSED", 12, "十二份签收页均已核实，交班簿行号连续。",
         "抽查清单和原页相符，十二份签收日期均在档案封面所列班次内。")]),
    ("QY-A-MOVE", "分群后两栏档案归属复点", "对照分群交接单，原栏和接收栏分别反馈。", 0, [
        ("A1", 42, "REVIEW", 42, "原栏四十二份档案逐一对码，另六份移交记录已标注。", ""),
        ("A2", 6, "ASSIGNED", 0, "", "")]),
    ("QY-B-INDEX", "二栏清册页码补录复核", "按十七头最新清册核对归档页码，缺页单列。", 0, [
        ("B2", 17, "CLOSED", 15, "十五份页码已匹配，末两份附页待档案室确认。",
         "首轮十五份与补录两份合计十七份，附页已归回二栏档案夹。")]),
    ("QY-A-TAG", "转入组六头耳标索引比对", "仅核对转入组的封面耳标和交接索引，标记模糊项。", 0, [
        ("A2", 6, "HOLD", 5, "五份完整匹配，最后一张索引尾号模糊，等待复核原件。", "")]),
    ("QY-B-DUP", "二栏签收存根重复抽查", "比对签收存根，防止与页码补录环节重复安排。", 0, [
        ("B2", 4, "CANCELLED", 0, "", "这四份存根已随页码补录清单完成核对，取消重复抽查。")]),
    ("QY-A-SHIFT", "晚班交接时间回查", "对照记录时间和接收时间，跨班补录须保留原单号。", 0, [
        ("A1", 10, "ASSIGNED", 0, "", "")]),
    ("QY-B-SIGN", "次日早班档案交接签名抽查", "按交接顺序抽取八份，分别核对移交与接收岗位。", 12, [
        ("B2", 8, "READY", 0, "", "")]),
    ("QY-A-CAB", "两栏资料柜换签前的卷宗清点", "按归档柜号复查两栏卷宗，保留旧柜号索引。", 36, [
        ("A1", 42, "DRAFT", 0, "", ""),
        ("A2", 6, "DRAFT", 0, "", "")]),
]


def target_form(page, title, path, action, note=""):
    open_panel(page, "防疫计划")
    page.get_by_role("button", name=title, exact=True).click()
    drawer = page.locator(".el-drawer:visible")
    if action == "assign":
        drawer.locator(".el-select__wrapper").click()
        page.get_by_role("option", name="demo_worker", exact=True).click()
        button = "派发任务"
    else:
        drawer.locator("textarea").fill(note)
        button = "复查完成"
    drawer.get_by_role("button", name=button, exact=True).click()
    prompt = page.locator(".el-dialog:visible")
    submit(page, prompt.get_by_role("button", name=button, exact=True), path + "/" + action)
    page.keyboard.press("Escape")
    drawer.wait_for(state="hidden")


def progress_target(d, title, path, spec, worker, location_version, through_form):
    _, count, goal, first, note, review = spec
    for _ in range(8):
        current = d.get("vet", path)
        status, version = current["status"], current["rowVersion"]
        if status == goal:
            if current["completed"] != (count if goal == "CLOSED" else first):
                raise RuntimeError(f"Wrong cumulative count for {title}")
            return
        if goal == "CANCELLED" and status == "READY":
            d.post("vet", path + "/cancel", dict(reason=review), version)
        elif status == "READY":
            if through_form:
                target_form(d.page("manager"), title, path, "assign")
            else:
                d.post("manager", path + "/assign", dict(memberId=worker), version)
        elif status == "ASSIGNED":
            completed = current["completed"]
            d.post("worker", path + "/feedback", dict(
                completed=count-completed if completed else first,
                reason="补回两份附页，索引号与原清册一致。" if completed else note,
                occurredAt=stamp()), version)
        elif status == "HOLD" and goal == "CLOSED":
            d.post("vet", path + "/reschedule", dict(
                penId=current["penId"], locationVersion=location_version,
                windowStart=stamp(-1), windowEnd=stamp(36),
                reason="档案室已找到两份附页，延长核对窗口，仅补验剩余两份。"), version)
        elif status == "REVIEW" and goal == "CLOSED":
            if through_form:
                target_form(d.page("vet"), title, path, "review", review)
            else:
                d.post("vet", path + "/review", dict(reason=review), version)
        else:
            raise RuntimeError(f"Unexpected target state {status} for {title}")
    raise RuntimeError(f"Could not finish {title}")


def prevention(d):
    worker, = d.rows("""select m.id::text from membership m join account a on a.id=m.account_id
        where m.farm_id=%s and m.status='ACTIVE' and a.login_norm='demo_worker'""", (d.farm,))
    sql = """select b.code,b.id::text,l.pen_id::text,l.head_count,l.location_version
        from herd_batch b join batch_balance l on l.batch_id=b.id and l.farm_id=b.farm_id
        where b.farm_id=%s and b.code in ('QY-2612-A','QY-2612-B') and l.head_count>0 order by 1,3"""
    snapshot = d.rows(sql, (d.farm,))
    positions = {code[-1] + ("1" if pen == d.pen else "2"): (batch, pen, head, version)
                 for code, batch, pen, head, version in snapshot}
    if set(positions) != {"A1", "A2", "B2"} or len(snapshot) != 3:
        raise RuntimeError("Expected both original batch locations")
    base = f"/farms/{d.farm}"
    for code, title, criteria, hours, specs in PLANS:
        plans = d.rows("select id::text,status from prevention_plan where farm_id=%s and code=%s", (d.farm, code))
        if plans:
            (plan, status), = plans
        else:
            targets = []
            for key, count, *_ in specs:
                batch, pen, head, version = positions[key]
                if count > head:
                    raise RuntimeError(f"Insufficient stock for {title}")
                targets.append(dict(penId=pen, locationVersion=version, count=count))
            plan = d.post("vet", base + "/prevention-plans", dict(
                title=title, code=code, batchId=batch, medicated=False, reviewRequired=criteria,
                windowStart=stamp(hours or -1), windowEnd=stamp(hours+24), targets=targets))
            status = "DRAFT"
        if specs[0][2] == "DRAFT":
            if status != "DRAFT":
                raise RuntimeError("Expected a private draft")
            continue
        if status == "DRAFT":
            d.post("vet", f"{base}/prevention-plans/{plan}/confirm", {})
        ids = dict(d.rows("select pen_id::text,id::text from prevention_target where plan_id=%s", (plan,)))
        for spec in specs:
            ident = ids[positions[spec[0]][1]]
            progress_target(d, title, f"{base}/prevention-targets/{ident}", spec, worker[0],
                            positions[spec[0]][3], code == "QY-A-REG")
    if d.rows(sql, (d.farm,)) != snapshot:
        raise RuntimeError("Batch location, balance or version changed during prevention record checks")
