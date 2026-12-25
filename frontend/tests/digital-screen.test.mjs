import test from 'node:test'
import assert from 'node:assert/strict'
import { validateScreen, chartMax, rateLabel, formatNumber, houseStatus, selectVisibleHouses } from '../src/features/dashboard/screen/model.ts'
const sample=(days=7)=>({
 asOf:'2026-12-25T10:00:00Z',farm:{id:'farm',name:'Farm',code:'F',timezone:'UTC',status:'ACTIVE'},
 window:{days,from:'2026-12-01',to:'2026-12-'+String(days).padStart(2,'0'),start:'2026-12-01T00:00:00Z',end:'2026-12-25T10:00:00Z'},
 stock:{stockCount:12,houseCount:2,penCount:3,enabledHouseCount:2,enabledPenCount:3,recordedPenCount:2,unrecordedPenCount:1,batchCount:1,
 houses:[{id:'h1',name:'House A',code:'H1',stockCount:12,penCount:2,recordedPenCount:2,activeIncidentCount:1},{id:'h2',name:'House B',code:'H2',stockCount:0,penCount:1,recordedPenCount:0,activeIncidentCount:0}]},
 health:{activeIncidentCount:1,highPriorityCount:1,unknownAffectedCount:1,reportedInPeriod:1,closedInPeriod:0,recentActive:[{id:'a',houseId:'h1',houseName:'House A',penId:'p',penName:'Pen',batchId:'b',batchCode:'B',state:'WAITING',priority:'HIGH',occurredAt:'2026-12-01T10:00:00Z',receivedAt:'2026-12-01T10:01:00Z',affectedCount:null,countUnknown:true}]},
 inspection:{due:2,done:1,timely:1,overdue:1,completionRate:50,timelyRate:50},
 prevention:{activePlans:0,activeTargets:0,overdueTargets:0,dueTargets:0,targetCount:0,completedCount:0,completionRate:null},
 cases:{openCount:0,openedInPeriod:0,closedInPeriod:0,phaseCounts:[{phase:'ACTIVE',count:0}]},
 medicine:{lotCount:2,inStockLotCount:2,emptyLotCount:0,expiredLotCount:0,expiringLotCount:1,unknownExpiryLotCount:0,medicineCount:2,byUnit:[{unit:'mL',balance:2.5,lotCount:1},{unit:'盒',balance:5,lotCount:1}],movementsInPeriod:2},
 trend:Array.from({length:days},(_,i)=>({day:'2026-12-'+String(i+1).padStart(2,'0'),reportedIncidents:i===0?1:0,closedIncidents:0,inspectionDue:i===0?2:0,inspectionDone:i===0?1:0,inspectionTimely:i===0?1:0,newCases:0,closedCases:0,preventionExecutedCount:0}))
})
test('real zero values and no denominator remain distinct; no cross-unit sum',()=>{
 const x=validateScreen(sample(),'farm',7)
 assert.equal(x.stock.stockCount,12)
 assert.equal(rateLabel(x.prevention.completionRate),'—')
 assert.equal(rateLabel(0),'0%')
 assert.equal(formatNumber(null),'—')
 assert.equal(formatNumber(0),'0')
 assert.equal(houseStatus(x.stock.houses[0]),'alert')
 assert.equal(houseStatus(x.stock.houses[1]),'unknown')
 assert.deepEqual(x.medicine.byUnit.map(v=>v.balance),[2.5,5])
})
test('reject mismatched farm, period, impossible rate, missing day and inconsistent totals',()=>{
 assert.throws(()=>validateScreen(sample(),'foreign',7))
 assert.throws(()=>validateScreen(sample(),'farm',14))
 const x=sample();x.stock.stockCount=1;assert.throws(()=>validateScreen(x,'farm',7))
 const y=sample();y.inspection.completionRate=110;assert.throws(()=>validateScreen(y,'farm',7))
 const z=sample();z.trend[1].day=z.trend[0].day;assert.throws(()=>validateScreen(z,'farm',7))
 const a=sample();a.health.recentActive[0].houseId='missing';assert.throws(()=>validateScreen(a,'farm',7))
})
test('period snapshots have every real day including measured zero counts',()=>{
 for(const period of [7,14,30])assert.equal(validateScreen(sample(period),'farm',period).trend.length,period)
 assert.equal(chartMax([0,0]),1)
 assert.equal(chartMax([1,8,5]),10)
 assert.equal(chartMax([123]),200)
})
test('campus uses only real buildings with bounded marks; selected house remains visible',()=>{
 const houses=Array.from({length:20},(_,i)=>({id:String(i),code:'H'+i,name:'House '+i,stockCount:0,penCount:1,recordedPenCount:0,activeIncidentCount:i===3?1:0}))
 const visible=selectVisibleHouses(houses,'19')
 assert.equal(visible.length,9);assert.equal(visible[0].id,'3');assert.ok(visible.some(h=>h.id==='19'));assert.ok(visible.every(h=>houses.includes(h)))
 assert.equal(selectVisibleHouses([],'').length,0)
})

test('real pen detail stays consistent with the house snapshot and unknown counts',()=>{
 const x=sample();x.stock.houses[0].status='ENABLED';x.stock.houses[0].pens=[
  {id:'p1',code:'P1',name:'Pen 1',status:'ENABLED',stockCount:12,stockState:'RECORDED',activeIncidentCount:1},
  {id:'p2',code:'P2',name:'Pen 2',status:'ENABLED',stockCount:0,stockState:'RECORDED',activeIncidentCount:0}
 ];x.stock.houses[1].status='ENABLED';x.stock.houses[1].pens=[{id:'p3',code:'P3',name:'Pen 3',status:'ENABLED',stockCount:0,stockState:'NOT_RECORDED',activeIncidentCount:0}]
 assert.equal(validateScreen(x,'farm',7).stock.houses[1].pens[0].stockState,'NOT_RECORDED')
 x.stock.houses[1].pens[0].id='p1';assert.throws(()=>validateScreen(x,'farm',7))
 x.stock.houses[1].pens[0].id='p3';x.stock.houses[1].pens[0].stockCount=1;assert.throws(()=>validateScreen(x,'farm',7))
})
