"""Follow the two shifts in the main farm. No direct database writes."""
from datetime import datetime, timedelta
from collections import Counter

from playwright.sync_api import expect
from farm import button, submit

# 栏位、负责人、截止小时、交班事项、办理方式、办理记录
DUTIES = (
    ("DEMO-P1", "worker", 3, "一栏门扣松动复核与维修签收", "done", "紧固件已更换，试开关三次，维修单归入一舍夜班夹。"),
    ("QY-P02", "worker", 5, "二栏交班清点并复核两张分群卡", "done", "分群卡分别为 6 头和 17 头，现场点数与栏卡一致。"),
    ("DEMO-P1", "vet", 6, "对照首轮记录核实一栏观察表签字", "done", "首轮观察表签字齐全，复核页已归档。"),
    ("QY-P02", "worker", 9, "二栏补换褪色栏卡并保留原批号", "done", "原卡拍照存档，新卡已分别标明两批批号。"),
    ("DEMO-P1", "worker", 11, "核实饮水表交班读数的计量单位", "done", "表盘为立方米，原抄表单已补单位，夜班复核签字。"),
    ("QY-P02", "vet", 15, "核查二栏当日巡检表的缺页情况", "done", "纸质补页与电子记录已逐项核对，交班本补页索引已登记。"),
    ("DEMO-P1", "worker", 18, "一栏料槽清单补录备用编号", "cancel", "备用槽尚未交付，本次不纳入在用设备清单。"),
    ("QY-P02", "vet", 20, "二栏独立复核记录归档", "reassign", "按排班由独立复核兽医整理签收联。"),
    ("DEMO-P1", "vet", 24, "一栏现场反馈与交班时间核对", "accept", "接班兽医已到场，请接手核对一栏反馈的时间。"),
    ("QY-P02", "vet", 27, "二栏复查单交接前清点", "decline", "晚班请协助核对二栏复查单页码，无法到场请退回。"),
    ("DEMO-P1", "vet", 31, "一栏补记交接单复印件去向", "cancel-offer", "原定外出，拟交由复核兽医登记复印件去向。"),
    ("QY-P02", "worker", 8, "二栏过道指示灯故障跟进和回执登记", "open", ""),
    ("DEMO-P1", "worker", 14, "一栏核对备用耳标与领取台账", "open", ""),
    ("DEMO-P1", "worker", 32, "一栏抽称前复核地磅校准标签", "open", ""),
    ("QY-P02", "worker", 43, "二栏登记下一班料车到场时段", "open", ""),
    ("DEMO-P1", "vet", 49, "核实一栏近期撤销记录有无重复登记", "open", ""),
    ("QY-P02", "vet", 68, "汇总二栏两批次巡检反馈差异", "open", ""),
    ("DEMO-P1", "consult", 56, "汇总一栏本周需要补签的交接回执", "offer", "复核岗次日休班，请值班兽医接收一栏回执汇总工作。"),
)


def assign(page, path, item):
    code, user, hours, title, *_ = item
    button(page, "分派任务").click()
    dialog = page.get_by_role("dialog", name="分派任务", exact=True)
    dialog.get_by_label("任务名称", exact=True).fill(title)
    if hours in (3, 8):
        dialog.get_by_text("紧急", exact=True).click()
    time = dialog.get_by_placeholder("选择未来时间")
    time.fill((datetime.now()+timedelta(hours=hours)).strftime("%Y-%m-%d %H:%M:%S"))
    time.press("Enter")
    dialog.locator(".el-select").click()
    page.get_by_role("option").filter(has_text="demo_"+user).filter(has_text=code).click()
    submit(page, path, button(dialog, "确认"))
    dialog.wait_for(state="hidden")


def finish(page, path, title, reason):
    page.locator(".work-messages button").click()
    button(page, "查询").click()
    row = page.locator(".el-table__body tr").filter(has_text=title)
    button(row, "详情").click()
    button(page.get_by_role("dialog", name="事项详情"), "办结").click()
    form = page.get_by_role("dialog", name="办结", exact=True)
    form.locator("textarea").fill(reason)
    submit(page, path+"/complete", button(form, "确认"))
    form.wait_for(state="hidden")


def run(d):
    page = d.page("manager")
    page.locator(".work-messages button").click()
    expect(button(page, "分派任务")).to_be_visible()
    base = "/farms/"+d.farm
    path = base+"/work-items"
    people = {(x["code"], x["login"]): x["memberId"] for x in d.get("manager", base+"/duty-candidates")}
    titles = [r[3] for r in DUTIES]
    sql = """select w.id::text,w.status,w.row_version,t.id::text,t.status
             from work_item w left join work_transfer t on w.id=t.work_id
             where w.kind='DUTY' and w.farm_id=%s and w.title=%s"""
    for item in DUTIES:
        code, user, _, title, action, reason = item
        rows = d.rows(sql, (d.farm, title))
        if not rows:
            assign(page, path, item)
            rows = d.rows(sql, (d.farm, title))
        [(work, status, version, transfer, state)] = rows
        if status != "OPEN" or action == "open":
            continue
        target = path+"/"+work
        if action == "done":
            finish(d.page(user), target, title, reason)
        elif action == "cancel":
            d.post("manager", target+"/cancel", dict(reason=reason), version)
        elif action == "reassign":
            if version == 1:
                d.post("manager", target+"/reassign", dict(reason=reason, memberId=people[code,"demo_consult"]), version)
        else:
            recipient = "vet" if user == "consult" else "consult"
            if not transfer:
                transfer = d.post("manager", target+"/offer",
                                  dict(reason=reason, memberId=people[code,"demo_"+recipient]), version)
            if action != "offer" and state in (None, "OPEN"):
                actor, decision = ("manager", "cancel") if action == "cancel-offer" else (recipient, action)
                d.post(actor, f"{base}/work-transfers/{transfer}/{decision}", {})
    rows = d.rows("""select w.status,t.status from work_item w left join work_transfer t on t.work_id=w.id
                     where w.farm_id=%s and w.title=any(%s) and w.kind='DUTY'""", (d.farm, titles))
    duties = Counter(s for s, _ in rows)
    offers = Counter(t for _, t in rows if t)
    print("duties", dict(duties), "transfers", dict(offers), flush=True)
    if duties != Counter(DONE=6, CANCELLED=1, OPEN=11) or offers != Counter(ACCEPTED=1, DECLINED=1, CANCELLED=1, OPEN=1):
        raise RuntimeError("交班状态不符合预期")
