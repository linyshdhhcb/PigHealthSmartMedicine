import test from 'node:test'
import assert from 'node:assert/strict'
import { collectLots } from '../../shared/medicine-lots.ts'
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
