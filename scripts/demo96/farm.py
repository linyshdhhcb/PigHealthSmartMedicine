"""青禾主场的分栏和交接记录。仅由 run.py 校验过的隔离演示环境调用。"""
from datetime import datetime, timedelta, timezone
from decimal import Decimal


# Existing house DEMO-H1 remains in the original worker and vet's scope.
HOUSES = {"N": "保育二舍", "G": "生长北舍", "F": "育肥三舍", "R": "后备母猪舍"}
PENS = {
    "P03": "青禾育成三栏", "P04": "青禾育成四栏", "P05": "一舍分群栏",
    "N01": "保育东一栏", "N02": "保育东二栏", "N03": "保育西一栏", "N04": "保育西二栏",
    "G01": "生长北一栏", "G02": "生长北二栏", "G03": "生长北三栏", "G04": "生长北四栏",
    "F01": "育肥南一栏", "F02": "育肥南二栏", "F03": "育肥待运栏", "F04": "育肥周转栏",
    "R01": "后备选留一栏", "R02": "后备选留二栏", "R03": "后备测定栏", "R04": "后备复选栏",
}
# 批号、首入栏位、入栏数量、距离本次盘点的天数、现场交接记录、抽称单（kg）。
COHORTS = (
    ("Y31", "P03", 31, 8, "一舍三栏接收保育转群，先点耳号牌再点未挂标头数，交接单育成 31。", (32.4, 30.8, 27.9)),
    ("Y32", "P04", 27, 0, "育成 32 车次卸完，四栏前后两组分别清点 13、14 头。", (33.7, 31.5, 32.8)),
    ("N21", "N01", 38, 9, "断奶一组从东通道进栏，原窝分组卡随栏移交。", (9.7, 10.2, 8.4)),
    ("N22", "N02", 36, 6, "东二栏接收第二组，转群票两联一致，料槽卡已换。", (8.6, 9.3, 9.1)),
    ("N23", "N03", 34, 3, "西侧第一排清点入栏，过道回头的两头由接班员复点。", (7.9, 8.2, 7.6)),
    ("G41", "G01", 28, 16, "北舍第一车分两趟清点，16 头和 12 头，入栏单已签收。", (47.6, 45.9, 50.3)),
    ("G42", "G02", 25, 14, "生长二组按原群入北二栏，电子秤清单随车移交。", (46.2, 46.8, 49.9)),
    ("G43", "G03", 29, 11, "北三栏按装车联登记，接收班留存两张过磅小票。", (43.7, 41.8, 42.3)),
    ("F61", "F01", 26, 26, "南线首车按栏卡入舍，进栏前检查隔栏插销。", (115.8, 112.5, 118.3)),
    ("F62", "F02", 24, 22, "南二栏接收第二车，跟车和舍内两人核对完毕。", (108.6, 106.2, 110.7)),
    ("F63", "F03", 18, 4, "交售批次进入待运栏，磅单与装车清册放在值班室。", (120.1, 117.9, 121.6)),
    ("R11", "R01", 14, 20, "后备一组按选留卡入栏，记录三个抽称耳号。", (91.4, 93.5, 95.3)),
    ("R12", "R02", 12, 17, "后备二组与上批分开接收，选留编号单独装订。", (87.5, 88.6, 84.8)),
    ("R13", "R03", 10, 10, "后备测定组按原耳号进入测定栏，确认栏卡与登记表一致。", (81.5, 80.3, 82.2)),
)


def batch(code):
    return "QY-" + {"Y": "YC", "N": "BY", "G": "SZ", "F": "YF", "R": "HB"}[code[0]] + "-" + code[1:]


def button(scope, label):
    return scope.get_by_role("button", name=label, exact=True)


def enter(page, menu):
    tab = page.get_by_role("menuitem", name=menu, exact=True)
    tab.and_(page.locator(".work-tab:not(.is-disabled)")).click()
    tab.and_(page.locator("[aria-current=page]")).wait_for()


def select(page, field, label):
    field.click()
    page.get_by_role("option", name=label, exact=True).click()


def submit(page, path, action):
    with page.expect_response(lambda r: r.request.method == "POST" and r.url.endswith("/api/v1" + path)) as saved:
        action.click()
    if not saved.value.ok:
        raise RuntimeError(f"提交 {path} 失败，HTTP {saved.value.status}")
    return saved.value.json()


def create_site(page, root, kind, action, code, name=None, house=None):
    button(page, action).click()
    form = page.get_by_role("dialog", name=action, exact=True)
    form.get_by_label("编码", exact=True).fill(code)
    if name:
        form.get_by_label("名称", exact=True).fill(name)
    if house:
        select(page, form.locator(".el-select"), house)
    submit(page, root + "/" + kind, button(form, "确认"))
    form.wait_for(state="hidden")


