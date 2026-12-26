"""青禾场夜班巡检、临时上报与接诊。仅由 run.py 对隔离副本执行。"""
from collections import Counter
from datetime import datetime, timedelta, timezone
from typing import NamedTuple
from uuid import uuid4


class Event(NamedTuple):
    site: int
    count: int
    text: str
    high: bool = False


# 同批分栏后，A 留栏组、A 转入组和 B 组仍须各自保留批次与位置。
SITES = (("QY-2612-A", 42), ("QY-2612-A", 6), ("QY-2612-B", 17))
EVENTS = {
    # 前八条随巡检提交。键只用于脚本内部关联，不出现在演示页面。
    "water": Event(0, 3, "靠门一侧的三头轮流碰饮水嘴，没见到出水，随后都挪到了中段的饮水点。"),
    "mark": Event(1, 2, "转入的六头里，黄标尾号 08 和 18 的两头与交班单上写的栏位不一致。"),
    "foot": Event(2, 1, "短尾花背在过道口走得慢，转身时右后脚有两次落地不稳，其余同组已经走开。"),
    "bowl": Event(0, 2, "北端料槽有两头反复探头，低头以后马上退开，槽边还能看到一小片结块。"),
    "skin": Event(1, 1, "新转入的小组中，一头左耳背有浅红擦痕，转栏前的交接记录没有提及。"),
    "sleep": Event(2, 3, "靠窗的三头挤在挡板后，关门后仍没有散开，靠内侧的同组分布正常。"),
    "gate": Event(0, 1, "灰耳标 27 的背侧挂到松动的隔栏卡扣，脱开后能随群走，背侧有一道浅印。"),
    "tag": Event(2, 1, "晚班登记的白标尾号 63 不在栏卡上，实地清点总数仍为十七头。"),
    # 临时上报，含待分派、接诊中、补充、复核和撤销等分支。
    "noise": Event(0, 4, "清粪车经过时西端四头突然挤到角落，其中一头被挤倒后未能立即起身，已呼叫值班人员。", True),
    "rest": Event(1, 1, "黄标 12 一直卧在分隔栏旁，其余五头靠近料槽时它只抬头，没有跟过去。"),
    "lamp": Event(2, 2, "靠门两头转身时总在地面亮斑前停一下，从另一侧经过时没有停。"),
    "count": Event(0, 1, "交接本漏记了分栏后留下的黄标 31，电子存栏和现场总数一致，想请下一班核对。"),
    "sound": Event(2, 2, "从窗边连续听到几次短促咳声，初步看是同排两头，尚未看清对应耳标。"),
    "queue": Event(0, 2, "两头在南侧料槽拐角等候，前一拨散开后仍未靠近，观察位置被挡板遮住。"),
    "shadow": Event(0, 1, "东墙边一头似乎低着头反复抖动，隔着观察窗看不清，申请现场核实。"),
    "jump": Event(2, 1, "一头跨过门槛时有短暂停顿，第二遍走过去正常，麻烦核对门口录像。"),
    "curl": Event(0, 2, "南角两头在同一根立柱旁来回蹭肩，暂时没有看见破皮。"),
    "draft": Event(2, 2, "风机启动时，门旁两头往相邻的躺卧区挪动，停机后又回到原位。"),
    "wet": Event(0, 2, "后排有两头腹侧沾水，站起后能看到地垫边缘一处湿印，尚未确认来源。"),
    "number": Event(0, 1, "巡栏补记的深色耳标看着像 41，但台账只查到 14，发现位置在西门里侧。"),
    "pace": Event(2, 1, "白标 52 沿隔板来回走了几趟，转角处停留较久，同组其他头只经过一次。"),
    "line": Event(0, 2, "清扫完成后，靠近通道的两头反复靠近门缝，没跟上同组回休息区。"),
}

