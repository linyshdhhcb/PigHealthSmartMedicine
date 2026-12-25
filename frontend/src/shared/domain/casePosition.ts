export type CasePosition = {
  incidentId: string
  penId: string
  stock: number
  house: string
  pen: string
  batch: string
  original: boolean
  locationVersion: number
}

export function positionLabel(v: CasePosition) {
  return [v.original ? '原栏' : '转入栏', v.house, v.pen, v.batch, v.stock + ' 头'].join(' · ')
}
