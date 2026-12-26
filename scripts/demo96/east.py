"""青禾东区保育场。养殖员在此场的已有身份为管理者。"""
from farm import batch, button, create_site, enter, sample, select, submit


PENS = {
    "E-P02": ("E-H01", "一舍断奶接收栏"),
    "E-P03": ("E-H01", "一舍小群栏"),
    "E-P04": ("E-H02", "二舍东排栏"),
    "E-P05": ("E-H02", "二舍西排栏"),
    "E-P06": ("E-H03", "三舍前区栏"),
    "E-P07": ("E-H03", "三舍分群栏"),
}
GROUPS = (
    ("N81", "E-P02", 32, "一舍接收同日断奶的两组，各十六头，分组清单已交给接班员。", (8.6, 8.2, 7.7)),
    ("N82", "E-P04", 27, "二舍东排按转群票逐头复点，核对栏卡和耳号区间。", (10.5, 9.9, 10.1)),
    ("N83", "E-P05", 30, "二舍西排上午交接，两车各十五头，未与东排混栏。", (11.8, 11.3, 12.2)),
    ("N84", "E-P06", 29, "三舍前区接收准备转育成的末组，抽称记录随栏卡归档。", (22.4, 20.6, 19.1)),
)


def switch(d, page):
    [(farm,)] = d.rows("select id::text from farm where code='QY-EAST' and status='ACTIVE'")
    page.locator(".work-space").click()
    with page.expect_response(lambda r: r.url.endswith("/me/context") and r.request.method == "PUT") as changed:
        page.get_by_role("option").filter(has_text="QY-EAST").click()
    if not changed.value.ok or changed.value.json()["user"]["spaceId"] != farm or farm == d.farm:
        raise RuntimeError("切换青禾东区失败")
    d.headers["worker"]["X-Context-Version"] = str(changed.value.json()["user"]["contextVersion"])
    page.locator(".work-space").filter(has_text="QY-EAST").wait_for()
    try:
        d.get("worker", f"/farms/{d.farm}/directory")
    except RuntimeError as error:
        if "HTTP 404" not in str(error):
            raise
    else:
        raise RuntimeError("东区会话不应直接读取原场")
    return f"/farms/{farm}"


def run(d):
    page = d.page("worker")
    print("东区 · 切换猪场", flush=True)
    root = switch(d, page)
    page.wait_for_load_state("networkidle")

    def rows(kind):
        return {r["code"]: r for r in d.get("worker", root + "/directory")[kind]}

    print("东区 · 场舍、栏位和批次", flush=True)
    enter(page, "场舍")
    houses = rows("houses")
    for code, name in (("E-H02", "东区保育二舍"), ("E-H03", "东区保育三舍")):
        if code not in houses:
            create_site(page, root, "houses", "新建场舍", code, name)
    enter(page, "栏位")
    houses = rows("houses")
    pens = rows("pens")
    for code, (house, name) in PENS.items():
        if code not in pens:
            create_site(page, root, "pens", "新建栏位", code, name, house + " · " + houses[house]["name"])
    enter(page, "猪群批次")
    batches = rows("batches")
    for cohort, *_ in GROUPS:
        if batch(cohort) not in batches:
            create_site(page, root, "batches", "新建批次", batch(cohort))

    print("东区 · 分栏存栏", flush=True)
    enter(page, "分栏存栏")
    path = root + "/stock-events"
    recorded = {e["reason"] for e in d.get("worker", path)}
    for code, pen, count, reason, _ in GROUPS:
        if reason in recorded:
            continue
        button(page, "存栏变动").click()
        form = page.get_by_role("dialog", name="存栏变动", exact=True)
        select(page, form.locator(".el-select").filter(has=page.get_by_label("批次", exact=True)), batch(code))
        select(page, form.locator(".el-select").filter(has=page.get_by_label("栏位", exact=True)), PENS[pen][1] + " · " + pen)
        form.get_by_role("spinbutton").fill(str(count))
        form.locator("textarea").fill(reason)
        submit(page, path, button(form, "确认"))
        form.wait_for(state="hidden")

    print("东区 · 个体档案", flush=True)
    enter(page, "个体档案")
    animals = root + "/animals"
    tags = {a["earTag"]: a["id"] for a in d.get("worker", animals)}
    for code, _, _, _, weights in GROUPS:
        for i, kg in enumerate(weights, 1):
            tag = f"E-{code}-{i:02d}"
            if tag not in tags:
                tags[tag] = sample(page, animals, code, tag, kg)
            detail = d.get("worker", animals + "/" + tags[tag])
            if not detail["weights"]:
                d.post("worker", f"{animals}/{tags[tag]}/weights",
                       dict(assignmentId=detail["assignmentId"], kg=kg), detail["rowVersion"])

    pens, batches = rows("pens"), rows("batches")
    for code, source, dest, heads, reason in (
        ("N81", "E-P02", "E-P03", 6, "一舍复点后按体型分出六头至小群栏，抽称 03 号随行。"),
        ("N84", "E-P06", "E-P07", 9, "三舍分出较轻的九头留在分群栏，交班时分别记录两栏头数。"),
    ):
        if reason not in recorded:
            batch_id = batches[batch(code)]["id"]
            balance = next(r for r in d.get("worker", root + "/directory")["balances"]
                           if r["batchId"] == batch_id and r["penId"] == pens[source]["id"])
            d.post("worker", path, dict(
                source=dict(batchId=batch_id, penId=pens[source]["id"], version=balance["version"]),
                target=dict(batchId=batch_id, penId=pens[dest]["id"], version=0),
                count=heads, reason=reason, animalIds=[tags[f"E-{code}-03"]]))

    counts = {r["penId"]: r["count"] for r in d.get("worker", root + "/directory")["balances"]}
    if [counts[pens[p]["id"]] for p in PENS] != [26, 6, 27, 30, 20, 9]:
        raise RuntimeError("东区保育分栏与交接清单不一致")
    animals_by_tag = {a["earTag"]: a["penId"] for a in d.get("worker", animals)}
    if animals_by_tag["E-N81-03"] != pens["E-P03"]["id"] or animals_by_tag["E-N84-03"] != pens["E-P07"]["id"]:
        raise RuntimeError("东区转栏耳标位置不符")
    print("东区新增两舍六栏、四批共 118 头、12 份个体称重档案，跨场读取被拒绝。", flush=True)
