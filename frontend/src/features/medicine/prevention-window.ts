type Window = {windowStart:string; windowEnd:string}
type Target = { status:string; completed:number; targetCount:number; blocked:string }

export function onDay(row:Window, day?:Date|null) {
  if (!day) return true
  const start = new Date(day.getFullYear(),day.getMonth(),day.getDate())
  const end = new Date(day.getFullYear(),day.getMonth(),day.getDate()+1)
  return Date.parse(row.windowStart)<end.getTime() && Date.parse(row.windowEnd)>start.getTime()
}

export function feedbackTimeError(
  row: Window & { revision: number; history: { revision: number; assignedAt?: string }[] },
  occurred: Date,
  now = Date.now(),
) {
  const time = occurred.getTime()
  const assignment = row.history.find(h => h.revision === row.revision)?.assignedAt
  if (assignment && time < Date.parse(assignment)) return '实际发生时间不能早于本次派发时间'
  if (!(time >= Date.parse(row.windowStart) && time < Date.parse(row.windowEnd) && time <= now))
    return '请核对实际时间和任务时间窗'
  return ''
}

export function progress(rows:Target[]) {
  const confirmed = rows.filter(row=>!['DRAFT','CANCELLED'].includes(row.status))
  const total = confirmed.reduce((sum,row)=>sum+row.targetCount,0)
  const completed = confirmed.reduce((sum,row)=>sum+row.completed,0)
  const missed = confirmed.filter(row=>row.blocked==='MISSED' && row.completed < row.targetCount)
  return {
    total, completed,
    percent: total ? (100*completed/total).toFixed(1)+'%' : '暂无',
    missed:missed.length,
    missingCount:missed.reduce((sum,row)=>sum+row.targetCount-row.completed,0),
  }
}
