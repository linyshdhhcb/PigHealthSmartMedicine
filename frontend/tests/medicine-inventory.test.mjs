import test from 'node:test'
import assert from 'node:assert/strict'
import { validLegacyReason, collectConsumptions, stockAmount, formatStockAmount } from '../../shared/medicine-stock.ts'
import { movementAllowed, newThresholdTarget, prescriptionAvailable, lotExpiry, groupKey, quantityLabel, isPrescriptionSource, sourceCorrectable } from '../src/features/medicine/inventory-model.ts'
const option=(id='l1',medicineRevisionId='r1',balance='2.500')=>({id,medicineRevisionId,lotNo:'LOT-'+id,unit:'mL',balance,expiresOn:'2027-01-01',rowVersion:2,expiryStatus:'VALID',usable:true})
const opts=(lots=[option()])=>({inventoryRequired:true,legacyUntrackedAllowed:false,lots})
test('execution uses explicit actual quantities and authorized lot version, unit and identity',()=>{
 const o=opts([option('l1','r1'),option('l2','r1','1.000'),option('l3','r2','2')])
 assert.deepEqual(collectConsumptions([{medicineRevisionId:'r1'},{medicineRevisionId:'r2'}],o,[{stockLotId:'l1',quantity:'1.250'},{stockLotId:'l2',quantity:'.5'.replace('.','0.')},{stockLotId:'l3',quantity:'2'}]),[
  {medicineRevisionId:'r1',stockLotId:'l1',quantity:'1.250',unit:'mL',lotVersion:2},
  {medicineRevisionId:'r1',stockLotId:'l2',quantity:'0.500',unit:'mL',lotVersion:2},
  {medicineRevisionId:'r2',stockLotId:'l3',quantity:'2.000',unit:'mL',lotVersion:2}
 ])
})
test('execution rejects duplicate, missing coverage, unavailable, insufficient and invalid precision',()=>{
 const lines=[{medicineRevisionId:'r1'}],o=opts()
 for(const entries of [[],[{stockLotId:'l1',quantity:'0'}],[{stockLotId:'l1',quantity:'2.501'}],[{stockLotId:'l1',quantity:'0.1001'}],[{stockLotId:'other',quantity:'1'}],[{stockLotId:'l1',quantity:'1'},{stockLotId:'l1',quantity:'1'}]])assert.throws(()=>collectConsumptions(lines,o,entries))
 assert.throws(()=>collectConsumptions([{medicineRevisionId:'r1'},{medicineRevisionId:'r2'}],o,[{stockLotId:'l1',quantity:'1'}]))
 assert.throws(()=>collectConsumptions(lines,opts([{...option(),usable:false,expiryStatus:'UNKNOWN'}]),[{stockLotId:'l1',quantity:'1'}]))
 assert.throws(()=>collectConsumptions(lines,undefined,[{stockLotId:'l1',quantity:'1'}]))
 assert.equal(stockAmount('999999999999.999'),999999999999999);assert.equal(formatStockAmount('0.001'),'0.001')
})
test('group identity preserves unit, amount signs, null and farm-local expiry',()=>{
 assert.notEqual(groupKey('drug','mL'),groupKey('drug','g'))
 assert.equal(quantityLabel(null),'—');assert.equal(quantityLabel('0.000'),'0');assert.equal(quantityLabel('-2.500',true),'-2.5');assert.equal(quantityLabel('2.500',true),'+2.5')
 assert.equal(lotExpiry({expiresOn:'2026-12-24'},'2026-12-25'),'EXPIRED')
 assert.equal(lotExpiry({expiresOn:'2027-01-24'},'2026-12-25'),'EXPIRING')
 assert.equal(lotExpiry({expiresOn:'2027-01-25'},'2026-12-25'),'VALID')
 assert.equal(lotExpiry({expiresOn:null},'2026-12-25'),'UNKNOWN')
 assert.equal(lotExpiry({expiresOn:'2027-01-25'}),undefined)
})
test('prescription-sourced movements cannot be mistaken for manual source; historical untracked correction disabled',()=>{
 assert.equal(isPrescriptionSource({sourceType:'MANUAL'}),false);assert.equal(isPrescriptionSource({sourceType:'PRESCRIPTION'}),true);assert.equal(isPrescriptionSource({sourceType:'PRESCRIPTION_CORRECTION'}),true)
 assert.equal(sourceCorrectable({latestSourceId:'e',mode:'HISTORICAL_UNTRACKED',consumptions:[],lots:[option()]}),false)
 assert.equal(sourceCorrectable({latestSourceId:'e',mode:'TRACKED',consumptions:[{}],lots:[option()]}),true)
})
test('首次入库前按条目和单位建立阈值，已有分组须带原版本修改', () => {
  const rows=[{medicineEntryId:'drug',unit:'mL',thresholdVersion:2}]
  assert.deepEqual(newThresholdTarget('drug',' 盒 ',rows),{medicineEntryId:'drug',unit:'盒',thresholdVersion:0})
  assert.throws(()=>newThresholdTarget('drug',' mL ',rows),/分组/)
  for(const unit of ['',' ', 'm\nL', 'x'.repeat(25)])assert.throws(()=>newThresholdTarget('drug',unit,rows))
  assert.throws(()=>newThresholdTarget('','mL',rows))
})
test('目录失效、过期或召回不可标为当前版处方可用，召回不禁止盘点或退供',()=>{
  const row={usable:true,valid:true,catalogStatus:'PUBLISHED'}
  assert.equal(prescriptionAvailable(row),true)
  for (const change of [{catalogStatus:'ARCHIVED'},{catalogStatus:'WITHDRAWN'},{valid:false},{usable:false},{recallReason:'synthetic'}])
    assert.equal(prescriptionAvailable({...row,...change}),false)
  for (const kind of ['RECEIPT','ISSUE','COUNT','RETURN']){
    assert.equal(movementAllowed(row,kind),true)
    assert.equal(movementAllowed({...row,recallReason:'synthetic'},kind),kind==='COUNT'||kind==='RETURN')
  }
})
test('旧处方未追踪原因与服务端相同限制',()=>{
  assert.equal(validLegacyReason(' '),false)
  assert.equal(validLegacyReason(' ' + '合'.repeat(240)),true)
  assert.equal(validLegacyReason('合'.repeat(241)),false)
})
