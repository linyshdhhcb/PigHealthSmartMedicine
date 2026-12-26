import test from 'node:test'
import assert from 'node:assert/strict'
import { eligible, assignBatch } from '../src/features/knowledge/components/review-batch.ts'

const rows = ['a','b','c'].map(revisionId => ({
  revisionId, revisionVersion: 3, title: revisionId, revision: 1,
  state: 'SUCCEEDED', status: 'PENDING_REVIEW',
}))

test('only reviewers eligible on every revision remain',async () => {
  const read = async id => [{id,login:id},{id:'vet',login:'Vet'}]
  assert.deepEqual(await eligible(rows,read,()=>true),[{id:'vet',login:'Vet'}])
  assert.deepEqual(await eligible([...rows,{...rows[0],status:'IN_REVIEW'}],read,()=>true),[])
  assert.deepEqual(await eligible(rows,read,()=>false),[])
})

test('skip changed version and report denied assignment without replay',async () => {
  const live = rows.map(r=>r.revisionId === 'b'? {...r,revisionVersion:4}:r)
  const sent=[]
  const report = await assignBatch(rows,()=>live,async r=>{
    sent.push(r.revisionId)
    if (r.revisionId==='a') throw Error('denied')
  },String)
  assert.deepEqual(sent,['a','c'])
  assert.match(report[0],/denied/)
  assert.match(report[1],/已跳过/)
  assert.match(report[2],/已指派/)
})

test('context change stops subsequent requests',async () => {
  let active=true
  const sent=[]
  await assignBatch(rows,()=>active?rows:undefined,async r=>{
    active=false
    sent.push(r.revisionId)
  },String)
  assert.deepEqual(sent,['a'])
})

test('expired files require a dedicated renewal review', async () => {
  let calls = 0
  const expired = [{...rows[0],expired:true}]
  assert.deepEqual(await eligible(expired, async () => { calls++;return [] }, () => true), [])
  assert.equal(calls,0)
  await assignBatch([rows[0]], () => expired, async () => { calls++ }, String)
  assert.equal(calls,0)
})
