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
    return {
      id: '11111111-1111-4111-8111-111111111111',
      clientEventId: 'key',
      submissionKind: 'INCIDENT',
    }
  })
  assert.equal(seen.id, '11111111-1111-4111-8111-111111111111')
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
    return {
      id: '11111111-1111-4111-8111-111111111111',
      clientEventId: 'key',
      submissionKind: 'INCIDENT',
    }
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
    if (method === 'GET') throw new RequestError(404, 'NOT_FOUND')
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
test('限制草稿路径和业务编号，不能转发任意命令', () => {
  const { box, draft } = setup()
  for (const path of [
    '/incidents/../settings',
    '/incidents?farm=x',
    '/cases/123/close',
    '/incidents/x/supplements',
  ])
    assert.throws(() => box.save({ ...draft, path }))
  assert.throws(() => box.save({ ...draft, payload: { clientEventId: 'other' } }))
})
test('补充材料使用命令回执，服务异常不能盲目重发', async () => {
  const { box, draft, submit } = setup()
  box.save({
    ...draft,
    kind: 'command',
    path: '/incidents/11111111-1111-4111-8111-111111111111/supplements',
    payload: { description: '现场补充' },
  })
  await assert.rejects(
    submit(async () => {
      throw Error('timeout')
    }),
  )
  await assert.rejects(
    submit(async (path, method) => {
      assert.equal(method, 'GET')
      assert.equal(path, '/command-receipts/key')
      throw new RequestError(503, 'unavailable')
    }),
    /unavailable/,
  )
  assert.equal(box.list(owner)[0].state, 'uncertain')
})
test('核验过程中超过保留期的草稿不得补写', async () => {
  const { box, submit, advance } = setup()
  let sent = false
  await assert.rejects(
    submit(
      async () => {
        sent = true
      },
      async () => {
        advance()
      },
    ),
    /DRAFT_EXPIRED/,
  )
  assert.equal(sent, false)
  assert.equal(box.list(owner).length, 0)
})
test('网关空响应和无效回执不清空草稿，后续有效回执才确认', async () => {
  const { box, submit } = setup()
  await assert.rejects(
    submit(async () => '<html>login</html>'),
    /INVALID_RECEIPT/,
  )
  for (const result of [null, {}, { id: 'bad' }, '11111111-1111-4111-8111-111111111111']) {
    await assert.rejects(
      submit(async (_, method) => {
        assert.equal(method, 'GET')
        return result
      }),
      /INVALID_RECEIPT/,
    )
    assert.equal(box.list(owner)[0].state, 'uncertain')
  }
  await submit(async () => ({
    id: '11111111-1111-4111-8111-111111111111',
    clientEventId: 'key',
    submissionKind: 'INCIDENT',
  }))
  assert.equal(box.list(owner).length, 0)
})
test('编号与正文冲突后不使用其他提交的回执', async () => {
  const { box, submit } = setup()
  await assert.rejects(
    submit(async () => {
      throw new RequestError(409, 'KEY_REUSED')
    }),
    /KEY_REUSED/,
  )
  assert.equal(box.list(owner)[0].state, 'reused')
  await assert.rejects(
    submit(async () => assert.fail('must not replay')),
    /KEY_REUSED/,
  )
  assert.equal(box.list(owner).length, 1)
})
for (const resource of ['prescriptions', 'prevention-targets']) {
  test(resource + ' 同版本仅一份本机反馈，响应和回执必须匹配原业务编号', async () => {
    const { box, draft, submit } = setup()
    box.discard(draft)
    const id = '11111111-1111-4111-8111-111111111111'
    const other = '22222222-2222-4222-8222-222222222222'
    const path = '/' + resource + '/' + id + '/'
    const action = resource === 'prescriptions' ? 'execute' : 'feedback'
    const entry = {
      ...draft,
      kind: 'command',
      path: path + action,
      version: 3,
      payload: { reason: 'test' },
    }
    box.save(entry)
    assert.throws(() => box.save({ ...entry, key: 'second' }), /PENDING_FEEDBACK/)
    if (action === 'execute')
      assert.throws(() => box.save({ ...entry, key: 'block', path: path + 'block' }), /PENDING_FEEDBACK/)
    await assert.rejects(
      submit(async () => other),
      /INVALID_RECEIPT/,
    )
    assert.equal(box.list(owner)[0].state, 'uncertain')
    await assert.rejects(
      submit(async (_, method) => {
        assert.equal(method, 'GET')
        return { id: other }
      }),
      /INVALID_RECEIPT/,
    )
    assert.equal(box.list(owner).length, 1)
    box.save({ ...entry, version: 4, key: 'next' })
    box.save({ ...entry, farm: 'other' })
    await submit(async (url, method) => {
      assert.equal(method, 'GET')
      assert.equal(url, '/command-receipts/key')
      return { id }
    })
    assert.deepEqual(
      box.list(owner).map((x) => x.key),
      ['next'],
    )
    assert.equal(box.list({ ...owner, farm: 'other' }).length, 1)
  })
}
test('查回执时网关返回普通 404，保留待确认记录且不重发', async () => {
  const { box, submit } = setup()
  await assert.rejects(
    submit(async () => {
      throw Error('offline')
    }),
  )
  let writes = 0
  await assert.rejects(
    submit(async (_, method) => {
      if (method === 'POST') writes++
      throw new RequestError(404, 'FAILED')
    }),
    /INVALID_RECEIPT/,
  )
  assert.equal(writes, 0)
  assert.equal(box.list(owner)[0].state, 'uncertain')
})
const incidentId = '00000000-0000-4000-8000-000000000015'
for (const action of ['claim', 'request-info', 'open-case', 'start'])
  test(action + ' 断线只查回执，未收到时不重放', async () => {
    const { box, draft } = setup()
    box.discard(draft)
    const path = (action === 'start' ? '/inspection-tasks/' : '/incidents/') + incidentId + '/' + action
    let key
    const active = () => true
    const post = () =>
      box.online(
        owner,
        path,
        3,
        { reason: 'private' },
        async (p, method, body, v, k) => {
          assert.equal(p, path)
          assert.equal(method, 'POST')
          assert.equal(v, 3)
          key = k
          throw Error('connection lost')
        },
        active,
      )
    await assert.rejects(post(), /DECISION_UNCERTAIN/)
    const [pending] = box.list(owner)
    assert.equal(pending.key, key)
    assert.equal(JSON.stringify(pending).includes('private'), false)
    await assert.rejects(post(), /PENDING_FEEDBACK/)
    const recover = (fn) =>
      box.submit(
        owner,
        key,
        async (p, method) => {
          assert.equal(p, '/command-receipts/' + key)
          assert.equal(method, 'GET')
          return fn()
        },
        async () => assert.fail('must not resubmit'),
        active,
      )
    await assert.rejects(
      recover(() => {
        throw new RequestError(404, 'NOT_FOUND')
      }),
      /RECEIPT_PENDING/,
    )
    await assert.rejects(
      recover(() => ({ id: incidentId.replace(/5$/, '6') })),
      /INVALID_RECEIPT/,
    )
    assert.deepEqual(box.list(owner), [pending])
    await recover(() => ({ id: incidentId }))
    assert.deepEqual(box.list(owner), [])
  })
