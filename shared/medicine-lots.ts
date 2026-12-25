export type MedicineLot = { medicineRevisionId: string; lotNo: string }
export type RecordedLot = MedicineLot & { title: string; revision: number }

export function collectLots(lines: { medicineRevisionId: string }[], values: Record<string, string>) {
  const lots: MedicineLot[] = []
  for (const { medicineRevisionId } of lines) {
    const seen = new Set<string>()
    for (const raw of (values[medicineRevisionId] || '').split(/[,，\n]/)) {
      const lotNo = raw.trim()
      if (!lotNo) continue
      if (lotNo.length > 80 || /[\x00-\x1f\x7f-\x9f]/.test(lotNo))
        throw Error('单个药品批号最多 80 字，不能含控制字符')
      if (seen.has(lotNo)) throw Error('同一药品的实际批号重复')
      seen.add(lotNo)
      lots.push({ medicineRevisionId, lotNo })
      if (lots.length > 100) throw Error('每次执行最多登记 100 个药品批号')
    }
  }
  return lots
}

export function matchesLot(events: string | null, query: string) {
  const exact = query.trim()
  if (!exact) return true
  const history: { action: string; lots?: RecordedLot[] }[] = JSON.parse(events || '[]')
  return history.some(
    (event) => event.action === 'EXECUTE' && event.lots?.some((lot) => lot.lotNo === exact),
  )
}
