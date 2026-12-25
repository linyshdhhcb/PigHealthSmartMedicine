// Explicit local synthetic QA only. The real miniapp session handles all HTTP
// after substituting a QA bearer for WeChat's external code exchange.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { randomUUID } from 'node:crypto'
import { setTimeout as pause } from 'node:timers/promises'
import { createServer } from 'vite'
assert.equal(process.env.PIGHEALTH_QA_ARTICLE_PROFILE_REPLAY,'true')
const fixture=JSON.parse(readFileSync(0,'utf8'))
assert.equal(fixture.port,18087)
assert.equal(fixture.login,'stockpeerrxstock1226')
assert.equal(fixture.email,'miniapp-profile@example.invalid')
assert.ok(fixture.farm && fixture.publishedId && fixture.draftId && Array.isArray(fixture.imageIds) && fixture.imageIds.length)
const origin='http://127.0.0.1:'+fixture.port
const vite=await createServer({configFile:false,envFile:false,logLevel:'silent',
 define:{'import.meta.env.VITE_API_ORIGIN':JSON.stringify(origin)},server:{middlewareMode:true,hmr:false,watch:null},optimizeDeps:{noDiscovery:true}})
const s=await vite.ssrLoadModule('/src/core/session.ts')
const parser=await vite.ssrLoadModule('/src/core/article-content.ts')
const profileModel=await vite.ssrLoadModule('/src/core/profile.ts')
const storage=new Map(), downloaded=[]
const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64')
let phase='setup',webToken='',webSessionId=''
async function real(path,method='GET',body,headers={}) {
 const res=await fetch(origin+'/api/v1'+path,{method,headers:{'Content-Type':'application/json',...headers},body:body===undefined?undefined:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(10000)})
 const text=await res.text();return {statusCode:res.status,data:text?JSON.parse(text):null}
}
async function sign() {
 const result=await real('/auth/sessions','POST',{login:fixture.login,password:fixture.password,deviceKey:'isolated-article-profile-'+randomUUID()},
  {'X-Context-Version':'1','Idempotency-Key':randomUUID()})
 assert.equal(result.statusCode,201);assert.equal(typeof result.data.accessToken,'string');return result.data.accessToken
}
function bytesValid(buffer,type) {
 return type.includes('image/png') && buffer.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10])) ||
  type.includes('image/jpeg') && buffer[0]===255 && buffer[1]===216
}
globalThis.uni={
 getStorageSync:k=>storage.get(k),setStorageSync:(k,v)=>storage.set(k,v),getStorageInfoSync:()=>({keys:[...storage.keys()]}),removeStorageSync:k=>storage.delete(k),
 login:async()=>({code:'isolated-fixture'}),
 request:async({url,method,header,data})=>{
  const address=new URL(url);assert.equal(address.origin,origin)
  if(address.pathname==='/api/v1/auth/wechat-sessions')return {statusCode:201,data:{accessToken:await sign()}}
  const res=await fetch(url,{method,headers:header,body:data,redirect:'error',signal:AbortSignal.timeout(10000)})
  const text=await res.text();return {statusCode:res.status,data:text?JSON.parse(text):null}
 },
 downloadFile:async({url,header})=>{
  assert.equal(new URL(url).origin,origin)
  const res=await fetch(url,{headers:header,redirect:'error',signal:AbortSignal.timeout(10000)})
  if(!res.ok)return {statusCode:res.status,tempFilePath:''}
  const bytes=Buffer.from(await res.arrayBuffer()),type=res.headers.get('content-type')||''
  assert.ok(bytesValid(bytes,type));downloaded.push({type,size:bytes.length})
  return {statusCode:res.status,tempFilePath:'wxfile://qa-'+randomUUID()}
 },
 chooseImage:async()=>({tempFilePaths:['wxfile://qa-avatar.png'],tempFiles:[{size:png.length}]}),
 getImageInfo:async()=>({type:'png',width:1,height:1}),
 uploadFile:async({url,header,name,filePath})=>{
  assert.equal(new URL(url).origin,origin);assert.equal(filePath,'wxfile://qa-avatar.png')
  const data=new FormData();data.append(name,new Blob([png],{type:'image/png'}),'qa-avatar.png')
  const res=await fetch(url,{method:'POST',headers:header,body:data,redirect:'error',signal:AbortSignal.timeout(10000)})
  return {statusCode:res.status,data:await res.text()}
 },
}
try {
 phase='login and farm'
 await s.login();if(s.farm.value?.id!==fixture.farm)await s.select(fixture.farm)
 phase='published list and authorized article'
 const detail=await s.field('/articles/'+fixture.publishedId)
 assert.equal(detail.id,fixture.publishedId);assert.equal(detail.status,'PUBLISHED')
 const query=encodeURIComponent(detail.title)
 const list=await s.field('/articles?query='+query+'&page=1&size=12')
 assert.ok(list.items.some(row=>row.id===detail.id));assert.ok(list.items.every(row=>row.status==='PUBLISHED'))
 const parts=parser.articleParts(detail.body,detail.imageIds)
 const ids=new Set(parts.filter(p=>p.kind==='image').map(p=>p.id))
 if(detail.coverImageId)ids.add(detail.coverImageId)
 assert.ok(parts.some(p=>p.kind==='image'));assert.ok(detail.coverImageId)
 for(const id of fixture.imageIds)assert.ok(ids.has(id))
 for(const id of ids)await s.downloadArticleImage(detail.id,id)
 assert.equal(downloaded.length,ids.size)
 await assert.rejects(s.field('/articles/'+fixture.draftId),e=>e.status===404)
 await assert.rejects(s.downloadArticleImage(fixture.draftId,fixture.draftImageId||fixture.imageIds[0]))
 await assert.rejects(s.downloadArticleImage(detail.id,randomUUID()))
 phase='profile read and update'
 const original=await s.loadProfile()
 const form={...profileModel.profileForm(original),displayName:'小程序合成资料验收',realName:'合成姓名',phone:'+00 12345',bio:'仅本地隔离QA'}
 const changed=await s.saveProfile(form,original)
 assert.equal(changed.displayName,form.displayName);assert.equal(changed.rowVersion,original.rowVersion+1)
 await assert.rejects(s.saveProfile(form,original),e=>[409,412].includes(e.status))
 phase='real avatar multipart'
 const withAvatar=await s.uploadProfileAvatar(changed,()=>true)
 assert.ok(profileModel.safeAvatarData(withAvatar.avatarData))
 assert.equal(withAvatar.rowVersion,changed.rowVersion+1)
 phase='independent session cross-device read'
 webToken=await sign()
 const webHeaders={Authorization:'Bearer '+webToken,'X-Context-Version':'1','Idempotency-Key':randomUUID()}
 const webMe=await real('/me','GET',undefined,webHeaders)
 assert.equal(webMe.statusCode,200);webSessionId=webMe.data.user.sessionId
 webHeaders['X-Context-Version']=String(webMe.data.user.contextVersion)
 const cross=await real('/me/profile','GET',undefined,webHeaders)
 assert.equal(cross.statusCode,200);assert.equal(cross.data.displayName,form.displayName);assert.equal(cross.data.avatarData,withAvatar.avatarData)
 phase='email local SMTP only'
 assert.equal(withAvatar.emailVerificationEnabled,true)
 const sinkCode=()=>{try {const data=JSON.parse(readFileSync(fixture.smtpCodes,'utf8'));return data[fixture.email]}catch{return undefined}}
 const oldCode=sinkCode()
 const delivery=await s.api('/me/profile/email/code','POST',{email:fixture.email})
 assert.equal(delivery.expiresInSeconds,300);assert.equal(delivery.retryAfterSeconds,60)
 let code
 for(let i=0;i<50;i++){const next=sinkCode();if(typeof next==='string'&&/^\d{6}$/.test(next)&&next!==oldCode){code=next;break}await pause(200)}
 assert.ok(code,'local synthetic code not received')
 const verified=await s.verifyProfileEmail(fixture.email,code)
 assert.equal(verified.email,fixture.email);assert.ok(verified.emailVerifiedAt)
 const actual=await real('/me/profile','GET',undefined,webHeaders)
 assert.equal(actual.data.email,fixture.email);assert.ok(actual.data.emailVerifiedAt)
 phase='clear avatar'
 const cleared=await s.removeProfileAvatar(verified);assert.equal(cleared.avatarData,null)
 const final=await real('/me/profile','GET',undefined,webHeaders)
 assert.equal(final.data.avatarData,null);assert.ok(final.data.emailVerifiedAt)
 process.stdout.write(JSON.stringify({published:true,images:downloaded.length,unpublishedDenied:true,profileVersion:final.data.rowVersion,avatarCrossSession:true,verifiedLocalEmail:true,avatarRemoved:true}))
} catch(error) {
 console.error('Isolated article/profile replay failed at',phase,error.name,String(error.message).match(/^[A-Z_]+$/)?.[0]||'')
 process.exitCode=1
} finally {
 try{await s.logout()}catch{}
 if(webSessionId&&webToken)try{await real('/me/sessions/'+webSessionId,'DELETE',undefined,{Authorization:'Bearer '+webToken,'X-Context-Version':'1','Idempotency-Key':randomUUID()})}catch{}
 await vite.close()
}