def correct(d, root, kind, target, value, reason):
    path = f"{root}/corrections/{kind}/{target}"
    record = d.get("manager", path)
    if record["currentValue"] != value:
        d.post("manager", path, dict(replacement=value, reason=reason), record["rowVersion"])
        record = d.get("manager", path)
    if record["currentValue"] != value or not record["history"]:
        raise RuntimeError("更正记录未回读成功 " + kind)


def sites(d, page, root):
    def directory(kind):
        return {r["code"]: r for r in d.get("manager", root + "/directory")[kind]}

    enter(page, "场舍")
    houses = directory("houses")
    if houses["DEMO-H1"]["id"] != d.house:
        raise RuntimeError("演示一舍不匹配")
    for group, name in HOUSES.items():
        code = "QY-H" + group
        if code not in houses:
            create_site(page, root, "houses", "新建场舍", code, "生长舍" if group == "G" else name)
    houses = directory("houses")
    correct(d, root, "HOUSE", houses["QY-HG"]["id"], HOUSES["G"], "门牌复核，补全北区方位，便于交班时区分。")
    houses = directory("houses")
    enter(page, "栏位")
    pens = directory("pens")
    for key, name in PENS.items():
        code = "QY-" + key
        house = houses["DEMO-H1" if key[0] == "P" else "QY-H" + key[0]]
        if code not in pens:
            create_site(page, root, "pens", "新建栏位", code, "后备二栏" if key == "R02" else name,
                        house["code"] + " · " + house["name"])
        elif pens[code]["houseId"] != house["id"]:
            raise RuntimeError("同码栏位所属舍不匹配 " + code)
    correct(d, root, "PEN", directory("pens")["QY-R02"]["id"], PENS["R02"], "按选留登记表补全栏名，避免与测定栏混淆。")
    enter(page, "猪群批次")
    batches = directory("batches")
    for code, *_ in COHORTS:
        if batch(code) not in batches:
            create_site(page, root, "batches", "新建批次", batch(code))


def position(directory, cohort, key):
    batch_id = next(r["id"] for r in directory["batches"] if r["code"] == batch(cohort))
    pen_id = next(r["id"] for r in directory["pens"] if r["code"] == "QY-" + key)
    version = next((r["version"] for r in directory["balances"]
                    if r["batchId"] == batch_id and r["penId"] == pen_id), 0)
    return dict(batchId=batch_id, penId=pen_id, version=version)


def intake(d, page, root):
    path = root + "/stock-events"
    existing = {e["reason"]: e["id"] for e in d.get("manager", path)}
    directory = d.get("manager", root + "/directory")
    events = {}
    for cohort, key, count, days, reason, _ in COHORTS:
        if reason in existing:
            events[cohort] = existing[reason]
            continue
        target = position(directory, cohort, key)
        if target["version"] != 0:
            raise RuntimeError("入栏前已有存栏记录 " + cohort)
        if days:
            # 业务接口支持补录现场时间。记账和审计仍保留真实提交时间。
            when = datetime.now(timezone(timedelta(hours=8))) - timedelta(days=days)
            when = when.replace(hour=8 + days % 8, minute=days % 6 * 10, second=0, microsecond=0)
            events[cohort] = d.post("manager", path, dict(target=target, count=count, reason=reason,
                                                         occurredAt=when.isoformat()))
        else:
            enter(page, "存栏流水")
            button(page, "存栏变动").click()
            form = page.get_by_role("dialog", name="存栏变动", exact=True)
            select(page, form.locator(".el-select").filter(has=page.get_by_label("批次", exact=True)), batch(cohort))
            select(page, form.locator(".el-select").filter(has=page.get_by_label("栏位", exact=True)), PENS[key] + " · QY-" + key)
            form.get_by_role("spinbutton").fill(str(count))
            form.locator("textarea").fill(reason)
            events[cohort] = submit(page, path, button(form, "确认"))
            form.wait_for(state="hidden")
    for cohort, count, reason in (
        ("N23", 33, "复点发现一头回到队尾重复通过点数线，交接双方对照视频确认实际为 33 头。"),
        ("G43", 30, "北三栏装车联漏写尾车一头，两张小票合计 30 头，与现场复点一致。"),
    ):
        if reason not in existing:
            d.post("manager", f"{path}/{events[cohort]}/corrections", dict(count=count, reason=reason))
    return events


