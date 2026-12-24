import { test } from 'node:test'
import assert from 'node:assert/strict'
import { outbox, RequestError } from '../src/core/outbox.ts'
const owner = { account: 'A', farm: 'F' }
function setup() {
  const data = new Map()
  let time = 0
  const box = outbox(
    {
      get: (k) => data.get(k),
      set: (k, v) => data.set(k, v),
      remove: (k) => data.delete(k),
      keys: () => [...data.keys()],
    },
    () => time,
  )
  const draft = {
    ...owner,
    saved: 0,
    key: 'key',
    title: '测试',
    state: 'draft',
    kind: 'health',
    payload: { clientEventId: 'key' },
    path: '/incidents',
  }
  box.save(draft)
  const submit = (send, validate = async () => {}) => box.submit(owner, 'key', send, validate, () => true)
  return { box, draft, submit, advance: () => (time += 86400000) }
}
test('隔离账号和猪场，到期清理', () => {
  const { box, advance } = setup()
  assert.equal(box.list({ ...owner, farm: 'B' }).length, 0)
  assert.equal(box.list({ ...owner, account: 'B' }).length, 0)
  advance()
  assert.equal(box.list(owner).length, 0)
})
test('断网不会标记成功，已收回执不重复写入', async () => {
  const { box, submit, draft } = setup()
  await assert.rejects(
    submit(async () => {
      throw Error('offline')
    }),
  )
  assert.equal(box.list(owner)[0].state, 'uncertain')
  assert.throws(() => box.save(draft))
  const seen = await submit(async (path, method) => {
    assert.equal(method, 'GET')
    assert.equal(path, '/submissions/key')
    return { id: 'confirmed' }
  })
  assert.equal(seen.id, 'confirmed')
  assert.equal(box.list(owner).length, 0)
})
test('服务端无回执才沿用原编号和原正文，双击只发送一次', async () => {
  const { submit, box } = setup()
  await assert.rejects(
    submit(async () => {
      throw Error('lost')
    }),
  )
  let writes = 0
  async function send(path, method, body, version, id) {
    if (method === 'GET') throw new RequestError(404, 'NOT_FOUND')
    writes++
    assert.equal(id, 'key')
    assert.equal(body.clientEventId, id)
    return { id: 'saved' }
  }
  const outcomes = await Promise.allSettled([submit(send), submit(send)])
  assert.equal(writes, 1)
  assert.equal(outcomes.filter((t) => t.status === 'fulfilled').length, 1)
  assert.equal(box.list(owner).length, 0)
})
test('版本冲突不写入，撤权后清理', async () => {
  const { submit, box } = setup()
  let writes = 0
  async function send(path, method) {
    if (method === 'GET') throw new RequestError(404, 'unknown')
    writes++
  }
  await assert.rejects(
    submit(send, async () => {
      throw new RequestError(412, 'changed')
    }),
  )
  assert.equal(box.list(owner)[0].state, 'conflict')
  await assert.rejects(
    submit(send, async () => {
      throw new RequestError(403, 'denied')
    }),
  )
  assert.equal(writes, 0)
  assert.equal(box.list(owner).length, 0)
})
test('退出登录不恢复在途草稿', async () => {
  const { submit, box } = setup()
  await assert.rejects(
    submit(async () => {
      box.clear('A')
      throw Error('lost')
    }),
  )
  assert.equal(box.list(owner).length, 0)
})
