import type { StockOption } from '../../../../shared/medicine-stock'
export type StockStatus='OUT_OF_STOCK'|'LOW'|'OK'|'UNCONFIGURED'
export type ExpiryStatus='EXPIRED'|'EXPIRING'|'VALID'|'UNKNOWN'
export type AlertType='EXPIRED'|'EXPIRING'|'UNKNOWN_EXPIRY'|'LOW_STOCK'|'OUT_OF_STOCK'
export type InventoryLot={recallReason?:string|null;id:string;medicineEntryId?:string;medicineRevisionId:string;title:string;code:string;revision:number;catalogStatus:string;valid:boolean;lotNo:string;unit:string;expiresOn:string|null;balance:number|string;rowVersion:number;expiryStatus?:ExpiryStatus;usable?:boolean}
export type InventoryGroup={medicineEntryId:string;title:string;code:string;unit:string;balance:number|string;usableBalance:number|string;prescriptionBalance?:number|string;minimumBalance:number|string|null;thresholdVersion:number;stockStatus:StockStatus;lotCount:number;expiredLotCount:number;expiringLotCount:number;unknownExpiryLotCount:number}
export type InventoryAlert={type:AlertType;medicineEntryId:string;title:string;unit:string;lotId:string|null;lotNo:string|null;expiresOn:string|null;balance:number|string;minimumBalance:number|string|null}
export type InventoryTrendDay={day:string;unit:string;received:number|string;issued:number|string;prescriptionIssued:number|string;reversed:number|string;adjustment:number|string;netChange:number|string}
export type InventoryOverview={asOf:string;window:{days:number;from:string;to:string;start:string;end:string};summary:{lotCount:number;inStockLotCount:number;emptyLotCount:number;expiredLotCount:number;expiringLotCount:number;unknownExpiryLotCount:number;lowGroupCount:number;outOfStockGroupCount:number;unconfiguredGroupCount:number};groups:InventoryGroup[];alerts:InventoryAlert[];trend:InventoryTrendDay[]}
export type InventoryEvent={id:string;kind:string;delta:number|string;balance:number|string;version:number;reason:string;actor:string;happenedAt:string;reversed:boolean;reversedEventId?:string;sourceType?:'MANUAL'|'PRESCRIPTION'|'PRESCRIPTION_CORRECTION';prescriptionId?:string|null;sourceId?:string|null}
export type InventorySource={prescriptionId:string;executionEventId:string;latestSourceId:string;mode:string;consumptions:{medicineRevisionId:string;stockLotId:string;lotNo:string;unit:string;quantity:number|string;stockEventId:string;title?:string;revision?:number}[];actions:{id:string;kind:string;reason:string;createdAt:string}[];lots:StockOption[]}
export const groupKey=(id:string,unit:string)=>JSON.stringify([id,unit])
export const stockLabels:Record<StockStatus,string>={OUT_OF_STOCK:'可用缺货',LOW:'低库存',OK:'库存正常',UNCONFIGURED:'未设低库存阈值'}
export const stockAlertLabels:Record<AlertType,string>={EXPIRED:'已过期',EXPIRING:'临期',UNKNOWN_EXPIRY:'效期未知',LOW_STOCK:'低库存',OUT_OF_STOCK:'可用缺货'}
export const expiryLabels:Record<ExpiryStatus,string>={EXPIRED:'已过期',EXPIRING:'临期（30日内）',VALID:'效期内',UNKNOWN:'效期未知'}
export const sourceLabels={MANUAL:'手工台账',PRESCRIPTION:'处方执行扣减',PRESCRIPTION_CORRECTION:'处方库存更正'}
export const isPrescriptionSource=(e:InventoryEvent)=>e.sourceType==='PRESCRIPTION'||e.sourceType==='PRESCRIPTION_CORRECTION'
export function lotExpiry(row:InventoryLot,today?:string):ExpiryStatus|undefined{
 if(row.expiryStatus)return row.expiryStatus
 if(!row.expiresOn)return 'UNKNOWN'
 // Do not infer a farm-local day from the operator's device clock.
 if(!today)return undefined
 const days=(Date.parse(row.expiresOn)-Date.parse(today))/86400000
 if(!Number.isFinite(days))return undefined
 return days<0?'EXPIRED':days<=30?'EXPIRING':'VALID'
}
export function quantityLabel(value:number|string|null|undefined,sign=false){
 if(value==null)return '—'
 const s=String(value)
 if(!/^-?\d+(\.\d{1,3})?$/.test(s))return '—'
 const negative=s.startsWith('-'),[whole,fraction='']=s.replace(/^-/,'').split('.')
 const clean=(whole??'0').replace(/\B(?=(\d{3})+(?!\d))/g,',')+(fraction?'.'+fraction.replace(/0+$/,''):'')
 const normalized=clean.endsWith('.')?clean.slice(0,-1):clean
 return (negative?'-':sign&&Number(s)>0?'+':'')+normalized
}
export const stockTone=(s:StockStatus)=>s==='OUT_OF_STOCK'?'danger':s==='LOW'?'warning':s==='OK'?'success':'info'
export const expiryTone=(s:ExpiryStatus)=>s==='EXPIRED'?'danger':s==='EXPIRING'?'warning':s==='UNKNOWN'?'info':'success'
export function sourceCorrectable(source:InventorySource|undefined){
 return Boolean(source?.latestSourceId&&source.consumptions.length&&source.lots.length&&source.mode!=='LEGACY_UNTRACKED'&&source.mode!=='HISTORICAL_UNTRACKED')
}

/** Eligibility for a new prescription against the currently published revision. */
export function prescriptionAvailable(lot: InventoryLot){
 return lot.usable === true && !lot.recallReason && lot.catalogStatus === 'PUBLISHED' && lot.valid === true
}
export function movementAllowed(lot: InventoryLot, action: string){
 return !(lot.recallReason && (action === 'RECEIPT' || action === 'ISSUE'))
}
export function newThresholdTarget(medicineEntryId:string,unit:string,groups:InventoryGroup[]){
 const trimmed = unit.trim()
 if (!medicineEntryId || !trimmed || trimmed.length > 24 || /[\u0000-\u001f\u007f-\u009f]/.test(trimmed))
   throw Error('请选择目录药品并填写有效的库存计量单位')
 if (groups.some(g => g.medicineEntryId === medicineEntryId && g.unit === trimmed))
   throw Error('药品和单位已有库存分组，请从该分组设置预警阈值')
 return {medicineEntryId,unit:trimmed,thresholdVersion:0}
}
