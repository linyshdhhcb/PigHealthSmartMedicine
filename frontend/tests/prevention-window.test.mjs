import assert from 'node:assert/strict'
import test from 'node:test'
import { feedbackTimeError,progress,onDay } from '../src/features/medicine/prevention-window.ts'

test('防疫反馈使用当版派发时间、左闭右开时间窗和当前时刻', () => {
  const stamp = n => new Date(n).toISOString()
  const row = { revision: 2, windowStart: stamp(10), windowEnd: stamp(80),
    history: [{revision: 1, assignedAt: stamp(12)}, {revision: 2, assignedAt: stamp(30)}] }
  const check = (n, now = 70) => feedbackTimeError(row, new Date(n), now)
  assert.match(check(29), /派发时间/)
  assert.equal(check(30), '')
  assert.equal(check(70), '')
  assert.ok(check(71))
  assert.ok(check(80, 90))
  assert.ok(check(NaN))
  row.history = []
  assert.ok(check(9))
  assert.equal(check(10), '')
})

test('window intersection includes overnight work but excludes a midnight boundary',()=>{
 const row={windowStart:'2026-10-01T23:00:00',windowEnd:'2026-10-03T00:00:00'}
 assert.equal(onDay(row,new Date(2026,9,1)),true)
 assert.equal(onDay(row,new Date(2026,9,2)),true)
 assert.equal(onDay(row,new Date(2026,9,3)),false)
})
test('only confirmed targets enter the head-event denominator',()=>{
 const row={targetCount:10,completed:2,blocked:'MISSED',status:'HOLD'}
 assert.deepEqual(progress([row,{...row,status:'DRAFT'},{...row,status:'CANCELLED'}]),
 {total:10,completed:2,percent:'20.0%',missed:1,missingCount:8})
 assert.equal(progress([]).percent,'暂无')
 assert.equal(progress([{...row,completed:0}]).percent,'0.0%')
})
