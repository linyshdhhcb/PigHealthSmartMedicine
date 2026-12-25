import test from 'node:test'
import assert from 'node:assert/strict'
import { validateSnapshot, penTone, penStockLabel, selectionIn, markerBudget, maxPigMarkers } from '../src/features/farm/smart-farm/model.ts'
import { layoutCampus } from '../src/features/farm/smart-farm/layout.ts'
const pen=(id,count,recorded=true)=>({id,code:id,name:id,status:'ENABLED',stockCount:count,stockState:recorded?'RECORDED':'NOT_RECORDED',stocks:recorded?[{batchId:'batch',batchCode:'B',count}]:[],activeIncidentCount:0,incidents:[]})
const house=(id,pens)=>({id,code:id,name:id,status:'ENABLED',stockCount:pens.reduce((s,p)=>s+p.stockCount,0),activeIncidentCount:0,pens})
const snapshot=(a,b)=>({asOf:'2026-12-25T00:00:00Z',farm:{id:'farm',name:'Farm',code:'F',timezone:'UTC',status:'ACTIVE'},totals:{houseCount:2,penCount:3,enabledHouseCount:2,enabledPenCount:3,stockCount:12,recordedPenCount:2,unrecordedPenCount:1,activeIncidentCount:0,batchCount:1},houses:[house('h1',[pen('a',a)]),house('h2',[pen('b',b),pen('c',0,false)])]})
test('transfer updates exact business counts while markers stay illustrative',()=>{
 const first=validateSnapshot(snapshot(12,0),'farm'), second=validateSnapshot(snapshot(9,3),'farm')
 assert.equal(first.totals.stockCount,second.totals.stockCount)
 assert.equal(markerBudget(first.houses).get('a'),6)
 assert.equal(markerBudget(second.houses).get('b'),3)
 assert.equal(markerBudget(second.houses).has('c'),false)
 assert.equal(penTone(first.houses[1].pens[0]),'empty')
 assert.equal(penTone(first.houses[1].pens[1]),'unrecorded')
 assert.notEqual(penStockLabel(first.houses[1].pens[0]),penStockLabel(first.houses[1].pens[1]))
})
test('reject wrong farm and inconsistent totals or stock detail',()=>{
 assert.throws(()=>validateSnapshot(snapshot(12,0),'foreign'))
 assert.throws(()=>validateSnapshot(snapshot(9,2),'farm'))
 const bad=snapshot(9,3);bad.houses[1].pens[0].stocks[0].count=5
 assert.throws(()=>validateSnapshot(bad,'farm'))
 const mismatch=snapshot(9,3);mismatch.totals.activeIncidentCount=1
 assert.throws(()=>validateSnapshot(mismatch,'farm'))
})
test('campus layout stable and contains only real records',()=>{
 const s=snapshot(9,3);const original=layoutCampus(s.houses)
 const reversed=layoutCampus([...s.houses].reverse().map(h=>({...h,pens:[...h.pens].reverse()})))
 assert.deepEqual(original.houses.map(({house,...geometry})=>geometry),reversed.houses.map(({house,...geometry})=>geometry))
 assert.equal(original.houses.flatMap(h=>h.pens).length,3)
 assert.equal(layoutCampus([]).houses.length,0)
 assert.deepEqual(selectionIn(s,{kind:'pen',id:'c'}),{kind:'pen',id:'c'})
 assert.deepEqual(selectionIn(s,{kind:'pen',id:'missing'}),{kind:'farm'})
})
test('visual marker budget bounded and gives each occupied pen an indicator first',()=>{
 const h=house('large',Array.from({length:180},(_,i)=>pen('p'+i,2000)))
 const markers=markerBudget([h])
 assert.equal(markers.size,180);assert.equal([...markers.values()].reduce((a,b)=>a+b,0),maxPigMarkers)
 assert.ok([...markers.values()].every(n=>n>=1&&n<=6))
})
