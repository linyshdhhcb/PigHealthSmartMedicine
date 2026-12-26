export type MemberImpact = {
  id: string
  kind: string
  dueAt?: string
  pen?: string
  candidates?: string
  role?: string
  areas?: string
}

type Area = { houseId: string; penId: string; name: string }
type Grant = { role: string; area?: string }

function readAreas(json?: string): Area[] {
  if (!json) return []
  try {
    const items = JSON.parse(json)
    if (Array.isArray(items) && items.every(a => a?.houseId && a.penId && a.name)) return items
  } catch { /* An incomplete response must not imply coverage. */ }
  return []
}

// Mirror duty_candidate and covers_case. This is a preview only. The server still
// checks the resulting grants, the live work item and object rights on every write.
export function affectedWork(items: MemberImpact[], action: string, grants: Grant[],
  proposedEnd: Date | null, previousEnd?: string) {
  const proposed = proposedEnd?.getTime()
  const shortened = proposed != null && (!previousEnd || proposed < Date.parse(previousEnd))
  const remaining = new Set(grants.filter(g => g.area).map(g => g.role + ':' + g.area))
  return items.flatMap(item => {
    const areas = readAreas(item.areas)
    const missing = areas.filter(a => !remaining.has(item.role + ':p' + a.penId)
      && !remaining.has(item.role + ':h' + a.houseId))
    const review = item.kind === 'DOCUMENT_REVIEW' || item.kind === 'CATALOG_REVIEW'
    let reason = ''
    if (review) reason = '原复核授权失效，须重新指派'
    else if (item.kind === 'CONSULT') reason = '原会诊授权失效，须重新邀请'
    else if (action === '暂停' || action === '退场') reason = '任职中止'
    else if (!item.role || !areas.length) reason = '授权范围需另行核对'
    else if (missing.length) reason = item.kind === 'RX_REVIEW' ? '复核范围失效，须重新指定' : '岗位或责任区不再覆盖'
    else if (shortened && (!item.dueAt || proposed <= Date.parse(item.dueAt))) reason = '授权缩短，可能早于办结'
    if (!reason) return []
    const affected = action === '调整授权' && missing.length ? missing : areas
    return [{ ...item, reason, location: affected.map(a => a.name).join('、') || item.pen || '—' }]
  })
}
