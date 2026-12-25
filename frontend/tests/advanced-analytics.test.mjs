import test from 'node:test'
import assert from 'node:assert/strict'
import {percent,duration,total,diseaseStates,groups} from '../src/features/reporting/analytics-model.ts'
test('zero population is unknown, genuine zero is zero',()=>{
  assert.equal(percent(0,0),'—')
  assert.equal(percent(0,4),'0.0%')
  assert.equal(percent(5,12),'41.7%')
  assert.equal(duration(null),'—')
  assert.equal(duration(0),'0.0 秒')
  assert.equal(duration(90),'1.5 分钟')
})
test('prevention target head counts and incident records remain separate',()=>{
  assert.equal(total([{incidentReported:2,preventionDue:12},{incidentReported:4,preventionDue:0}],'incidentReported'),6)
  assert.equal(total([{incidentReported:2,preventionDue:12},{incidentReported:4,preventionDue:0}],'preventionDue'),12)
  assert.equal(groups.prevention[0][1],'preventionDue')
  assert.equal(diseaseStates.STALE_CONFIRMATION,'确认依据已变更')
  assert.equal(diseaseStates.UNREGISTERED,'未登记')
})
