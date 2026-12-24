import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
const { page, hooks, mock } = await compilePage('assistant')
for (const task of ['source', 'detail', 'ask', 'create'])
  test('ignore late ' + task + ' after hiding and returning', async () => {
    const state = page.setup({}, { expose() {} })
    const pending = Promise.withResolvers()
    const calls = []
    mock.request = (path) => {
      calls.push(path)
      return pending.promise
    }
    state.thread.value = { id: 'old' }
    state.question.value = 'old question'
    state.title.value = 'old title'
    if (task === 'source') state.source('old', 'D1')
    if (task === 'detail') state.detail({ id: 'old' })
    if (task === 'ask') state.ask()
    if (task === 'create') state.create(false)
    assert.equal(calls.length, 1)
    hooks.hide()
    mock.request = async (path) => {
      calls.push(path)
      return []
    }
    hooks.show()
    await flush()
    state.question.value = 'new question'
    state.title.value = 'new title'
    const count = calls.length
    pending.resolve(task === 'create' ? 'old' : { body: 'previously visible' })
    await flush()
    assert.equal(state.reference.value, undefined)
    assert.equal(state.entry.value, undefined)
    assert.equal(state.question.value, 'new question')
    assert.equal(state.title.value, 'new title')
    assert.equal(calls.length, count)
    hooks.unload()
  })
