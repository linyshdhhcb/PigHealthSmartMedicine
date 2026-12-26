export type CenterFilter = { tab: string; status: string; dueBefore?: string }
export function centerReturn(value: unknown, hash: string): CenterFilter | undefined {
  if (!hash || !value || typeof value !== 'object') return
  const item = value as Record<string, unknown>
  const { tab, status, dueBefore } = item
  if (item.target !== hash || typeof status !== 'string') return
  if (tab !== 'notifications' && tab !== 'work-items') return
  const options = tab === 'notifications' ? ['READ', 'UNREAD'] :
    ['PENDING', 'OVERDUE', 'UNASSIGNED', 'DONE', 'CANCELLED', 'EXPIRED']
  if (status && !options.includes(status)) return
  if (dueBefore !== undefined && (typeof dueBefore !== 'string' || !Number.isFinite(Date.parse(dueBefore)))) return
  return { tab, status, dueBefore }
}
const uuid=/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i
export const linkedPages: ReadonlySet<string> = new Set(['center','inspection','incidents','triage','care','casebook','prevention',
  'prescriptions','houses','pens','batches','stock-events','stock-reviews'])
export function encodeWorkspaceLink(page:string,id:string,farm?:string){
  return linkedPages.has(page) && farm && uuid.test(farm) && uuid.test(id) ? '#work/'+farm+'/'+page+'/'+id : ''
}
export function readWorkspaceLink(hash:string,farm?:string){
  const [,space,page,id]=hash.split('/')
  if(!hash||!space||space!==farm||!page||!id||encodeWorkspaceLink(page,id,farm)!==hash)return null
  return {page,id}
}
