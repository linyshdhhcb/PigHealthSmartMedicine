// Explicit isolated QA only: local notification service, dedicated mobile synthetic identity.
// No tasks are created and no actual external message is requested.
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {randomUUID} from 'node:crypto'
import {createServer} from 'vite'
assert.equal(process.env.PIGHEALTH_QA_REMINDERS_REPLAY,'true')
const fixture=JSON.parse(readFileSync(0,'utf8'))
assert.equal(fixture.port,18089)
assert.ok(fixture.mobile?.login && fixture.mobile?.password && fixture.mobile?.id)
const origin='http://127.0.0.1:'+fixture.port
const vite=await createServer({configFile:false,envFile:false,logLevel:'silent',
 define:{'import.meta.env.VITE_API_ORIGIN':JSON.stringify(origin)},server:{middlewareMode:true,hmr:false,watch:null},optimizeDeps:{noDiscovery:true}})
const s=await vite.ssrLoadModule('/src/core/session.ts')
const model=await vite.ssrLoadModule('/src/core/reminder-channels.ts')
const data=new Map()
async function call(path,method='GET',body,headers={}) {
 const res=await fetch(origin+'/api/v1'+path,{method,headers:{'Content-Type':'application/json',...headers},body:body===undefined?undefined:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(10000)})
 const text=await res.text();return {statusCode:res.status,data:text?JSON.parse(text):null}
}
globalThis.uni={
 getStorageSync:k=>data.get(k),setStorageSync:(k,v)=>data.set(k,v),getStorageInfoSync:()=>({keys:[...data.keys()]}),removeStorageSync:k=>data.delete(k),
 login:async()=>({code:'isolated-fixture'}),
 request:async({url,method,header,data:body})=>{
  const u=new URL(url);assert.equal(u.origin,origin)
  if(u.pathname==='/api/v1/auth/wechat-sessions') {
   const sign=await call('/auth/sessions','POST',{login:fixture.mobile.login,password:fixture.mobile.password,deviceKey:'qa-reminder-'+randomUUID()},
    {'X-Context-Version':'1','Idempotency-Key':randomUUID()})
   assert.equal(sign.statusCode,201);return {statusCode:201,data:{accessToken:sign.data.accessToken}}
  }
  const res=await fetch(url,{method,headers:header,body,redirect:'error',signal:AbortSignal.timeout(10000)})
  const text=await res.text();return {statusCode:res.status,data:text?JSON.parse(text):null}
 },
}
let phase='login',subscribed=[]
async function status() {
 const raw=await s.api('/me/reminders'), channels=model.reminderChannels(raw)
 assert.deepEqual(channels.map(c=>c.channel),['GATEWAY','EMAIL'])
 assert.equal(raw.configured,channels[0].configured)
 assert.equal(raw.subscriptionId??null,channels[0].subscriptionId??null)
 return channels
}
try {
 await s.login();assert.equal(s.me.value.user.id,fixture.mobile.id)
 phase='initial eligibility and no tasks'
 let channels=await status()
 assert.ok(channels.every(c=>c.configured&&c.eligible&&!c.subscriptionId))
 assert.ok(channels.every(c=>!(c.items||[]).length))
 for(const channel of ['EMAIL','GATEWAY']) {
  phase='subscribe '+channel
  await s.api('/me/reminders','POST',{channel})
  channels=await status()
  const row=channels.find(c=>c.channel===channel), other=channels.find(c=>c.channel!==channel)
  assert.ok(row.subscriptionId);subscribed.push(row.subscriptionId)
  assert.ok(!other.subscriptionId);assert.equal((row.items||[]).length,0)
  phase='unsubscribe '+channel
  await s.api('/me/reminders/'+row.subscriptionId+'/stop','POST',{})
  subscribed=subscribed.filter(id=>id!==row.subscriptionId)
  channels=await status()
  assert.ok(channels.every(c=>!c.subscriptionId&&!(c.items||[]).length))
 }
 process.stdout.write(JSON.stringify({channels:2,eligibleEmail:true,subscribeUnsubscribe:2,legacyGatewayCompatible:true,deliveries:0}))
} catch(error) {
 console.error('Isolated reminders replay failed at',phase,error.name,String(error.message).match(/^[A-Z_]+$/)?.[0]||'')
 process.exitCode=1
} finally {
 for(const id of subscribed)try{await s.api('/me/reminders/'+id+'/stop','POST',{})}catch{}
 try{await s.logout()}catch{}
 await vite.close()
}
