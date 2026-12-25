import test from 'node:test'
import assert from 'node:assert/strict'
import { collectLots, matchesLot } from '../../shared/medicine-lots.ts'
const lines = [{ medicineRevisionId: 'a' }, { medicineRevisionId: 'b' }]
test('lot identity includes revision and keeps leading zeros', () => {
  assert.deepEqual(collectLots(lines, { a: ' 001，002 ', b: '001', old: 'X' }), [
    { medicineRevisionId: 'a', lotNo: '001' },
    { medicineRevisionId: 'a', lotNo: '002' },
    { medicineRevisionId: 'b', lotNo: '001' },
  ])
  assert.deepEqual(collectLots(lines, {}), [])
})
test('invalid lots fail before queuing', () => {
  for (const a of ['a, a', 'x'.repeat(81), 'a\tb', Array.from({ length: 101 }, (_, i) => i).join(',')])
    assert.throws(() => collectLots(lines, { a }))
})
test('批号精确匹配实际执行，旧记录保留但不推断批号', () => {
  const history = JSON.stringify([
    { action: 'RELEASE' },
    { action: 'EXECUTE', lots: [{ lotNo: 'QA-001' }] },
  ])
  assert.equal(matchesLot(history, ' QA-001 '), true)
  for (const query of ['qa-001', '001', 'QA-00']) assert.equal(matchesLot(history, query), false)
  assert.equal(matchesLot(null, ''), true)
  assert.equal(matchesLot('[{"action":"EXECUTE"}]', 'QA-001'), false)
})
