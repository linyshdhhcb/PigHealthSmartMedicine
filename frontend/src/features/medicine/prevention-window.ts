type Window = {windowStart:string; windowEnd:string}
type Target = { status:string; completed:number; targetCount:number; blocked:string }

export function onDay(row:Window, day?:Date|null) {
  if (!day) return true
  const start = new Date(day.getFullYear(),day.getMonth(),day.getDate())
  const end = new Date(day.getFullYear(),day.getMonth(),day.getDate()+1)
  return Date.parse(row.windowStart)<end.getTime() && Date.parse(row.windowEnd)>start.getTime()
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
