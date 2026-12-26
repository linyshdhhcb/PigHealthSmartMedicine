import {test} from 'node:test'
import assert from 'node:assert/strict'
import {ref} from 'vue'
import {setImmediate as flush} from 'node:timers/promises'
import {compilePage} from './page-fixture.mjs'
const gw={channel:'GATEWAY',configured:true,eligible:true,subscriptionId:'gw',items:[]}
const email={channel:'EMAIL',configured:true,eligible:true,subscriptionId:null,items:[]}
async function setup(options={}) {
 const scope=ref('F'), calls=[], state={configured:true,channels:[{...gw},{...email}],...options.data}
 const {page,hooks}=await compilePage('index',{'../../core/session':{
   me:ref({user:{id:'A',login:'synthetic'},spaces:[]}),farm:ref({id:'F'}),vet:ref(true),worker:ref(true),canReport:ref(true),
   scope,profile:ref(),refresh:async()=>{},loadProfile:async()=>{},describe:String,
   api:async(path,method,body)=>{calls.push({path,method,body});if(method==='POST'&&path==='/me/reminders')state.channels[1].subscriptionId='e';return structuredClone(state)},
   ...options.session,
 }})
 globalThis.uni={showModal:async()=>({confirm:true})}
 const view=page.setup({},{expose(){}})
 await view.refreshReminders()
 return {view,hooks,scope,calls,state}
}
test('首页只取八条待办，通知和个人资料同时加载',async t=>{
 const requests=[],pending=Promise.withResolvers()
 const {view}=await setup({session:{
  loadProfile:()=>{requests.push('profile');return pending.promise},
  field:async path=>{requests.push(path);return {items:[{id:'task'}]}},
 }})
 t.after(()=>delete globalThis.uni)
 await view.load()
 assert.deepEqual(requests,['/work-items?status=PENDING&limit=8'])
 assert.equal(view.tasks.value[0].id,'task')
 view.go(3)
 await flush()
 assert.deepEqual(requests.slice(1).sort(),['/notifications?limit=15','profile'])
 assert.equal(view.loaded.value,true)
 assert.equal(view.busy.value,true)
 pending.reject(Error('profile unavailable'))
 await flush()
 assert.equal(view.busy.value,false)
 assert.equal(view.error.value,'')
})

test('未选场不加载任何场内待办或通知',async t=>{
 const paths=[]
 const {view}=await setup({session:{farm:ref(),field:async path=>paths.push(path)}})
 t.after(()=>delete globalThis.uni)
 await view.load()
 assert.deepEqual(paths,[])
})

test('unverified or unconfigured email never subscribes; explicit verified email consent sends channel only',async t=>{
 const {view, calls, state}=await setup({data:{channels:[{...gw},{...email,eligible:false}]}})
 t.after(()=>delete globalThis.uni)
 await view.consent(view.channels.value[1]);assert.equal(calls.length,1)
 state.channels[1].eligible=true;state.channels[1].configured=false;await view.refreshReminders()
 await view.consent(view.channels.value[1]);assert.equal(calls.length,2)
 state.channels[1].configured=true;await view.refreshReminders()
 let content='';uni.showModal=async req=>{content=req.content;return {confirm:true}}
 await view.consent(view.channels.value[1]);await flush()
 assert.match(content,/本人已验证邮箱/)
 assert.deepEqual(calls.find(c=>c.method==='POST'),{path:'/me/reminders',method:'POST',body:{channel:'EMAIL'}})
})
test('scope changes during consent cannot send late subscription or unsubscribe',async t=>{
 const {view,scope,calls}=await setup();t.after(()=>delete globalThis.uni)
 uni.showModal=async()=>{scope.value='G';return {confirm:true}}
 await view.consent(view.channels.value[1]);await flush()
 assert.equal(calls.filter(c=>c.method==='POST').length,0)
})
test('unknown and stale deliveries cannot invoke retry; server retryable controls explicit delivery',async t=>{
 const failed={id:'one',state:'FAILED',retries:0,retryable:true},unknown={...failed,id:'two',lastError:'UNKNOWN'}
 const {view,calls,state}=await setup({data:{channels:[{...gw,items:[failed,unknown]},{...email}]}})
 t.after(()=>delete globalThis.uni)
 const channel=view.channels.value[0]
 view.retryDelivery(channel,channel.items[1]);assert.equal(calls.length,1)
 state.channels[0].items=[];await view.refreshReminders();view.retryDelivery(channel,failed);assert.equal(calls.length,2)
 state.channels[0].items=[failed];await view.refreshReminders()
 view.retryDelivery(view.channels.value[0],view.channels.value[0].items[0]);await flush()
 assert.ok(calls.some(c=>c.path==='/me/reminders/deliveries/one/retry'&&c.method==='POST'))
})

