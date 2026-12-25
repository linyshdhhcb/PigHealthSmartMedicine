const identifier = (value: unknown): value is string =>
  typeof value === 'string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(value)

export function matchesHealthReceipt(
  result: unknown,
  event: string,
  taskId?: string,
  incidentCount = 0,
): boolean {
  if (!result || typeof result !== 'object') return false
  const receipt = result as Record<string, unknown>
  if (!identifier(receipt.id) || receipt.clientEventId !== event) return false
  if (!taskId) return receipt.submissionKind === 'INCIDENT'
  const ids = receipt.incidentIds
  return (
    receipt.submissionKind === 'INSPECTION' &&
    receipt.taskId === taskId &&
    Array.isArray(ids) &&
    ids.length === incidentCount &&
    ids.every(identifier) &&
    new Set(ids.map((id) => id.toLowerCase())).size === incidentCount
  )
}