# 位置、计划名、两项检查、巡检备注、首项异常对应的事件。空备注表示留给体验者接续。
ROUNDS = (
    (0, "留栏组 · 分栏后水点走查", "饮水嘴出水", "槽边积水", "门侧与中段表现不同，已标明受影响位置。", "water"),
    (1, "转入组 · 栏卡交接", "耳标与交接单", "转入总数", "现场点到六头，其中两枚黄标需要回看转栏单。", "mark"),
    (2, "B 批 · 通道步态观察", "转身与落脚", "通道障碍", "过道没有杂物，记录一头转身时的变化。", "foot"),
    (0, "留栏组 · 舍内照明", "门口灯带", "过道照度", "门口灯带均亮，过道能读清栏卡。", ""),
    (1, "转入组 · 分隔围挡", "插销固定", "底边空隙", "活动隔板上下两处固定牢靠，底边无可见缺口。", ""),
    (2, "B 批 · 料槽余量", "料槽余料", "下料口", "前后两段只留少量碎料，下料口没有架空。", ""),
    (0, "留栏组 · 北端采食观察", "靠槽行为", "挡板间距", "北端出现两头探槽即退，旁边挡板没有移位。", "bowl"),
    (1, "转入组 · 体表交接", "耳背和颈侧", "尾根外观", "留意到一处耳背擦痕，其他可见处未发现变化。", "skin"),
    (2, "B 批 · 窗边卧位分布", "群体分布", "卧区干燥度", "靠窗挡板后有聚集，卧区表面干燥。", "sleep"),
    (0, "留栏组 · 排水沟回看", "沟口通畅", "盖板平整", "清扫后的排水沟无堵塞，盖板与地面齐平。", ""),
    (1, "转入组 · 近槽饮水", "低位水点", "水盘回水", "低位水点能正常出水，水盘无漫溢。", ""),
    (2, "B 批 · 门口防滑垫", "边角固定", "表面破损", "四角压条完整，进出路线无卷边。", ""),
    (0, "留栏组 · 隔栏连接件", "卡扣松动", "栏门闭合", "西侧一处卡扣外翻，栏门能正常闭合。", "gate"),
    (1, "转入组 · 料位复核", "空余料位", "同组争抢", "六头可分两侧靠近料槽，空位充足。", ""),
    (2, "B 批 · 白标登记复核", "耳标清册", "在栏数量", "总数吻合，一枚尾号在纸质栏卡上未找到。", "tag"),
    (0, "留栏组 · 走道交接", "车道净空", "工具归位", "推车已收回工具间，通道两端无堆物。", ""),
    (1, "转入组 · 卧区复核", "垫面干湿", "卧位空间", "隔板内侧垫面干爽，六头都有卧位。", ""),
    (2, "B 批 · 水管接头", "接头渗漏", "管夹固定", "沿墙查看两处弯头，未见水滴，管夹均在位。", ""),
    (0, "留栏组 · 存栏交接", "分栏清点", "批次牌", "分两段清点四十二头，批次牌指向原栏。", ""),
    (1, "转入组 · 通道适应", "通过围挡", "随群活动", "围挡旁留出转身位置，六头均能顺利经过。", ""),
    (2, "B 批 · 窗口防护", "网面完整", "窗扣固定", "内侧护网无明显破损，两侧窗扣已扣好。", ""),
    (0, "留栏组 · 料线交班", "料线运行声", "末端接料盘", "输送时声音均匀，末端盘内没有异物。", ""),
    (1, "转入组 · 物品分区", "用具标识", "挂钩位置", "蓝柄工具与转入区标识一致，挂位清楚。", ""),
    (2, "B 批 · 交班计数", "在栏数量", "批次归属", "白标十七头，未把同栏的六头黄标计入。", ""),
    (0, "留栏组 · 早班水线回访", "门侧水点", "轮候情况", "", ""),
    (1, "转入组 · 交接后复点", "耳标尾号", "栏卡签字", "", ""),
    (2, "B 批 · 早班活动跟踪", "起身情况", "行走路线", "", ""),
)


class Care(NamedTuple):
    stage: str
    finding: str
    observe: str
    feedback: str
    result: str = ""