test('明确拒绝与成功回包都清除临时编号，切场前拒绝发起', async () => {
  const { box, draft } = setup()
  box.discard(draft)
  const send = (f, active = true) =>
    box.online(owner, '/incidents/' + incidentId + '/claim', 1, {}, f, () => active)
  await assert.rejects(
    send(() => assert.fail(), false),
    /SCOPE_CHANGED/,
  )
  await assert.rejects(
    send(async () => {
      throw new RequestError(412, 'TRIAGE_CLAIMED')
    }),
    /TRIAGE_CLAIMED/,
  )
  assert.deepEqual(box.list(owner), [])
  await send(async () => incidentId)
  assert.deepEqual(box.list(owner), [])
})
test('无业务码的网关拒绝保留核对编号', async () => {
  const { box, draft } = setup()
  box.discard(draft)
  await assert.rejects(
    box.online(
      owner,
      '/incidents/' + incidentId + '/claim',
      1,
      {},
      async () => {
        throw new RequestError(404, 'FAILED')
      },
      () => true,
    ),
    /DECISION_UNCERTAIN/,
  )
  assert.equal(box.list(owner)[0].state, 'uncertain')
})
test('处置开始回执与该任务的 START 记录逐一核对', async () => {
  const { box, draft } = setup()
  box.discard(draft)
  const path = '/care-tasks/' + incidentId
  const record = incidentId.replace(/5$/, '9')
  let action = 'BLOCK'
  const relay = async (p, method) => {
    if (method === 'POST') return record
    if (p === path) return { id: incidentId, records: [{ action, id: record }] }
    return { id: record }
  }
  await assert.rejects(
    box.online(owner, path + '/start', 1, {}, relay, () => true),
    /DECISION_UNCERTAIN/,
  )
  const [pending] = box.list(owner)
  const recover = () =>
    box.submit(
      owner,
      pending.key,
      relay,
      async () => assert.fail(),
      () => true,
    )
  await assert.rejects(recover(), /INVALID_RECEIPT/)
  action = 'START'
  assert.deepEqual(await recover(), { id: record })
  assert.deepEqual(box.list(owner), [])
  const verified = await box.online(owner, path + '/start', 2, {}, relay, () => true)
  assert.equal(verified.id, incidentId)
})
for (const kind of ['receipt', 'command']) {
  test(kind + ' 在核对处置记录期间切场，保留原场编号且不向新场交付结果', async () => {
    const { box, draft } = setup()
    const task = '/care-tasks/' + incidentId
    const record = incidentId.replace(/5$/, '9')
    const action = kind === 'receipt' ? 'START' : 'BLOCK'
    let active = true, posts = 0, verifiedTask = false
    box.discard(draft)
    const send = async (path, method) => {
      if (method === 'POST') {
        posts++
        return record
      }
      if (path === task) {
        if (!verifiedTask) active = false
        verifiedTask = true
        return { id: incidentId, records: [{ id: record, action }] }
      }
      assert.equal(method, 'GET')
      assert.equal(path, '/command-receipts/' + box.list(owner)[0].key)
      return { id: record }
    }
    const isActive = () => active
    if (kind === 'receipt') {
      await assert.rejects(box.online(owner, task + '/start', 2, {}, send, isActive), /DECISION_UNCERTAIN/)
    } else {
      box.save({ ...draft, kind, version: 2, path: task + '/block' })
      await assert.rejects(box.submit(owner, draft.key, send, async () => {}, isActive), /SCOPE_CHANGED/)
    }
    const [pending] = box.list(owner)
    assert.equal(pending.state, 'uncertain')
    assert.deepEqual(box.list({ ...owner, farm: 'G' }), [])
    active = true
    await box.submit(owner, pending.key, send, async () => assert.fail(), isActive)
    assert.equal(posts, 1)
    assert.deepEqual(box.list(owner), [])
  })
}
test('巡检嵌套照片过期只换指定图片，保留现场记录并以新编号查回执', async () => {
  const { box, draft, submit } = setup()
  const [expired, keep, next] = [1, 2, 3].map((i) => '11111111-1111-4111-8111-11111111111' + i)
  const report = { description: '记录', attachmentIds: [keep, expired] }
  box.save({
    ...draft,
    path: '/inspection-tasks/' + keep + '/submit',
    payload: { ...draft.payload, observedAt: '原时间', incidents: [{}, report] },
  })
  await assert.rejects(
    submit(async () => {
      throw new RequestError(410, 'UPLOAD_EXPIRED', undefined, expired)
    }),
    /UPLOAD_EXPIRED/,
  )
  const old = box.list(owner)[0]
  assert.equal(old.state, 'photoExpired')
  await assert.rejects(
    submit(() => assert.fail()),
    /UPLOAD_EXPIRED/,
  )
  const changed = box.replacePhoto(old, next)
  assert.equal(changed.saved, old.saved)
  assert.throws(() => box.replacePhoto(old, next))
  assert.throws(() => box.save(draft))
  box.discard(old)
  assert.ok(changed.retryKey && changed.retryKey !== draft.key)
  await assert.rejects(
    submit(async (path, method, body, v, key) => {
      assert.equal(key, changed.retryKey)
      assert.deepEqual(body, {
        clientEventId: key,
        observedAt: '原时间',
        incidents: [{}, { ...report, attachmentIds: [keep, next] }],
      })
      throw Error('offline')
    }),
    /offline/,
  )
  await submit(async (path, method) => {
    assert.equal(method, 'GET')
    assert.equal(path, '/submissions/' + changed.retryKey)
    return {
      id: keep,
      clientEventId: changed.retryKey,
      submissionKind: 'INSPECTION',
      taskId: keep,
      incidentIds: [expired, next],
    }
  })
  assert.equal(box.list(owner).length, 0)
})
test('处置反馈按原任务和动作核对回执，缺少任务详情不得重发', async () => {
  for (const action of ['COMPLETE', 'PARTIAL', 'BLOCK', 'LATE']) {
    const { box, draft, submit } = setup()
    const task = '/care-tasks/' + incidentId
    const record = incidentId.replace(/5$/, '9')
    const path = task + ({ LATE: '/late-feedback', BLOCK: '/block' }[action] ?? '/executions')
    const d = {
      ...draft,
      version: 2,
      kind: 'command',
      path,
      payload: { complete: action === 'COMPLETE' },
    }
    box.save(d)
    if (action !== 'LATE') {
      assert.throws(() => box.save({ ...d, key: 'other', path: task + '/block' }), /PENDING_FEEDBACK/)
      await assert.rejects(
        box.online(
          owner,
          task + '/start',
          2,
          {},
          () => assert.fail(),
          () => true,
        ),
        /PENDING_FEEDBACK/,
      )
    }
    let posts = 0,
      detail
    const send = async (p, method) => {
      if (method === 'POST') {
        posts++
        return record
      }
      if (p === task) {
        if (!detail) throw new RequestError(404, 'NOT_FOUND')
        return detail
      }
      assert.equal(p, '/command-receipts/key')
      return { id: record }
    }
    await assert.rejects(submit(send), /INVALID_RECEIPT/)
    await assert.rejects(submit(send), /INVALID_RECEIPT/)
    detail = { id: incidentId, records: [{ id: record, action: 'START' }] }
    await assert.rejects(submit(send), /INVALID_RECEIPT/)
    detail.records[0].action = action
    assert.deepEqual(await submit(send), { id: record })
    assert.equal(posts, 1)
    assert.equal(box.list(owner).length, 0)
  }
})
test('巡检回执核对提交编号、原任务及关联异常集合，回执错配时只读', async () => {
  const { box, draft, submit } = setup()
  const task = incidentId,
    ids = ['11111111-1111-4111-8111-111111111111', '22222222-2222-4222-8222-222222222222']
  box.save({
    ...draft,
    path: '/inspection-tasks/' + task + '/submit',
    payload: { ...draft.payload, incidents: [{}, {}] },
  })
  const receipt = {
    id: '33333333-3333-4333-8333-333333333333',
    taskId: task,
    clientEventId: 'key',
    submissionKind: 'INSPECTION',
    incidentIds: ids,
  }
  let posts = 0
  for (const invalid of [
    { clientEventId: 'other' },
    { submissionKind: 'INCIDENT' },
    { taskId: ids[1] },
    { incidentIds: [ids[0]] },
    { incidentIds: [ids[0], ids[0]] },
    { incidentIds: ['bad', ids[1]] },
    { incidentIds: undefined },
  ]) {
    await assert.rejects(
      submit(async (_, method) => {
        if (method === 'POST') posts++
        return { ...receipt, ...invalid }
      }),
      /INVALID_RECEIPT/,
    )
    assert.equal(box.list(owner)[0].state, 'uncertain')
  }
  await submit(async (_, method) => {
    assert.equal(method, 'GET')
    return receipt
  })
  assert.equal(posts, 1)
  assert.equal(box.list(owner).length, 0)
})
