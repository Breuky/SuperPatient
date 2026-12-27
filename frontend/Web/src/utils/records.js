export function valuesForSave(valueMap, changedDay) {
  return Object.values(valueMap)
    .filter(v => v && (v.valueDecimal != null || v.valueText))
    .map(v => changedDay && v.refSource && v.refSource !== 'report'
      ? { ...v, refMin: null, refMax: null, refText: null } : v)
}

export function compareRecords(previous, current) {
  const before = new Map(previous.values.map(v => [v.indicatorId, v]))
  const after = new Map(current.values.map(v => [v.indicatorId, v]))
  return [...new Set([...after.keys(), ...before.keys()])].map(id => {
    const a = before.get(id)
    const b = after.get(id)
    const comparable = a?.valueDecimal != null && b?.valueDecimal != null && a.unit === b.unit
    const delta = comparable ? Number((b.valueDecimal - a.valueDecimal).toFixed(4)) : null
    const label = !a ? '新增' : !b ? '本次未查' : comparable
      ? (delta > 0 ? '+' : '') + delta : (a.unit !== b.unit ? '单位不同' : a.valueText === b.valueText && a.valueDecimal === b.valueDecimal ? '相同' : '结果不同')
    const render = v => v ? [v.valueText ?? v.valueDecimal, v.unit].filter(x => x != null).join(' ') : '—'
    return { id, name: (b || a).indicatorName, before: render(a), after: render(b), label, delta }
  })
}