test('WeChat consent is opt-in and stale callbacks cannot claim success in another farm',async t=>{
 const {view,scope,calls,hooks}=await setup({session:{todoTemplateId:'fixture',
   field:async(path,method,body)=>calls.push({path,method,body})}})
 uni.login=async()=>({code:'test-code'})
 t.after(()=>delete globalThis.uni)
 let req
 uni.requestSubscribeMessage=r=>{req=r}
 hooks.load({entry:'todo'})
 assert.equal(req,undefined)
 view.requestReminder()
 assert.deepEqual(req.tmplIds,['fixture'])
 req.success({fixture:'reject'})
 assert.match(view.permissionHint.value,/未授权/)
 view.requestReminder()
 await req.success({fixture:'accept'})
 assert.deepEqual(calls.at(-1),{path:'/wechat-reminders',method:'POST',body:{code:'test-code',templateId:'fixture'}})
 assert.match(view.permissionHint.value,/已授权/)
 view.requestReminder()
 scope.value='G'
 await flush()
 req.success({fixture:'accept'})
 assert.equal(view.permissionHint.value,'')
 assert.equal(calls.filter(c=>c.method==='POST').length,1)
})

test('authorization interrupted during login never submits after returning to page',async t=>{
 let sent=0,resolveLogin,req
 const {view,hooks}=await setup({session:{todoTemplateId:'fixture',field:async()=>sent++}})
 t.after(()=>delete globalThis.uni)
 uni.login=()=>new Promise(resolve=>{resolveLogin=resolve})
 uni.requestSubscribeMessage=r=>{req=r}
 view.requestReminder()
 const pending=req.success({fixture:'accept'})
 hooks.hide()
 view.hidden.value=false
 view.requestReminder()
 resolveLogin({code:'stale'})
 await pending
 assert.equal(sent,0)
 assert.equal(view.requesting.value,true)
 req.fail()
 assert.equal(view.requesting.value,false)
})

test('unknown consent response after a network interruption never resubmits',async t=>{
 let sent=0,req
 const {view}=await setup({session:{todoTemplateId:'fixture',field:async()=>{sent++;throw Error('offline')}}})
 t.after(()=>delete globalThis.uni)
 uni.login=async()=>({code:'fixture'})
 uni.requestSubscribeMessage=r=>{req=r}
 view.requestReminder()
 view.requestReminder()
 await req.success({fixture:'accept'})
 await flush()
 assert.equal(sent,1)
 assert.match(view.permissionHint.value,/未确认登记结果/)
 assert.equal(view.requesting.value,false)
})
test('同批次异常通知按编号区分，撤销后旧分派消息显示最新状态且打开原记录', async t => {
  const requests = []
  const item = {
    kind: 'INCIDENT', id: 'notice', sourceId: 'aabbccdd-0000-4000-8000-000000000001',
    title: '异常上报 · B', event: 'REASSIGNED', resolution: 'WITHDRAWN', status: 'CANCELLED',
  }
  const { view } = await setup({session: {
    field: async (path, method = 'GET') => { requests.push([path, method]); return item },
    destination: (kind, id) => kind + '/' + id,
  }})
  t.after(() => delete globalThis.uni)
  let target
  globalThis.uni.navigateTo = async ({ url }) => { target = url }
  assert.equal(view.noticeTitle(item), '异常上报 · B · AABBCCDD · 上报已撤销')
  assert.equal(view.noticeTitle({...item, event: 'CANCELLED'}), view.noticeTitle(item))
  assert.equal(view.noticeTitle({...item, sourceId: 'abcd1234', event: 'TRIAGE_WITHDRAW', resolution: null}),
    '异常上报 · B · ABCD1234 · 上报已撤销')
  assert.equal(view.noticeTitle({...item, kind: 'INSPECTION', event: 'CANCELLED'}), '异常上报 · B · 待办已取消')
  view.inspect(item, true)
  await flush()
  assert.deepEqual(requests, [['/notifications/notice', 'GET'], ['/notifications/notice/read', 'PUT']])
  assert.equal(target, 'INCIDENT/' + item.sourceId)
})
