import test from 'node:test'
import assert from 'node:assert/strict'
import { compareRecords, valuesForSave } from '../src/utils/records.js'

test('改检查日期时仅重算非报告区间，保留零和限定符', () => {
  const values = [{ valueDecimal: 0, refSource: 'rule', refMin: 1 },
    { valueText: '<0.04', refSource: 'report', refMin: 2 }, {}]
  const saved = valuesForSave(values, true)
  assert.equal(saved.length, 2)
  assert.equal(saved[0].refMin, null)
  assert.equal(saved[1].refMin, 2)
  assert.equal(valuesForSave(values, false)[0].refMin, 1)
})

test('对比保留缺项、新增、单位差异和小数精度', () => {
  const row = (indicatorId, valueDecimal, unit = 'A') => ({ indicatorId, valueDecimal, unit })
  const result = compareRecords({ values: [row(1, 0.2), row(2, 1), row(3, 1)] },
    { values: [row(1, 0.3), row(2, 2, 'B'), row(4, 1)] })
  assert.deepEqual(result.map(r => r.label), ['+0.1', '单位不同', '新增', '本次未查'])
})
