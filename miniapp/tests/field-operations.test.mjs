import { test } from 'node:test'
import assert from 'node:assert/strict'
import { ref } from 'vue'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
import * as outbox from '../src/core/outbox.ts'

const id = '11111111-1111-4111-8111-111111111111'
const place = { penId: 'p', houseId: 'h', batchId: 'b', version: 2, count: 8, label: '测试栏' }
const owner = { account: 'a', farm: 'f' }
function store() {
  const slots = new Map()
  return outbox.outbox({
    set: (k, v) => slots.set(k, v), get: k => slots.get(k), remove: k => slots.delete(k), keys: () => [...slots.keys()],
  })
}
async function setup(t, name = 'work') {
  const box = store()
  const mocks = {
    task: { ...place, id, rowVersion: 2, login: 'worker', status: 'STARTED', checklist: '["饮水","行为"]' },
    field: async path => path === '/inspection-tasks' ? [mocks.task] : [],
    api: async () => ({items:[]}), complete: t.mock.fn(),
  }
  const scope = ref('current'), farm = ref({id:'f'})
  globalThis.uni = {showModal:async () => ({confirm:true}), showToast(){}}
  const {page, hooks} = await compilePage(name, {
    '../../core/session': {
      farm, scope, box, describe:e=>e.message,
      me: ref({user:{id:'a',login:'worker'}}), profile:ref(), worker:ref(true), vet:ref(false), canReport:ref(true),
      field: (...args) => mocks.field(...args), api: (...args)=>mocks.api(...args),
      refresh: async()=>{}, loadProfile: async()=>{},
    },
    '../../core/field': {owner:()=>owner, positions:async()=>[place], draftList:()=>box.list(owner),
      previewDraft:async d=>box.list(owner).find(s=>s.key===d.key),
      onlineDecision:(...args)=>mocks.complete(...args)},
    '../../core/outbox':outbox,
  })
  t.after(()=>{hooks.unload?.();delete globalThis.uni})
  return {view:page.setup({}, {expose(){}}), mocks, scope, hooks, box, farm}
}
test('巡检多条异常按原观察时间保存，每条附件与发现时间独立，校验整单及条数', async t=>{
  const {view:v,mocks,box}=await setup(t)
  await v.edit('填写巡检',mocks.task)
  v.setClock('observation','date','2024-03-02')
  v.observed.value='5'
  v.answers.value=['ABNORMAL','NORMAL']
  v.currentIssue.value.desc='原始记录'
  v.currentIssue.value.number='1'
  v.currentIssue.value.files.push('file1')
  v.setClock('discovery','date','2024-03-01')
  v.addIssue()
  v.currentIssue.value.high=true
  v.currentIssue.value.unknown=true
  v.currentIssue.value.files.push('file2')
  v.setClock('discovery','date','2024-03-02')
  v.save(true)
  await flush()
  assert.match(v.error.value,/异常 2/)
  assert.equal(box.list(owner).length,0)
  v.desc.value='第二条'
  const body=v.make().payload
  assert.notEqual(body.observedAt,body.incidents[0].occurredAt)
  assert.deepEqual(body.incidents.map(i=>[i.description,i.priority,i.affectedCount,i.attachmentIds]),
    [['原始记录','NORMAL',1,['file1']],['第二条','HIGH',null,['file2']]])
  v.save(false)
  await flush()
  const [d]=box.list(owner)
  assert.deepEqual(d.payload.incidents,body.incidents)
  v.continueEditing(d)
  await flush()
  assert.deepEqual(v.make().payload.incidents,body.incidents)
  for(let i=2;i<10;i++){
    v.addIssue()
    v.desc.value='独立记录'
    v.number.value='1'
  }
  v.addIssue()
  assert.equal(v.make().payload.incidents.length,10)
  v.currentIssue.value.time=new Date(Date.now()+360000).toISOString()
  assert.throws(()=>v.make(),/不能晚于/)
})
test('未完成的现场草稿不能补传，重新编辑后仅保存一次，待确认内容锁定', async t=>{
  const {view:v,box}=await setup(t)
  await v.edit('临时上报')
  v.desc.value='输入中'
  v.save(false)
  await flush()
  const [d]=box.list(owner)
  assert.equal(d.kind,'working')
  const send=t.mock.fn()
  await assert.rejects(box.submit(owner,d.key,send,async()=>{},()=>true),/INVALID_DRAFT/)
  assert.equal(send.mock.callCount(),0)
  v.continueEditing(d)
  await flush()
  assert.equal(v.desc.value,'输入中')
  v.number.value='2'
  v.choose({detail:{value:0}})
  v.save(false)
  await flush()
  const updated=box.list(owner)
  assert.equal(updated.length,1)
  assert.equal(updated[0].kind,'health')
  await assert.rejects(box.submit(owner,d.key,async()=>{throw Error('unknown')},async()=>{},()=>true))
  assert.equal(v.editable(box.list(owner)[0]),false)
  assert.throws(()=>box.save(d),/FROZEN/)
})
test('返回只在改动后提示，允许留下或放弃',async t=>{
  const {view:v}=await setup(t)
  let leave=false
  uni.showModal=t.mock.fn(async()=>({confirm:leave}))
  await v.edit('临时上报')
  v.back()
  await flush()
  assert.equal(uni.showModal.mock.callCount(),0)
  await v.edit('临时上报')
  v.desc.value='输入中'
  v.back()
  await flush()
  assert.equal(v.desc.value,'输入中')
  leave=true
  v.back()
  await flush()
  assert.equal(v.form.value,'')
})
test('已完成巡检按任务关联原始观察、多个异常和更正，不使用其他任务的记录',async t=>{
  const {view:v,mocks}=await setup(t)
  v.mode.value=1
  const task={...mocks.task,status:'DONE'}
  mocks.field=async()=>[{taskId:'other'},{taskId:id,observedCount:6,checklist:task.checklist,
    answers:'["NORMAL","ABNORMAL"]',incidents:'[{"id":"a"},{"id":"b"}]',corrections:'[{"changes":"更正"}]'}]
  await v.loadDetail(task)
  assert.equal(v.history.value.links.length,2)
  assert.equal(v.history.value.checks[1].answer,'ABNORMAL')
  assert.equal(v.history.value.edits[0].changes,'更正')
  mocks.field=async()=>[]
  await assert.rejects(v.loadDetail(task),/不可用/)
  assert.equal(v.history.value,undefined)
})
test('待办续页显示第九条，切换过滤清空旧游标，切场丢弃迟到结果', async t=>{
  const {view:v,mocks,scope}=await setup(t,'index')
  const pending=Promise.withResolvers()
  mocks.field=async path=>{
    if(path.includes('OVERDUE')) return pending.promise
    if(path.includes('cursor=')) return {items:[{id:'7'},{id:'8'}]}
    return {items:Array.from({length:8},(_,i)=>({id:String(i)})),nextCursor:'n'}
  }
  await v.load()
  await v.workPage(v.taskCursor.value)
  assert.equal(v.tasks.value.length,9)
  v.filterWork(1)
  assert.equal(v.taskCursor.value,'')
  scope.value='changed'
  pending.resolve({items:[{id:'old'}]})
  await flush()
  assert.equal(v.tasks.value.length,0)
})
test('只有本人开放日常事务能按版本办结，确认时切场或改派均不办理',async t=>{
  const {view:v,mocks,scope}=await setup(t,'index')
  const task={id,workId:id,login:'worker',status:'OPEN',kind:'DUTY',rowVersion:9,title:'记录'}
  mocks.field=async path=>path.includes('?') ? {items:[]} : task
  await v.inspect(task)
  v.dutyResult.value='已处理'
  v.completeDuty()
  await flush()
  assert.deepEqual(mocks.complete.mock.calls[0].arguments,['current','/work-items/'+id+'/complete',9,'已处理'])
  for(const change of [{login:'other'},{status:'DONE'},{kind:'CASE'}]){
    v.duty.value={...task,...change}
    assert.equal(v.canFinish.value,false)
  }
  await v.inspect(task)
  v.dutyResult.value='已处理'
  uni.showModal=async()=>{scope.value='another';return {confirm:true}}
  v.completeDuty()
  await flush()
  assert.equal(mocks.complete.mock.callCount(),1)
})
test('日常事务结果未知只查询回执，不重复办结',async()=>{
  const box=store()
  await assert.rejects(box.online(owner,'/work-items/'+id+'/complete',9,{reason:'结果'},async()=>{throw Error()},()=>true),/DECISION_UNCERTAIN/)
  const [d]=box.list(owner)
  assert.deepEqual(d.payload,{})
  await box.submit(owner,d.key,async(path,method)=>{
    assert.equal(path,'/command-receipts/'+d.key)
    assert.equal(method,'GET')
    return {id}
  },async()=>assert.fail(),()=>true)
  assert.equal(box.list(owner).length,0)
})
test('未入场只看本人邀请，过滤交接与他人消息',async t=>{
  const {view:v,mocks,farm}=await setup(t,'index')
  farm.value=undefined
  mocks.api=async path=>path.startsWith('/me/work-items') ? {items:[
    {kind:'HANDOVER',login:'worker'},{kind:'INVITATION',login:'other'},{kind:'INVITATION',login:'worker',resolution:'DECLINED'},
  ]} : {}
  await v.load()
  assert.equal(v.invitations.value.length,1)
  assert.equal(v.invitations.value[0].resolution,'DECLINED')
})
