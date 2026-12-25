import { test } from 'node:test'
import assert from 'node:assert/strict'
import { stockAmount, formatStockAmount, availableLots, collectConsumptions } from '../../shared/medicine-stock.ts'
const a={id:'a',medicineRevisionId:'r',lotNo:'A',unit:'mL',balance:'999999999999.999',expiresOn:'2030-01-01',rowVersion:9,expiryStatus:'VALID',usable:true}
const b={...a,id:'b',medicineRevisionId:'s',balance:'1.000',unit:'g'}
const unavailable={...a,id:'expired',usable:false,expiryStatus:'EXPIRED'}
const zero={...a,id:'zero',balance:0}
const options={inventoryRequired:true,legacyUntrackedAllowed:false,lots:[a,b,unavailable,zero]}
const lines=[{medicineRevisionId:'r'},{medicineRevisionId:'s'}]
const selected=[{stockLotId:'a',quantity:'999999999999.999'},{stockLotId:'b',quantity:'0.001'}]
test('库存精度按千分位整数校验大数，无科学计数、负数或四位小数',()=>{
 assert.equal(stockAmount('999999999999.999'),999999999999999)
 assert.equal(formatStockAmount('999999999999.999'),'999999999999.999')
 assert.equal(formatStockAmount('1.2'),'1.200')
 for(const value of ['1.0001','-1','1e3','0.0000','1000000000000',NaN])assert.equal(stockAmount(value),undefined)
})
test('只显示授权药品的正余额且可用批次',()=>assert.deepEqual(availableLots(options,'r'),[a]))
test('严格每项覆盖、按实际选中批次固定单位和版本、接受多批',()=>{
 assert.deepEqual(collectConsumptions(lines,options,selected),[
  {medicineRevisionId:'r',stockLotId:'a',quantity:'999999999999.999',unit:'mL',lotVersion:9},
  {medicineRevisionId:'s',stockLotId:'b',quantity:'0.001',unit:'g',lotVersion:9}
 ])
 const c={...a,id:'c',balance:1}
 assert.equal(collectConsumptions(lines,{...options,lots:[...options.lots,c]},[...selected,{stockLotId:'c',quantity:'0.1'}]).length,3)
})
test('禁止缺药、重复、非法、过期、外药、超库存或零用量、超过100条',()=>{
 for(const allocations of [selected.slice(0,1), [...selected,selected[0]], [{stockLotId:'x',quantity:'1'}], [{stockLotId:'expired',quantity:'1'}], [{stockLotId:'zero',quantity:'1'}], [{stockLotId:'a',quantity:'0'}], [{stockLotId:'b',quantity:'1.001'}], [{stockLotId:'a',quantity:'1.0001'}],Array(101).fill(selected[0])])
  assert.throws(()=>collectConsumptions(lines,options,allocations))
 assert.throws(()=>collectConsumptions([{medicineRevisionId:'r'}],options,[selected[1]]))
 assert.throws(()=>collectConsumptions(lines,undefined,selected))
})