def sample(page, path, cohort, tag, kg):
    button(page, "登记耳标").click()
    drawer = page.locator(".el-drawer:visible")
    drawer.get_by_placeholder("填写耳标编号").fill(tag)
    drawer.locator(".el-select").click()
    page.get_by_role("option").filter(has_text=" · " + batch(cohort) + " · ").click()
    animal = submit(page, path, button(drawer, "确认登记"))
    drawer.get_by_label("当前实测体重").fill(str(kg))
    with page.expect_response(lambda r: r.request.method == "GET" and r.url.endswith(path + "/" + animal)):
        submit(page, path + "/" + animal + "/weights", button(drawer, "登记本次体重"))
    drawer.locator(".el-drawer__close-btn").click()
    drawer.wait_for(state="hidden")
    return animal


def animals(d, page, root):
    path = root + "/animals"
    directory = d.get("manager", root + "/directory")
    existing = {r["earTag"]: r["id"] for r in d.get("manager", path)}
    enter(page, "个体档案")
    ids = {}
    for cohort, key, _, _, _, weights in COHORTS:
        loc = position(directory, cohort, key)
        for i, kg in enumerate(weights, 1):
            tag = f"QY-{cohort}-{i:02d}"
            initial = "QY-R12-30" if (cohort, i) == ("R12", 3) else tag
            animal = existing.get(tag) or existing.get(initial)
            if not animal:
                # 每一批先从页面登记首头、称重，余下两张抽称单沿用该管理者的会话提交。
                if i == 1:
                    animal = sample(page, path, cohort, initial, kg)
                else:
                    animal = d.post("manager", path, dict(earTag=initial, batchId=loc["batchId"],
                                    penId=loc["penId"], locationVersion=loc["version"]))
            ids[cohort, i] = animal
            detail = d.get("manager", path + "/" + animal)
            if not detail["weights"]:
                d.post("manager", f"{path}/{animal}/weights", dict(assignmentId=detail["assignmentId"], kg=kg),
                       detail["rowVersion"])
    correct(d, root, "TAG", ids["R12", 3], "QY-R12-03", "扫描选留卡与左耳复核，尾号为 03，手写清单误抄成 30。")
    weight = d.get("manager", path + "/" + ids["G42", 2])["weights"][0]
    correct(d, root, "WEIGHT", weight["id"], "48.600", "重读北二栏电子秤留存单，原值 48.6 千克，手输时两位数字顺序颠倒。")
    return ids


def move(d, root, ids):
    path = root + "/stock-events"
    existing = {e["reason"] for e in d.get("manager", path)}
    directory = d.get("manager", root + "/directory")

    def record(cohort, pen, count, tags, reason, target=None, category=None):
        nonlocal directory
        if reason in existing:
            return
        body = dict(source=position(directory, cohort, pen), count=count, reason=reason,
                    animalIds=[ids[cohort, i] for i in tags])
        if target:
            body["target"] = position(directory, *target)
        if category:
            body["exitCategory"] = category
        d.post("manager", path, body)
        directory = d.get("manager", root + "/directory")

    record("Y31", "P03", 8, [3], "育成三栏按体型分出小组，八头转到同舍分群栏，耳号 03 随行。", ("Y31", "P05"))
    record("N21", "N01", 10, [3], "保育一组分群，东一栏十头移至西二栏，沿用原批号。", ("N21", "N04"))
    record("G41", "G01", 7, [3], "北一栏抽出较重的七头，转北四栏建同批分组。", ("G41", "G04"))
    record("G42", "G02", 6, [2, 3], "二组抽称单核对后，六头并入北四栏较重组，保留原耳标。", ("G41", "G04"))
    record("R11", "R01", 4, [2, 3], "首轮选留的四头转复选栏，后备一组档案继续随行。", ("R11", "R04"))
    record("F61", "F01", 9, [1, 3], "南一栏按交售清册装第一车，清点九头，留栏十七头。", category="SALE")
    record("F63", "F03", 18, [1, 2, 3], "待运栏整批交售，十八头出门复磅结束，销栏卡已交回。", category="SALE")
    record("F62", "F02", 1, [], "南二栏死亡登记一头，未挂个体标，已核对交班记录和处置回执。", category="DEATH")
    record("R12", "R02", 2, [3], "后备复选未留用两头，按淘汰清单出栏，含复核过的 03 号。", category="CULL")
    record("R13", "R03", 3, [1], "测定组三头调出至合作场，凭场间交接联登记，未计入销售。", category="OTHER")
    archived = next(b for b in directory["batches"] if b["code"] == batch("F63"))
    if not archived["archived"]:
        d.post("manager", f"{root}/batches/{archived['id']}/archive",
               dict(reason="待运批次整批交付，复核账面与现场均为零，交售清单已装订。"), archived["rowVersion"])
    spare = next(p for p in directory["pens"] if p["code"] == "QY-F04")
    if spare["enabled"]:
        d.post("manager", f"{root}/pens/{spare['id']}/disable",
               dict(reason="空栏检修隔栏门和锁扣，验收通过后再开放。"), spare["rowVersion"])


