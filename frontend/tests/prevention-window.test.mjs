import assert from 'node:assert/strict'
import test from 'node:test'
import { progress,onDay } from '../src/features/medicine/prevention-window.ts'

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
