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
