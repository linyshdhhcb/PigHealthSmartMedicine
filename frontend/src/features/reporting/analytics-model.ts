export type Metric = 'incidentReported'|'incidentAccepted'|'incidentClosed'|'inspectionDue'|'inspectionDone'|
  'inspectionTimely'|'roundOpened'|'roundClosed'|'preventionDue'|'preventionCompleted'
export type Day = { day: string } & Record<Metric,number>
export type Disease = { category: string|null; disease:string|null; classification:string; count:number }
export type Efficiency = {metric:string;population:number;completed:number;durationSamples:number;medianSeconds:number|null;p90Seconds:number|null}
export type Pen = { id:string;houseId:string;house:string;name:string;code:string }
export type Snapshot = {from:string;to:string;timezone:string;asOf:string;houseId:string|null;penId:string|null;
  daily:Day[];diseases:Disease[];efficiency:Efficiency[];pens:Pen[]}
export const groups = {
  incidents: [['异常上报','incidentReported'],['截至查询已接诊','incidentAccepted'],['关闭异常','incidentClosed']],
  inspections: [['到期巡检','inspectionDue'],['已完成','inspectionDone'],['按时完成','inspectionTimely']],
  rounds: [['新开轮次','roundOpened'],['关闭轮次','roundClosed']],
  prevention: [['到期计划头次','preventionDue'],['完成头次','preventionCompleted']],
} as const
export type Group=keyof typeof groups
export const diseaseStates: Record<string,string> = {SUSPECTED:'疑似',CONFIRMED:'专业确认',WITHDRAWN:'已撤回',
  STALE_CONFIRMATION:'确认依据已变更',UNREGISTERED:'未登记'}
export function percent(numerator:number,denominator:number): string {
  return denominator>0 ? (numerator*100/denominator).toFixed(1)+'%' : '—'
}
export function duration(seconds:number|null):string {
  if (seconds===null) return '—'
  if(seconds>=86400)return (seconds/86400).toFixed(1)+' 天'
  if(seconds>=3600)return (seconds/3600).toFixed(1)+' 小时'
  if(seconds>=60)return (seconds/60).toFixed(1)+' 分钟'
  return seconds.toFixed(1)+' 秒'
}
export function total(days:Day[],metric:Metric):number { return days.reduce((n,d)=>n+d[metric],0) }