CASES = {
    "water": Care("CLOSED", "门侧水点短时断流，三头转到中段后均能饮水。",
                  "会同设备员复看门侧水点并比对三头的饮水位置。", "记录出水情况和回到原水点的头数。",
                  "设备员复位阀门后出水平稳，原先三头均已在门侧饮水。"),
    "mark": Care("CLOSED", "两枚黄标对应的转入栏次与纸质交接单有出入。",
                 "将六枚黄标与原始转栏凭据逐一核对。", "列出有差异的尾号与实际栏位。",
                 "08 和 18 均在二栏，原始转栏单一致，交接本沿用了旧栏号。"),
    "foot": Care("STARTED", "转身落脚变化仅见于短尾花背，直行情况待补充。",
                 "在同一过道分别记录直行和转弯的表现。", "标明转向、出现次数和所涉个体。"),
    "bowl": Care("REVIEW", "北端有两头靠槽后退开，局部余料状态与中段不同。",
                 "复看清槽交接单并追踪原先两头的靠槽表现。", "回填北端余料和再次靠槽情况。",
                 "已核对清槽时间，北端结块已清走，原来两头均已靠近料槽。"),
    "skin": Care("SIGNED", "新转组仅一头左耳背有浅色擦痕，缺少转栏前的近照。",
                 "核对转入清单，补记该头耳标及擦痕外观。", "写明擦痕位置和前后变化。"),
    "sleep": Care("DRAFT", "三头集中在同一挡板后，尚不清楚与窗边环境的关系。",
                  "按窗边和内侧分别记录卧位分布。", "附各区域头数和观察时点。"),
    "gate": Care("REVIEW", "灰标 27 背侧浅印位置与外翻卡扣高度相近。",
                 "查阅维修交接单，复看原位置通行和背侧印迹。", "回填维修结果与经过该处时的表现。",
                 "卡扣已经收拢并固定，27 号再次经过时未碰到，背侧浅印仍可见。"),
    "tag": Care("READY", "现场多见尾号 63，班组手抄清册有一处倒序。",
                "复核原始入栏登记、耳标与白标清册。", "确认白标总数与尾号差异。",
                "十七头总数正确，入栏原单写的是 63，手抄清册误写成 36，已由交接双方核实。"),
    "noise": Care("STARTED", "西端拥挤后有一头起身较慢，已安排现场跟踪。",
                  "记录四头散开后的活动，单独标记迟起的一头。", "描述起身与随群情况，补上耳标。"),
    "rest": Care("SIGNED", "黄标 12 对同伴移动有反应，暂未见它跟到料槽。",
                 "对照转栏交接单，单列黄标 12 的活动记录。", "报告是否起身、是否随群和观察时间。"),
    "lamp": Care("OPEN", "两头只在亮斑前停步，需比对不同照明条件下的经过记录。", "", ""),
}


def stamp(hours=0):
    return (datetime.now(timezone.utc) + timedelta(hours=hours)).isoformat()


def select(page, label, value):
    field(page, label).locator(".el-select").click()
    page.locator(".el-select-dropdown__item:visible").filter(has_text=value).click()


def field(page, label):
    return page.locator(".el-dialog:visible .el-form-item").filter(has_text=label)


def number(page, label, value):
    control = field(page, label).locator(".el-input-number input")
    control.fill(str(value))
    control.press("Tab")


def button(scope, label):
    scope.get_by_role("button", name=label, exact=True).click()


def row(page, text):
    return page.locator(".el-table__row").filter(has_text=text)


def menu(page, label):
    tab = page.get_by_role("menuitem", name=label, exact=True)
    tab.and_(page.locator(".work-tab:not(.is-disabled)")).click()
    tab.and_(page.locator("[aria-current=page]")).wait_for()


