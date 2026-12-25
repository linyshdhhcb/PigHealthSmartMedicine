import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'

async function setup(saved = [], stock = async () => stockOptions()) {
  const pending = Promise.withResolvers()
  const { page, hooks } = await compilePage('prescriptions', {
    '../../core/session': {
      box: { save: (d) => saved.push(d) },
      worker: { value: true },
      farm: { value: {} },
      scope: { value: 'F' },
      describe: String,
      refresh: async () => {},
      field: async (path) =>
        path === '/prescriptions' ? [{ id: 'new', worker: true }] :
          path.endsWith('/stock-options') ? stock() : pending.promise,
    },
    '../../core/outbox': { uuid: () => 'test-key' },
    '../../core/field': {
      owner: () => ({ farm: 'F' }),
      transmit: async () => {
        throw Error('offline')
      },
    },
  })
  return { state: page.setup({}, { expose() {} }), hooks, pending }
}
function stockOptions(legacy = false) {
  return { inventoryRequired: !legacy, legacyUntrackedAllowed: legacy, lots: [
    {id:'lot-1', medicineRevisionId:'r', lotNo:'001', balance:'5.500', unit:'mL', rowVersion: 7, expiresOn:'2030-01-01', expiryStatus:'VALID', usable:true},
    {id:'lot-2', medicineRevisionId:'r', lotNo:'002', balance:'2.000', unit:'mL', rowVersion: 8, expiresOn:'2030-02-01', expiryStatus:'EXPIRING', usable:true},
    {id:'lot-expired', medicineRevisionId:'r', lotNo:'expired', balance:'1.000', unit:'mL', rowVersion: 2, expiresOn:'2000-01-01', expiryStatus:'EXPIRED', usable:false},
    {id:'lot-other', medicineRevisionId:'other', lotNo:'other', balance:'1.000', unit:'g', rowVersion: 2, expiresOn:'2030-01-01', expiryStatus:'VALID', usable:true},
  ]}
}
function fill(state) {
  state.detail.value = { id:'rx', worker:true, caseNo:'case', revision:1, rowVersion:4, status:'ACTIVE',
    house:'H', pen:'P', batch:'B', locationVersion:3, targetPenId:'P',
    validUntil:new Date(Date.now()+60000).toISOString(),
    lines:JSON.stringify([{medicineRevisionId:'r', title:'synthetic'}]) }
  state.reason.value = 'synthetic'
  state.target.value = state.limits.value = true
}
function choose(state) {
  state.stockOptions.value = stockOptions()
  state.addAllocation('r',{detail:{value:1}})
  state.allocations.value[0].quantity='1.250'
}
test('处方详情请求未结束时切后台，返回后重新核验，旧详情不能覆盖新列表', async (t) => {
  const { state, hooks, pending } = await setup()
  t.after(() => hooks.unload())
  hooks.load({ id: 'old' })
  await flush()
  assert.equal(state.busy.value, true)
  hooks.hide()
  hooks.show()
  await flush()
  assert.equal(state.rows.value[0].id, 'new')
  pending.resolve({ id: 'old', worker: true, status: 'ACTIVE' })
  await flush()
  assert.equal(state.detail.value, undefined)
  assert.equal(state.busy.value, false)
})
test('在处方确认框期间过期时不保存也不提交', async (t) => {
  const { state, hooks } = await setup()
  t.after(() => {
    hooks.unload()
    delete globalThis.uni
  })
  fill(state)
  choose(state)
  let prompt = ''
  globalThis.uni = {
    showModal: async ({ content }) => {
      prompt = content
      state.detail.value.validUntil = '2000-01-01T00:00:00Z'
      return { confirm: true }
    },
  }
  state.submit(false)
  await flush()
  assert.match(prompt, /H · P · B · 存栏版本 3/)
  assert.match(state.error.value, /已过期/)
})
for (const block of [false,true]) test(block ? '受阻草稿不包含未执行的库存批次和数量' : '断网后执行草稿保留实际多批库存、数量、单位和版本', async t => {
  const saved=[]
  const {state,hooks}=await setup(saved)
  t.after(()=>{hooks.unload();delete globalThis.uni})
  let confirmation=''
  globalThis.uni={showModal:async({content})=>{confirmation=content;return {confirm:true}}}
  fill(state)
  choose(state)
  assert.equal(state.choices('r').length,1)
  state.addAllocation('r',{detail:{value:1}})
  state.allocations.value[1].quantity='0.001'
  state.lotInputs.value={r:'未登记包装'}
  assert.equal(state.selectionReady.value,true)
  state.submit(block)
  await flush()
  assert.equal(saved.length,1)
  assert.equal(saved[0].version,4)
  assert.deepEqual(saved[0].payload.consumptions,block ? undefined : [
    {medicineRevisionId:'r',stockLotId:'lot-1',quantity:'1.250',unit:'mL',lotVersion:7},
    {medicineRevisionId:'r',stockLotId:'lot-2',quantity:'0.001',unit:'mL',lotVersion:8},
  ])
  assert.equal(saved[0].payload.lots,undefined)
  if (!block) {
    assert.match(confirmation,/001 · 1.250 mL/)
    assert.deepEqual(saved[0].prescriptionStockLabels,{'lot-1':{lotNo:'001',title:'synthetic'},'lot-2':{lotNo:'002',title:'synthetic'}})
  } else {
    assert.doesNotMatch(confirmation,/实际扣减/)
    assert.equal(saved[0].prescriptionStockLabels,undefined)
  }
  assert.match(state.error.value,/offline/)
  assert.deepEqual(state.allocations.value,[])
})
test('未联网核对或数量无效不能确认执行，受阻记录仍可提交',async t=>{
 const saved=[];const {state,hooks}=await setup(saved);t.after(()=>{hooks.unload();delete globalThis.uni})
 fill(state);let prompts=0;globalThis.uni={showModal:async()=>{prompts++;return {confirm:true}}}
 state.submit(false);await flush();assert.equal(prompts,0);assert.match(state.error.value,/联网/)
 choose(state);state.allocations.value[0].quantity='5.501';assert.equal(state.selectionReady.value,false)
 state.submit(false);await flush();assert.equal(prompts,0);assert.match(state.error.value,/超过可用库存/)
 state.stockOptions.value=undefined
 state.submit(true);await flush();assert.equal(prompts,1);assert.equal(saved[0].payload.consumptions,undefined)
})
test('只有服务端允许旧处方才可明确选择未追踪，原因必填，包装批号不推断数量',async t=>{
 const saved=[];const {state,hooks}=await setup(saved);t.after(()=>{hooks.unload();delete globalThis.uni})
 globalThis.uni={showModal:async()=>({confirm:true})};fill(state);state.stockOptions.value=stockOptions()
 state.setLegacy(true);assert.equal(state.legacyMode.value,false)
 state.stockOptions.value=stockOptions(true);state.setLegacy(true);assert.equal(state.selectionReady.value,false)
 state.legacyReason.value='旧处方无法核对库存';state.lotInputs.value={r:'001，002'}
 assert.equal(state.selectionReady.value,true);state.submit(false);await flush()
 assert.deepEqual(saved[0].payload.lots,[{medicineRevisionId:'r',lotNo:'001'},{medicineRevisionId:'r',lotNo:'002'}])
 assert.equal(saved[0].payload.legacyUntrackedReason,'旧处方无法核对库存')
 assert.equal(saved[0].payload.consumptions,undefined)
})
test('处方库存请求未返回切入后台时，旧库存不得覆盖重返新列表',async t=>{
 const stock=Promise.withResolvers();const {state,hooks,pending}=await setup([],()=>stock.promise)
 t.after(()=>hooks.unload());hooks.load({id:'rx'});await flush()
 fill(state);pending.resolve(state.detail.value);await flush()
 assert.equal(state.busy.value,true);hooks.hide();hooks.show();await flush()
 stock.resolve(stockOptions());await flush();assert.equal(state.stockOptions.value,undefined)
 assert.equal(state.rows.value[0].id,'new')
})
test('库存接口失败时仍可看到已授权处方、提示重新联网核对',async t=>{
 const {state,hooks,pending}=await setup([],async()=>{throw Error('offline')});t.after(()=>hooks.unload())
 hooks.load({id:'rx'});await flush();fill(state);pending.resolve(state.detail.value);await flush()
 assert.equal(state.detail.value.id,'rx');assert.equal(state.stockOptions.value,undefined);assert.match(state.stockError.value,/offline/)
})
