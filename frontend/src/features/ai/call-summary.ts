type Sample = { durationMs: number; inputChars: number; outcome: string; operation: string }

export function summarizeCalls(samples: Sample[]) {
  const operations = new Map<string,Sample[]>()
  for (const sample of samples) {
    if (!operations.has(sample.operation)) operations.set(sample.operation, [])
    operations.get(sample.operation)!.push(sample)
  }
  return Array.from(operations, ([operation, rows]) => {
    const durations = rows.map(row => row.durationMs).sort((a,b) => a-b)
    const successes = rows.filter(row => row.outcome === 'OK').length
    return {
      operation, count: rows.length, failures: rows.length - successes,
      successRate: (100 * successes / rows.length).toFixed(1),
      p95: durations[Math.ceil(rows.length * 0.95) - 1],
      inputChars: rows.reduce((sum,row) => sum + row.inputChars, 0),
    }
  })
}

// Preserve all twelve decimal places returned by PostgreSQL without rounding to cents.
export function pricedSubtotal(samples: { costCny?: string | null }[]) {
  const unit = 10n ** 12n
  let total = 0n, priced = 0
  for (const {costCny} of samples) {
    if (typeof costCny !== 'string' || !/^\d{1,20}(\.\d{1,12})?$/.test(costCny)) continue
    const [whole, fraction = ''] = costCny.split('.')
    total += BigInt(whole) * unit + BigInt(fraction.padEnd(12,'0'))
    priced++
  }
  const decimal = (total % unit).toString().padStart(12,'0').replace(/0+$/,'')
  const amount = (total / unit).toString() + (decimal ? '.' + decimal : '')
  return {priced, unknown:samples.length-priced, amount:priced ? amount : null}
}