class Field:
    def __init__(self, demo):
        self.d = demo
        self.base = f"/farms/{demo.farm}"
        balances = demo.get("manager", self.base+"/directory")["balances"]
        self.locations = []
        for code, count in SITES:
            b, = [b for b in balances if b["code"] == code and b["count"] == count]
            self.locations.append(dict(batchId=b["batchId"], penId=b["penId"]))
        candidates = demo.get("manager", self.base+"/duty-candidates")
        self.people = {}
        for role in ("worker", "vet"):
            members = {c["memberId"] for c in candidates
                       if c["login"] == "demo_"+role and c["penId"] == demo.pen}
            self.people[role], = members

    def confirm(self, page, path, label="确认"):
        dialog = page.locator(".el-dialog:visible")
        with page.expect_response(lambda r: r.request.method == "POST"
                                  and r.url.endswith("/api/v1"+self.base+path)) as response:
            button(dialog, label)
        if not response.value.ok:
            raise RuntimeError(f"{label} HTTP {response.value.status}")
        dialog.wait_for(state="hidden")

    def one(self, sql, *args):
        rows = self.d.rows(sql, (self.d.farm, *args))
        if len(rows) > 1:
            raise RuntimeError("本轮记录不唯一，停止以免串联其他业务")
        return rows[0] if rows else None

    def report_id(self, key):
        found = self.one("select id::text from incident where farm_id=%s and description=%s",
                         EVENTS[key].text)
        if not found:
            raise RuntimeError("未找到上报回执 "+key)
        return found[0]

    def site(self, page, index):
        code, count = SITES[index]
        select(page, "场舍 / 栏位 / 批次", f"{code} · {count} 头")

    def describe(self, page, event):
        if event.high:
            field(page, "紧急程度").get_by_text("紧急", exact=True).click()
        number(page, "受影响数量", event.count)
        field(page, "现场描述").locator("textarea").fill(event.text)

    def inspect(self):
        manager, worker = self.d.page("manager"), self.d.page("worker")
        menu(manager, "健康巡检")
        manager.locator(".el-segmented").get_by_text("巡检计划", exact=True).click()
        for i, (site, name, first, second, notes, key) in enumerate(ROUNDS):
            def current():
                return self.one("""select t.id::text, t.status from inspection_task t
                    join inspection_plan p on p.id=t.plan_id and p.farm_id=t.farm_id
                    where t.farm_id=%s and p.name=%s""", name)

            if not current():
                if i < 2:
                    button(manager, "新建计划")
                    field(manager, "计划名称").locator("input").fill(name)
                    self.site(manager, site)
                    select(manager, "执行人", "demo_worker")
                    number(manager, "间隔天数", 0)
                    field(manager, "检查项").locator("textarea").fill(first+"\n"+second)
                    self.confirm(manager, "/inspection-plans")
                else:
                    self.d.post("manager", self.base+"/inspection-plans", dict(
                        name=name, cadenceDays=0, deadlineMinutes=180 if notes else 480,
                        memberId=self.people["worker"], **self.locations[site], checklist=[first, second]))
            task, status = current()
            if i == 0:
                menu(worker, "健康巡检")
            elif i == 1:
                button(worker, "刷新")
            if status not in ("PENDING", "STARTED") or (not notes and site != 0):
                continue
            path = "/inspection-tasks/"+task
            if i < 2:
                if status == "PENDING":
                    button(row(worker, name), "开始巡检")
                    self.confirm(worker, path+"/start")
                button(row(worker, name), "填写巡检")
                number(worker, "观察数量", SITES[site][1])
                field(worker, first).get_by_text("异常", exact=True).click()
                field(worker, second).get_by_text("正常", exact=True).click()
                field(worker, "巡检备注").locator("textarea").fill(notes)
                self.describe(worker, EVENTS[key])
                self.confirm(worker, path+"/submit", "提交巡检和异常")
                continue
            if status == "PENDING":
                self.d.post("worker", self.base+path+"/start", {})
            if not notes:
                continue
            when = stamp()
            reports = []
            if key:
                e = EVENTS[key]
                reports.append(dict(**self.locations[site], houseId=self.d.house, occurredAt=when,
                                    priority="HIGH" if e.high else "NORMAL", affectedCount=e.count,
                                    countUnknown=False, description=e.text))
            outcome = "ABNORMAL" if key else "NORMAL"
            receipt = self.d.post("worker", self.base+path+"/submit", dict(
                clientEventId=str(uuid4()), observedAt=when, observedCount=SITES[site][1],
                outcome=outcome, answers=[outcome, "NORMAL"], notes=notes, incidents=reports), 2)
            if len(receipt["incidentIds"]) != len(reports):
                raise RuntimeError("巡检与异常回执不匹配")

    def reports(self):
        worker = self.d.page("worker")
        menu(worker, "异常上报")
        linked = {r[-1] for r in ROUNDS}
        for key, e in EVENTS.items():
            if key in linked or self.one("select id from incident where farm_id=%s and description=%s", e.text):
                continue
            button(worker, "临时上报")
            self.site(worker, e.site)
            self.describe(worker, e)
            self.confirm(worker, "/incidents")
        return {key: self.report_id(key) for key in EVENTS}

    def triage(self, ids):
        manager = self.d.page("manager")
        menu(manager, "异常上报")
        unassigned = ("pace", "line")
        waiting = ("draft", "wet")
        questions = {
            "sound": "请补上窗边的具体位置和能辨认的耳标，并说明听到声音时的活动情况。",
            "queue": "请从南侧通道再核对一次等候的头数，补上两头耳标。",
        }
        closed = {
            "shadow": ("现场确认是窗框晃动造成的重影，东墙旁个体活动正常。", "已与巡栏人共同回看，后续有变化请补记。"),
            "jump": ("回看门口录像，门槛处有短暂停顿，随后经过正常。", "已记录门口情况，再次出现可发起复核。"),
        }
        for key, ref in ids.items():
            path = "/incidents/"+ref
            state = self.d.get("worker", self.base+path)
            if key == "number":
                if state["status"] != "WITHDRAWN":
                    self.d.post("worker", self.base+path+"/withdraw",
                                dict(reason="现场核对为 14，刚才从背面读反了尾号，撤回这条误报。"),
                                state["rowVersion"])
                continue
            if key in unassigned or state["status"] != "UNASSIGNED":
                continue
            reason = "请当班兽医核对"+("巡检异常" if key in CASES else "交接补报")+"，"+EVENTS[key].text
            button(row(manager, ref[:8].upper()), "分派兽医")
            select(manager, "兽医", "demo_vet")
            field(manager, "操作原因").locator("textarea").fill(reason)
            self.confirm(manager, path+"/assign")

        vet = self.d.page("vet")
        menu(vet, "接诊队列")
        for key, ref in ids.items():
            if key in (*unassigned, *waiting, "number"):
                continue
            path = "/incidents/"+ref

            def state():
                return self.d.get("worker", self.base+path)

            def action(role, name, **body):
                self.d.post(role, self.base+path+"/"+name, body, state()["rowVersion"])

            table = row(vet, ref[:8].upper())
            if state()["status"] == "WAITING":
                button(table, "接诊")
                self.confirm(vet, path+"/claim", "确认接诊")
            if state()["status"] == "IN_TRIAGE":
                if key in CASES:
                    button(table, "新建病例")
                    field(vet, "处理原因").locator("textarea").fill(CASES[key].finding)
                    self.confirm(vet, path+"/open-case", "确认新建病例")
                elif key in questions and not self.one(
                        "select id from incident_supplement where farm_id=%s and incident_id=%s", ref):
                    action("vet", "request-info", reason=questions[key])
                elif key in closed:
                    action("vet", "close", reason=closed[key][0], feedback=closed[key][1])
            if key == "queue" and state()["status"] == "NEEDS_INFO":
                action("worker", "supplements", description="从南通道复看，黄标 09 和 23 先后靠槽，等候的共两头。",
                       attachmentIds=[], attachmentPending=False)
            if key == "jump" and state()["status"] == "CLOSED":
                action("worker", "request-review", reason="换角度后看到门槛旁有一处反光，请再看下对应画面。")

    def care(self, key, ref):
        c = CASES[key]
        case_id, = self.one("select case_id::text from case_incident where farm_id=%s and incident_id=%s", ref)
        path = self.base+"/cases/"+case_id

        def current():
            return self.d.get("vet", path)

        def vet(action, **data):
            return self.d.post("vet", path+"/"+action, data, current()["rowVersion"])

        def plan():
            return self.one("select id::text,status from care_plan where farm_id=%s and case_id=%s", case_id)

        if c.stage == "OPEN":
            return
        if not self.one("select id from case_note where farm_id=%s and case_id=%s and kind='CONFIRMATION'", case_id):
            vet("notes", kind="CONFIRMATION", body=c.finding)
        if not plan():
            vet("plans", incidentId=ref, locationVersion=current()["sources"][0]["locationVersion"],
                memberId=self.people["worker"], body=c.observe, feedbackRequired=c.feedback, reason=c.finding,
                dueAt=stamp(2 if EVENTS[key].high else 8), followUpDueAt=stamp(24))
        if c.stage == "DRAFT":
            return
        plan_id, status = plan()
        if status == "DRAFT":
            self.d.post("vet", self.base+"/plans/"+plan_id+"/sign", dict(caseVersion=current()["rowVersion"]))
        if c.stage == "SIGNED":
            return
        task, state = self.one("select id::text,status from execution_task where farm_id=%s and plan_id=%s", plan_id)
        work = self.base+"/care-tasks/"+task
        if state == "PENDING":
            self.d.post("worker", work+"/start", {})
        if c.stage == "STARTED":
            return
        if state != "DONE":
            target = self.d.get("worker", work)
            self.d.post("worker", work+"/executions",
                        dict(actualTarget=target["pen"], completedItems=c.observe, result=c.result,
                             complete=True, occurredAt=stamp(), attachmentIds=[]), 2)
        if c.stage == "REVIEW":
            return
        if current()["phase"] == "REVIEW":
            vet("follow-ups", findings=c.result, remaining="无待核对项", nextSteps="交班时附上本次核对记录。", decision="READY")
        if c.stage == "CLOSED" and current()["phase"] == "READY":
            vet("close", summary=c.finding, conclusion=c.result)

    def remind(self, ids):
        for key, kind, action, event, reason in (
            ("wet", "INCIDENT", "nudge", "MANAGER_NUDGE", "交班时此项仍在等待接诊，请当班兽医留意后排记录。"),
            ("gate", "CASE", "follow-up", "FOLLOW_UP_REQUEST", "维修回执和养殖员反馈均已提交，请复查原位置与卡扣情况。"),
        ):
            source = ids[key]
            if kind == "CASE":
                source, = self.one("select case_id::text from case_incident where farm_id=%s and incident_id=%s", source)
            work, version = self.one("""select id::text,row_version from work_state
                where farm_id=%s and kind=%s and source_id=%s and current_status='OPEN'""", kind, source)
            sql = """select count(*) from notification n join account a on n.recipient=a.id
                     where n.work_id=%s and n.event=%s and a.login_norm='demo_vet'"""
            if self.d.rows(sql, (work, event)) == [(0,)]:
                self.d.post("manager", self.base+"/work-items/"+work+"/"+action, dict(reason=reason), version)
            if self.d.rows(sql, (work, event)) != [(1,)]:
                raise RuntimeError("催办或复查通知未送达指定兽医")

    def verify(self, ids):
        states = Counter(self.d.get("worker", self.base+"/incidents/"+ref)["status"] for ref in ids.values())
        phases = Counter()
        execution = Counter()
        for key in CASES:
            case_id, = self.one("select case_id::text from case_incident where farm_id=%s and incident_id=%s", ids[key])
            detail = self.d.get("vet", self.base+"/cases/"+case_id)
            phases[detail["phase"]] += 1
            task = self.one("""select t.status from care_plan p join execution_task t
                on t.farm_id=p.farm_id and t.plan_id=p.id
                where p.farm_id=%s and p.case_id=%s and p.incident_id=%s""", case_id, ids[key])
            if task:
                execution[task[0]] += 1
            if key == "foot":
                # 能看到自己的执行任务，不意味着有权打开兽医的病例详情。
                try:
                    self.d.get("worker", self.base+"/cases/"+case_id)
                except RuntimeError as exc:
                    if "HTTP 404 " not in str(exc):
                        raise
                else:
                    raise RuntimeError("养殖员可见兽医专属病例")
        results = Counter()
        for site, name, _, _, _, key in ROUNDS:
            result, incident = self.one("""select coalesce(r.outcome, t.status), i.id::text from inspection_plan p
                join inspection_task t on p.id=t.plan_id and p.farm_id=t.farm_id
                left join inspection_record r on r.task_id=t.id and r.farm_id=t.farm_id
                left join incident i on i.record_id=r.id and i.farm_id=r.farm_id
                where p.farm_id=%s and p.name=%s and p.pen_id=%s and p.batch_id=%s""",
                name, self.locations[site]["penId"], self.locations[site]["batchId"])
            if incident != ids.get(key):
                raise RuntimeError("巡检和异常关联错误")
            results[result] += 1
        print("field inspections", dict(results), "incidents", dict(states),
              "cases", dict(phases), "execution", dict(execution), flush=True)
        if results != Counter(NORMAL=16, ABNORMAL=8, STARTED=1, PENDING=2):
            raise RuntimeError("巡检结果分布偏离预期")
        if states != Counter(IN_CASE=11, IN_TRIAGE=3, NEEDS_INFO=1, CLOSED=1, REVIEW=1,
                             WAITING=2, WITHDRAWN=1, UNASSIGNED=2):
            raise RuntimeError("异常处理进度偏离预期")
        if phases != Counter(CLOSED=2, READY=1, ASSESSMENT=2, ACTIVE=4, REVIEW=2):
            raise RuntimeError("病例进度偏离预期")
        if execution != Counter(DONE=5, STARTED=2, PENDING=2):
            raise RuntimeError("处置进度偏离预期")


def run(d):
    f = Field(d)
    f.inspect()
    ids = f.reports()
    f.triage(ids)
    for key in CASES:
        f.care(key, ids[key])
    f.remind(ids)
    f.verify(ids)
