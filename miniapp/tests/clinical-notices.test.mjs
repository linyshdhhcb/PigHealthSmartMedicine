import { test } from 'node:test'
import assert from 'node:assert/strict'
import { clinicalEvent } from '../../shared/clinical-notices.ts'

test('病例通知区分失效、答复和执行进度，隐藏事件编号', () => {
  assert.equal(clinicalEvent('CONSULT_ENDED_private'), '会诊未收到意见，邀请已失效，请按需重新邀请')
  assert.equal(clinicalEvent('OPINION_private'), '已收到会诊意见')
  assert.equal(clinicalEvent('CARE_COMPLETE_private'), '执行完成')
  assert.equal(clinicalEvent('CREATED'), undefined)
  assert.equal(clinicalEvent(), undefined)
})
