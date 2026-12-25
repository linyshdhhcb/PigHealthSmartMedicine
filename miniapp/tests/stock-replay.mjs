// Isolated V75 contract smoke. Accept only explicitly enabled loopback QA fixture on stdin.
// Uses the real installed miniapp session/field/outbox and real HTTP; only the
// WeChat login exchange is substituted with a fixture staff bearer (not a device test).
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { randomUUID } from 'node:crypto'
import { createServer } from 'vite'
import { collectConsumptions, stockAmount } from '../../shared/medicine-stock.ts'

assert.equal(process.env.PIGHEALTH_QA_RX_REPLAY, 'true')
const fixture = JSON.parse(readFileSync(0, 'utf8'))
assert.equal(fixture.port, 18087, 'only dedicated local QA port')
assert.ok(fixture.login && fixture.password && fixture.farm && fixture.rxId)
assert.ok(Array.isArray(fixture.allocations) && fixture.allocations.length)
const origin = 'http://127.0.0.1:' + fixture.port
const vite = await createServer({
  configFile: false, envFile: false, logLevel: 'silent',
  define: { 'import.meta.env.VITE_API_ORIGIN': JSON.stringify(origin) },
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
})
const s = await vite.ssrLoadModule('/src/core/session.ts')
const f = await vite.ssrLoadModule('/src/core/field.ts')
const storage = new Map()
let posted = 0, receipts = 0, phase = 'setup'
async function request(path, method = 'GET', body, headers = {}) {
  const result = await fetch(origin + '/api/v1' + path, {
    method, headers: { 'Content-Type': 'application/json', ...headers },
    body: body === undefined ? undefined : JSON.stringify(body), redirect: 'error',
    signal: AbortSignal.timeout(10000),
  })
  const text = await result.text()
  return { statusCode: result.status, data: text ? JSON.parse(text) : null }
}
async function fixtureSign(login, password) {
  const response = await request('/auth/sessions','POST',{login,password,deviceKey:'isolated-rx-replay-'+randomUUID()},
    {'X-Context-Version':'1','Idempotency-Key':randomUUID()})
  assert.equal(response.statusCode,201)
  assert.equal(typeof response.data.accessToken,'string')
  return response.data.accessToken
}
const manager = fixture.managerLogin && fixture.managerPassword ? async () => {
  const token = await fixtureSign(fixture.managerLogin, fixture.managerPassword)
  const headers = {Authorization:'Bearer '+token,'X-Context-Version':'1','Idempotency-Key':randomUUID()}
  const me = await request('/me','GET',undefined,headers)
  assert.equal(me.statusCode,200)
  headers['X-Context-Version'] = String(me.data.user.contextVersion)
  if (me.data.user.spaceId !== fixture.farm) {
    const selected = await request('/me/context','PUT',{spaceId:fixture.farm,contextVersion:me.data.user.contextVersion},headers)
    assert.equal(selected.statusCode,200)
    headers['X-Context-Version'] = String(selected.data.user.contextVersion)
  }
  return {
    async lots() {
      const response = await request('/farms/'+fixture.farm+'/medicine-stock/lots','GET',undefined,headers)
      assert.equal(response.statusCode,200)
      return response.data
    },
    async logout() {
      const current=await request('/me','GET',undefined,headers)
      if(current.statusCode===200) await request('/me/sessions/'+current.data.user.sessionId,'DELETE',undefined,headers)
    },
  }
} : undefined
let managerSession
try {
  globalThis.uni = {
    getStorageSync:k=>storage.get(k),
    setStorageSync:(k,v)=>storage.set(k,v),
    getStorageInfoSync:()=>({keys:[...storage.keys()]}),
    removeStorageSync:k=>storage.delete(k),
    login:async()=>({code:'isolated-fixture'}),
    request:async ({url,method,header,data})=>{
      const address = new URL(url)
      assert.equal(address.origin, origin)
      const path=address.pathname.replace(/^\/api\/v1/,'')+address.search
      if(path==='/auth/wechat-sessions') return {statusCode:201,data:{accessToken:await fixtureSign(fixture.login,fixture.password)}}
      const response=await fetch(url,{method,headers:header,body:data,redirect:'error',signal:AbortSignal.timeout(10000)})
      const body=await response.text()
      if(method==='POST' && path.endsWith('/prescriptions/'+fixture.rxId+'/execute')) {
        posted++
        assert.equal(response.status,200)
        // The one actual execution has committed, but the mobile response is lost.
        throw Error('response dropped')
      }
      if(method==='GET' && path.includes('/command-receipts/')) receipts++
      return {statusCode:response.status,data:body?JSON.parse(body):null}
    },
  }
  phase='login'
  await s.login()
  if(s.farm.value?.id!==fixture.farm) await s.select(fixture.farm)
  assert.equal(s.worker.value,true)
  phase='worker authorized options'
  const path='/prescriptions/'+fixture.rxId
  const rx=await s.field(path)
  assert.equal(rx.worker,true);assert.equal(rx.status,'ACTIVE')
  const options=await s.field(path+'/stock-options')
  const lines=JSON.parse(rx.lines)
  const consumptions=collectConsumptions(lines,options,fixture.allocations)
  assert.ok(consumptions.length)
  for (const usage of consumptions) assert.match(options.lots.find(l=>l.id===usage.stockLotId)?.lotNo || "", /^QA-MOBILE-/)
  await assert.rejects(s.field('/medicine-stock/lots'), e=>[403,404].includes(e.status))
  if(manager) managerSession=await manager()
  const before=managerSession ? await managerSession.lots() : options.lots
  const draft={
    ...f.owner(),title:'synthetic QA stock replay',saved:Date.now(),state:'draft',kind:'command',
    key:randomUUID(),path:path+'/execute',version:rx.rowVersion,
    prescriptionTarget:{penId:rx.targetPenId,version:rx.locationVersion},
    payload:{reason:'synthetic isolated QA execution',targetChecked:true,restrictionsChecked:true,
      occurredAt:new Date().toISOString(),consumptions},
  }
  phase='execution with dropped response'
  s.box.save(draft)
  await assert.rejects(f.transmit(draft),/response dropped/)
  assert.equal(f.draftList()[0].state,'uncertain')
  assert.deepEqual(s.box.list(f.owner())[0].payload.consumptions,consumptions)
  phase='receipt first'
  const result=await f.transmit(f.draftList()[0])
  assert.equal(result.id,fixture.rxId)
  assert.equal(posted,1);assert.equal(receipts,1);assert.equal(f.draftList().length,0)
  phase='history and independent stock'
  const final=await s.field(path), history=JSON.parse(final.events)
  assert.equal(final.status,'EXECUTED')
  const record=history.find(e=>e.action==='EXECUTE')
  assert.equal(record.inventoryMode,'TRACKED')
  for(const usage of consumptions) {
    const recorded=record.consumptions.find(c=>c.stockLotId===usage.stockLotId)
    assert.ok(recorded?.stockEventId)
    assert.equal(recorded.unit,usage.unit)
    assert.equal(stockAmount(recorded.quantity),stockAmount(usage.quantity))
    assert.ok(record.lots.some(l=>l.lotNo===recorded.lotNo && l.medicineRevisionId===usage.medicineRevisionId))
  }
  if(managerSession) {
    const after=await managerSession.lots()
    for(const usage of consumptions) {
      const b=before.find(l=>l.id===usage.stockLotId), a=after.find(l=>l.id===usage.stockLotId)
      assert.ok(b&&a)
      assert.equal(stockAmount(b.balance)-stockAmount(a.balance),stockAmount(usage.quantity))
      assert.equal(a.rowVersion,b.rowVersion+1)
    }
  }
  process.stdout.write(JSON.stringify({status:final.status,allocated:consumptions.length,posted,receipts,independentStockRead:!!managerSession}))
} catch(error) {
  // Keep fixture passwords/tokens out of output and avoid leaking response bodies.
  console.error('Isolated Rx replay failed at',phase,error.name,String(error.message).match(/^[A-Z_]+$/)?.[0]??'')
  process.exitCode=1
} finally {
  try { await s.logout() } catch {}
  if(managerSession) try { await managerSession.logout() } catch {}
  await vite.close()
}
