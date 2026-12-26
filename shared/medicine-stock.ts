// Shared Web/miniapp prescription stock selection. Quantities are fixed-scale
// integers in milli-units for validation, never binary floating-point sums.
export type StockOption = {
  id: string
  medicineRevisionId: string
  lotNo: string
  unit: string
  balance: number | string
  correctionAvailable?: number | string | null
  expiresOn: string | null
  rowVersion: number
  expiryStatus: string
  usable: boolean
}
export type StockOptions = { inventoryRequired: boolean; legacyUntrackedAllowed: boolean; lots: StockOption[] }
export type StockAllocation = { stockLotId: string; quantity: string }
export type StockUsage = {
  medicineRevisionId: string
  stockLotId: string
  quantity: string
  unit: string
  lotVersion: number
}

export function stockAmount(value: number | string): number | undefined {
  const text = String(value).trim()
  if (!/^\d{1,12}(?:\.\d{1,3})?$/.test(text)) return undefined
  const [whole, fraction = ''] = text.split('.')
  const milli = Number(whole + fraction.padEnd(3, '0'))
  return Number.isSafeInteger(milli) ? milli : undefined
}

export function formatStockAmount(value: number | string): string {
  const milli = stockAmount(value)
  if (milli === undefined) return '—'
  return Math.floor(milli / 1000) + '.' + String(milli % 1000).padStart(3, '0')
}

export function availableLots(options: StockOptions | undefined, medicineRevisionId: string): StockOption[] {
  return (options?.lots || []).filter(lot => lot.medicineRevisionId === medicineRevisionId && lot.usable && (stockAmount(lot.balance) ?? 0) > 0)
}

export function collectConsumptions(
  lines: { medicineRevisionId: string }[],
  options: StockOptions | undefined,
  allocations: StockAllocation[],
): StockUsage[] {
  if (!options) throw Error('尚未联网核对库存，请刷新后再记录执行')
  if (!lines.length || !allocations.length || allocations.length > 100)
    throw Error('每项处方药品必须登记实际库存批次及数量，每次最多 100 条')
  const required = new Set(lines.map(line => line.medicineRevisionId))
  const seenLots = new Set<string>(), covered = new Set<string>()
  const result: StockUsage[] = []
  for (const entry of allocations) {
    const lot = options.lots.find(item => item.id === entry.stockLotId)
    if (!lot || !required.has(lot.medicineRevisionId) || !lot.usable || !lot.unit || !Number.isSafeInteger(lot.rowVersion) || lot.rowVersion < 0)
      throw Error('库存批次无效、已失效或非本处方药品，请重新核对')
    if (seenLots.has(lot.id)) throw Error('同一个库存批次不能重复登记')
    const quantity = stockAmount(entry.quantity), balance = stockAmount(lot.balance)
    if (quantity === undefined || quantity <= 0) throw Error('实际用量须为正数，最多三位小数')
    if (balance === undefined || quantity > balance) throw Error('实际用量超过可用库存，请核对批次及数量')
    seenLots.add(lot.id); covered.add(lot.medicineRevisionId)
    result.push({ medicineRevisionId: lot.medicineRevisionId, stockLotId: lot.id,
      quantity: formatStockAmount(entry.quantity), unit: lot.unit, lotVersion: lot.rowVersion })
  }
  if ([...required].some(id => !covered.has(id))) throw Error('每项处方药品必须登记至少一个实际库存批次及数量')
  return result
}

export function validLegacyReason(value: string): boolean {
  const length = value.trim().length
  return length > 0 && length <= 240
}
