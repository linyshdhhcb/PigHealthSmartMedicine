import {test} from 'node:test'
import assert from 'node:assert/strict'
import {ref} from 'vue'
import {setImmediate as flush} from 'node:timers/promises'
import {compilePage} from './page-fixture.mjs'
import {normalizeProfile,safeAvatarData,validEmail,validateAvatarFile,profileForm} from '../src/core/profile.ts'
const profile={accountId:'A',login:'synthetic',displayName:'测试',realName:'',phone:'',email:'old@example.invalid',
 emailVerifiedAt:null,bio:'',avatarData:null,rowVersion:1,updatedAt:null,emailVerificationEnabled:true}
test('personal profile respects server field constraints, verified address cannot be overwritten in save',()=>{
 assert.equal(normalizeProfile({...profileForm(profile),email:'other@example.invalid'},profile).email,profile.email)
 assert.equal(normalizeProfile({...profileForm(profile),email:' Other@Example.invalid '},{...profile,emailVerificationEnabled:false}).email,'other@example.invalid')
 for(const form of [{phone:'abc'},{displayName:'x'.repeat(49)},{bio:'a\u0000'},{realName:'x\ny'}])
  assert.throws(()=>normalizeProfile({...profileForm(profile),...form},profile))
 assert.equal(validEmail('a..b@example.invalid'),false);assert.equal(validEmail('a@-example.invalid'),false)
})
test('avatar data and upload allow only bounded PNG or JPEG and finite dimensions',()=>{
 assert.ok(safeAvatarData('data:image/png;base64,iVBORw0KGgoAAA='))
 for(const value of ['https://evil.invalid','data:image/svg+xml;base64,iVBORw0KGgo','data:image/png;base64,invalid','data:image/png;base64,iVBORw0KGgo'+'A'.repeat(350000)]) assert.equal(safeAvatarData(value),null)
 validateAvatarFile(2048,{type:'jpeg',width:200,height:300})
 for(const image of [{type:'svg',width:1,height:1},{type:'png',width:4000,height:4000},{type:'png',width:NaN,height:20}])
  assert.throws(()=>validateAvatarFile(2048,image))
 assert.throws(()=>validateAvatarFile(2*1024*1024+1,{type:'png',width:1,height:1}))
})
async function setup(overrides={}) {
 const stateScope=ref('F'), stateProfile=ref({...profile}), calls=[], toasts=[]
 const {page,hooks}=await compilePage('profile',{'../../core/session':{
  me:{value:{user:{id:'A'}}},scope:stateScope,profile:stateProfile,refresh:async()=>{},loadProfile:async()=>stateProfile.value,
  saveProfile:async(form,p)=>{calls.push(['save',form,p.rowVersion]);return {...p,...form,rowVersion:p.rowVersion+1}},
  uploadProfileAvatar:async(p,active)=>{assert.equal(active(),true);calls.push(['upload',p.rowVersion]);return {...p,rowVersion:p.rowVersion+1,avatarData:'data:image/png;base64,iVBORw0KGgoAAA='}},
  removeProfileAvatar:async p=>{calls.push(['remove',p.rowVersion]); return {...p,rowVersion:p.rowVersion+1,avatarData:null}},
  api:async(path,method,body)=>{calls.push([path,method,body]);return {expiresInSeconds:300,retryAfterSeconds:60}},
  verifyProfileEmail:async(email,code)=>{calls.push(['verify',email,code]);return {...profile,email,emailVerifiedAt:'2026-12-25T00:00:00Z',rowVersion:2}},
  describe:String,...overrides,
 }})
 globalThis.uni={showToast:toast=>toasts.push(toast.title),showModal:async()=>({confirm:true})}
 const state=page.setup({},{expose(){}})
 await state.reload()
 return {state,hooks,stateScope,stateProfile,calls,toasts}
}
test('profile editing, real avatar version, removal and refreshing data', async t=>{
 const {state,hooks,calls}=await setup();t.after(()=>{hooks.unload();delete globalThis.uni})
 state.form.value.displayName='新昵称';state.save();await flush();assert.equal(calls[0][0],'save')
 state.choose();await flush();assert.match(state.current.value.avatarData,/^data:image\/png/)
 state.removeAvatar();await flush();assert.equal(state.current.value.avatarData,null)
 assert.deepEqual(calls.map(c=>[c[0],c[0]==='save'?c[2]:c[1]]),[['save',1],['upload',2],['remove',3]])
})
test('email disabled never sends; delivery failure never claims success or starts countdown',async t=>{
 const {state,hooks,calls,toasts}=await setup({loadProfile:async()=>({...profile,emailVerificationEnabled:false})});t.after(()=>{hooks.unload();delete globalThis.uni})
 state.candidate.value='new@example.invalid';state.requestCode();await flush();assert.equal(calls.length,0);assert.equal(state.remaining.value,0);assert.equal(toasts.length,0)
})
test('email challenge response starts actual countdown, background mail-app return retains challenge but clears code; verify updates bound email',async t=>{
 const {state,hooks,calls,toasts}=await setup();t.after(()=>{hooks.unload();delete globalThis.uni})
 state.candidate.value='new@example.invalid';await flush();state.requestCode();await flush()
 assert.equal(state.sentFor.value,'new@example.invalid');assert.ok(state.remaining.value>=59);assert.equal(state.canRequest.value,false)
 assert.ok(toasts.includes('验证码已发送'))
 state.code.value='123456';hooks.hide();assert.equal(state.code.value,'');assert.equal(state.current.value,undefined)
 hooks.show();await flush();assert.equal(state.sentFor.value,'new@example.invalid');state.code.value='123456';assert.equal(state.canVerify.value,true)
 state.verify();await flush();assert.equal(state.current.value.email,'new@example.invalid');assert.equal(state.sentFor.value,'')
 assert.ok(calls.some(c=>c[0]==='verify'));assert.ok(toasts.includes('邮箱验证成功'))
})
test('email delivery error stays unsent and changing target clears original challenge',async t=>{
 let fail=true;const {state,hooks,toasts}=await setup({api:async()=>{if(fail)throw Error('EMAIL_DELIVERY_FAILED');return {expiresInSeconds:300,retryAfterSeconds:60}}})
 t.after(()=>{hooks.unload();delete globalThis.uni});state.candidate.value='new@example.invalid';await flush();state.requestCode();await flush()
 assert.match(state.error.value,/EMAIL_DELIVERY_FAILED/);assert.equal(state.remaining.value,0);assert.equal(state.sentFor.value,'');assert.equal(toasts.length,0)
 fail=false;state.requestCode();await flush();state.candidate.value='changed@example.invalid';await flush();state.code.value='123456'
 assert.equal(state.sentFor.value,'');assert.equal(state.canVerify.value,false);assert.ok(state.remaining.value>0)
})
test('scope change clears profile, challenge, cooldown and prevents late response after account change',async t=>{
 const pending=Promise.withResolvers();const {state,hooks,stateScope}=await setup({api:()=>pending.promise})
 t.after(()=>{hooks.unload();delete globalThis.uni});state.candidate.value='new@example.invalid';await flush();state.requestCode();await flush()
 stateScope.value='G';pending.resolve({expiresInSeconds:300,retryAfterSeconds:60});await flush()
 assert.equal(state.current.value,undefined);assert.equal(state.remaining.value,0);assert.equal(state.sentFor.value,'')
})