def reviews(d, root, events):
    path = root + "/stock-reviews"
    opened = {r["eventId"]: r["id"] for r in d.get("manager", path)}
    for code, proposed, reason, decision, resolution in (
        ("N21", 37, "西二栏分群后，发现纸质底联写着 37 头，请复核保育东一栏原始接收数。", "DISMISSED",
         "两栏分别 28 和 10 头，与门岗清点一致。底联少记一头，原始 38 头保留。"),
        ("G42", 26, "北二栏并群后复核转群票，第二联有一处尾数涂改，请核实原车数量。", "VERIFIED",
         "复核交接影像与过磅联，确认北二栏原车 25 头，现存 19 头、转出 6 头，账实相符。"),
        ("F61", 25, "南一栏首车交售后，门岗底联尾数不清，请调取接收当日原件核查 25 或 26 头。", None, None),
    ):
        event = events[code]
        review = opened.get(event) or d.post("manager", f"{root}/stock-events/{event}/reviews",
                                             dict(count=proposed, reason=reason))
        if decision:
            row = next(r for r in d.get("manager", path) if r["id"] == review)
            if row["status"] == "OPEN":
                d.post("manager", f"{path}/{review}/resolve",
                       dict(status=decision, snapshot=row["snapshot"], reason=resolution), row["rowVersion"])


def verify(d, root, ids, events):
    directory = d.get("manager", root + "/directory")
    codes = {batch(code) for code, *_ in COHORTS}
    expected = {
        ("Y31", "P03"): 23, ("Y31", "P05"): 8, ("Y32", "P04"): 27,
        ("N21", "N01"): 28, ("N21", "N04"): 10, ("N22", "N02"): 36, ("N23", "N03"): 33,
        ("G41", "G01"): 21, ("G41", "G04"): 13, ("G42", "G02"): 19, ("G43", "G03"): 30,
        ("F61", "F01"): 17, ("F62", "F02"): 23,
        ("R11", "R01"): 10, ("R11", "R04"): 4, ("R12", "R02"): 10, ("R13", "R03"): 7,
    }
    balances = {(r["code"], r["pen"]): r["count"] for r in directory["balances"] if r["code"] in codes}
    if balances != {(batch(code), PENS[pen]): count for (code, pen), count in expected.items()}:
        raise RuntimeError("分栏存栏与交接数量不一致")
    if {b["code"] for b in directory["batches"] if b["code"] in codes and b["archived"]} != {batch("F63")}:
        raise RuntimeError("交售批次归档未生效")
    reviews_by_event = {r["eventId"]: r["status"] for r in d.get("manager", root + "/stock-reviews")}
    if [reviews_by_event[events[c]] for c in ("N21", "G42", "F61")] != ["DISMISSED", "VERIFIED", "OPEN"]:
        raise RuntimeError("历史更正核查状态不符")
    tags = {r["id"]: r for r in d.get("manager", root + "/animals")}
    if sum(tags[a]["status"] == "EXITED" for a in ids.values()) != 7:
        raise RuntimeError("交售、淘汰与调出的耳标数量不符")
    merged = d.get("manager", root + "/animals/" + ids["G42", 2])
    if (merged["batch"] != batch("G41") or merged["pen"] != PENS["G04"] or len(merged["history"]) != 2
            or Decimal(str(merged["weights"][0]["kg"])) != Decimal("48.6")):
        raise RuntimeError("并群后位置、历史或更正后的体重不符")
    visible = {r["id"] for r in d.get("worker", root + "/animals")}
    if visible.intersection(ids.values()) != {a for (code, i), a in ids.items() if code.startswith("Y")}:
        raise RuntimeError("养殖员可见的新增耳标超出或缺少一舍范围")
    try:
        d.get("worker", root + "/stock-reviews")
    except RuntimeError as error:
        if "403" not in str(error):
            raise
    else:
        raise RuntimeError("一舍养殖员不应访问全场历史核查")
    print(f"主场新增 {len(codes)} 批，{len(balances)} 处分栏共 {sum(balances.values())} 头，"
          f"{len(ids)} 个耳标（含已出栏 7 个），核查及养殖员权限验证通过。", flush=True)


def run(d):
    page = d.page("manager")
    root = f"/farms/{d.farm}"
    sites(d, page, root)
    events = intake(d, page, root)
    ids = animals(d, page, root)
    move(d, root, ids)
    reviews(d, root, events)
    verify(d, root, ids, events)
