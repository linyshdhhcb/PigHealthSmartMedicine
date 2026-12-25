import test from 'node:test'
import assert from 'node:assert/strict'
import { validateMessageInput, messageDismissal } from '../src/shared/components/overlay/message-options.ts'

test('textarea prompt retains nonblank, 240 character business validation and message', () => {
  const options = { inputValidator: value => !!value.trim() && value.length <= 240 || '请输入 1–240 字原因' }
  assert.equal(validateMessageInput('  ', options), '请输入 1–240 字原因')
  assert.equal(validateMessageInput('中'.repeat(241), options), '请输入 1–240 字原因')
  assert.equal(validateMessageInput('中'.repeat(240), options), '')
})
test('regexp prompt retains 200 character validation and rejects blank', () => {
  const options = {inputPattern: /^.{1,200}$/, inputErrorMessage:'请填写 1 到 200 字'}
  assert.equal(validateMessageInput('',options), options.inputErrorMessage)
  assert.equal(validateMessageInput('a'.repeat(201),options), options.inputErrorMessage)
  assert.equal(validateMessageInput('a'.repeat(200),options),'')
})
test('reusable validation is deterministic for stateful patterns', () => {
  const options = {inputPattern:/^a$/g}
  assert.equal(validateMessageInput('a',options),'')
  assert.equal(validateMessageInput('a',options),'')
  assert.equal(options.inputPattern.lastIndex,0)
})
test('confirmation dismissals retain Element Plus cancel/close contract', () => {
  assert.equal(messageDismissal(true,{}),'cancel')
  assert.equal(messageDismissal(false,{}),'cancel')
  assert.equal(messageDismissal(true,{distinguishCancelAndClose:true}),'cancel')
  assert.equal(messageDismissal(false,{distinguishCancelAndClose:true}),'close')
})
