export type Candidate = { id: string; login: string }
export type Revision = {
  revisionId: string
  revisionVersion: number
  status: string
  state: string
  expired?: boolean
  title: string
  revision: number
}

export function pending(row: Revision) {
  return !row.expired && row.state === 'SUCCEEDED' && row.status === 'PENDING_REVIEW'
}

export async function eligible(
  rows: Revision[], read: (id: string) => Promise<Candidate[]>, current: () => boolean,
) {
  let people: Candidate[] = []
  for (const [index,row] of rows.entries()) {
    if (!pending(row) || !current()) return []
    const allowed = await read(row.revisionId)
    people = index ? people.filter(p => allowed.some(a => a.id === p.id)) : allowed
    if (!people.length) break
  }
  return current() ? people : []
}

export async function assignBatch(
  snapshot: Revision[], current: () => Revision[] | undefined,
  submit: (row: Revision) => Promise<unknown>, describe: (error: unknown) => string,
) {
  const results: string[] = []
  for (const row of snapshot) {
    const live = current()
    if (!live) break
    const latest = live.find(r => r.revisionId === row.revisionId)
    const name = row.title + ' · V' + row.revision
    if (!latest || !pending(latest) || latest.revisionVersion !== row.revisionVersion) {
      results.push(name + ' · 已跳过，请刷新核对版本')
      continue
    }
    try {
      await submit(row)
      results.push(name + ' · 已指派')
    } catch (error) {
      results.push(name + ' · 未确认成功，请核对详情 · ' + describe(error))
    }
  }
  return results
}
