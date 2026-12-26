import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'

test('扫码只按本场精确耳标回查，不打开链接，切后台后丢弃回调',async t=>{
  const requests=[]
  const {page,hooks}=await compilePage('animals',{
    '../../core/session':{scope:{value:'F'},farm:{value:{}},refresh:async()=>{},describe:String,
      field:async path=>{
        requests.push(path)
        return path==='/animals'?[{id:'a',earTag:'001'}]:{id:'a'}
      }},
  })
  let camera
  globalThis.uni={scanCode: opts=>{camera=opts},showToast:()=>{}}
  t.after(()=>{delete globalThis.uni})
  const state=page.setup({},{expose(){}})
  await hooks.show()
  for(const result of ['1','https://example.invalid/001','001']){
    state.scan()
    assert.equal(camera.onlyFromCamera,true)
    camera.success({result})
    camera.complete()
    await flush()
  }
  assert.deepEqual(requests,['/animals','/animals/a'])
  await hooks.show()
  state.scan()
  hooks.hide()
  camera.success({result:'001'})
  await flush()
  assert.deepEqual(requests,['/animals','/animals/a','/animals'])
})
