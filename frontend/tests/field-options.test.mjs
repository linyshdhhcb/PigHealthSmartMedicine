import test from 'node:test'
import assert from 'node:assert/strict'
import { fieldOptions } from '../src/features/health/field-options.ts'

function harness(manager = true) {
  const directory = {
    houses: [{ id: 'H', name: '一舍' }],
    pens: [{ id: 'P', houseId: 'H', name: '东栏' }],
    balances: [
      { batchId: 'A', penId: 'P', code: 'QY-A', count: 17 },
      { batchId: 'B', penId: 'P', code: 'QY-B', count: 0 },
    ],
  }
  const calls = []
  const s = {
    base: '/farms/F', manager, farm: { id: 'F' },
    async api(path) {
      calls.push(path)
      if (path === '/farms/F/directory') return directory
      if (path === '/farms/F/duty-candidates') return [{ memberId: 'W' }]
      throw Error('unexpected path')
    },
  }
  return { s, calls, directory }
}

test('inspection, triage and reporting read only the options each command consumes', async () => {
  for (const [action, paths] of [
    ['新建计划', ['directory', 'duty-candidates']], ['调整计划', ['directory', 'duty-candidates']],
    ['临时上报', ['directory']], ['重新分派', ['duty-candidates']], ['安排值班', ['duty-candidates']],
    ['分派兽医', ['duty-candidates']], ['改派补充', ['duty-candidates']],
    ['开始巡检', []], ['填写巡检', []], ['接诊', []], ['补充材料', []], ['撤销上报', []],
  ]) {
    const { s, calls } = harness()
    const options = await fieldOptions(s, action)
    assert.deepEqual(calls, paths.map(p => s.base + '/' + p), action)
    assert.deepEqual(options.candidates, paths.includes('duty-candidates') ? [{ memberId: 'W' }] : [])
    assert.deepEqual(options.positions, paths.includes('directory') ? [
      { penId: 'P', houseId: 'H', batchId: 'A', count: 17, label: '一舍 · 东栏 · QY-A · 17 头' },
    ] : [])
  }
})

test('missing scope and non-managers never start assignment requests', async () => {
  const { s, calls } = harness(false)
  for (const action of ['分派兽医', '安排值班', '重新分派', '改派补充', '新建计划', '调整计划'])
    await assert.rejects(fieldOptions(s, action), /权限/)
  await assert.rejects(fieldOptions({ ...s, farm: undefined }, '临时上报'), /权限/)
  assert.deepEqual(calls, [])
  assert.equal((await fieldOptions(s, '临时上报')).positions.length, 1)
  assert.deepEqual(calls, ['/farms/F/directory'])
})

test('reopening an editor does not reuse stale positions or silently accept missing parents', async () => {
  const { s, directory } = harness()
  assert.equal((await fieldOptions(s, '临时上报')).positions[0].count, 17)
  directory.balances[0].count = 8
  assert.equal((await fieldOptions(s, '临时上报')).positions[0].count, 8)
  directory.houses = []
  await assert.rejects(fieldOptions(s, '临时上报'), /不一致/)
  s.api = async () => { throw Error('FORBIDDEN') }
  await assert.rejects(fieldOptions(s, '新建计划'), /FORBIDDEN/)
})
