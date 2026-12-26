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
