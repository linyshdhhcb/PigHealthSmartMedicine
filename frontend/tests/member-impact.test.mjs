import test from 'node:test'
import assert from 'node:assert/strict'
import { affectedWork } from '../src/layouts/components/member-impact.ts'

const pen = (penId, houseId='A') => ({penId, houseId, name: houseId+' · '+penId})
const work = (id, areas, kind='INSPECTION', role='WORKER') =>
  ({id,kind,role,areas:JSON.stringify(areas),dueAt:'2027-03-01T00:00:00Z'})
const grant = (area,role='WORKER') => ({area,role})
const list = [work('a',[pen('1')]), work('b',[pen('2')]), work('c',[pen('3','B')])]
const changed = (items, grants) => affectedWork(items,'调整授权',grants,null)

test('仅撤一栏，其他栏及重叠授权保持可办理',()=>{
  assert.deepEqual(changed(list,[grant('p2'),grant('hB')]).map(x=>x.id),['a'])
  assert.deepEqual(changed(list,[grant('hA'),grant('p2'),grant('hB')]),[])
  assert.deepEqual(changed(list,[grant('hA','VET'),grant(''),grant('p3')]).map(x=>x.id),['a','b'])
})
test('病例校验全部关联栏位，仅显示撤销区域',()=>{
  const items=[work('case',[pen('1'),pen('3','B')],'CASE','VET')]
  assert.equal(changed(items,[grant('hA','VET'),grant('hB')])[0].location,'B · 3')
  assert.deepEqual(changed(items,[grant('hA','VET'),grant('p3','VET')]),[])
})
test('绑定原授权的评审和会诊须重新授权，处方复核保留同岗同栏者',()=>{
  const items=['DOCUMENT_REVIEW','CATALOG_REVIEW','CONSULT','RX_REVIEW'].map(kind=>work(kind,[pen('1')],kind,'VET'))
  const affected=changed(items,[grant('hA','VET')])
  assert.equal(affected.length,3)
  assert.ok(affected.every(x=>x.reason.includes('须重新')))
  assert.equal(changed(items,[]).length,4)
})
test('暂停或退场影响全部，缩短授权只提示到期前无法覆盖的工作',()=>{
  const grants=[grant('hA'),grant('hB')]
  for(const action of ['退场','暂停']) assert.equal(affectedWork(list,action,grants,null).length,3)
  const end=new Date('2027-02-01T00:00:00Z')
  assert.equal(affectedWork(list,'调整授权',grants,end).length,3)
  assert.deepEqual(affectedWork(list,'调整授权',grants,end,end.toISOString()),[])
  assert.deepEqual(affectedWork(list,'调整授权',grants,new Date('2027-04-01T00:00:00Z')),[])
})
