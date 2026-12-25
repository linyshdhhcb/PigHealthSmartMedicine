import {test} from 'node:test'
import assert from 'node:assert/strict'
import {setImmediate as flush} from 'node:timers/promises'
import {compilePage} from './page-fixture.mjs'
import {ref} from 'vue'
const id='11111111-1111-4111-8111-111111111111',img='22222222-2222-4222-8222-222222222222'
const row={id,status:'PUBLISHED',coverImageId:img,title:'Synthetic',summary:'safe',category:'疾病防控'}
async function setup(field,download=async()=>'/tmp/image') {
 const scope=ref('F'), {page,hooks}=await compilePage('articles',{'../../core/session':{
  farm:{value:{id:'farm'}},me:{value:{user:{id:'A'}}},scope,refresh:async()=>{},field,downloadArticleImage:download,describe:String,
 }})
 return {state:page.setup({},{expose(){}}),hooks,scope}
}
test('list filters unpublished, encodes query and category, pages without duplicate ids and loads authorized covers',async t=>{
 const paths=[]
 const {state,hooks}=await setup(async path=>{paths.push(path);return {items:[row,{...row,id:img,status:'DRAFT'}],total:13}})
 t.after(()=>hooks.unload())
 state.query.value='甲&乙';state.category.value='疾病防控'
 await state.search();await flush()
 assert.match(paths[0],/query=%E7%94%B2%26%E4%B9%99/);assert.match(paths[0],/page=1&size=12/)
 assert.equal(state.rows.value.length,1);assert.equal(state.coverPaths.value[id],'/tmp/image')
 await state.more();assert.match(paths[1],/page=2/);assert.equal(state.rows.value.length,1)
})
test('detail rejects drafts and cannot request arbitrary external or unknown image ids',async t=>{
 let published=false;const calls=[]
 const {state,hooks}=await setup(async()=>({...row,status:published?'PUBLISHED':'WITHDRAWN',body:'![安全](article-image:'+img+')',imageIds:[img]}),
  async(a,b)=>{calls.push([a,b]);return '/tmp/image'})
 t.after(()=>hooks.unload())
 await state.open(id);assert.match(state.error.value,/撤回/);assert.equal(state.detail.value,undefined)
 published=true;await state.open(id);await flush();assert.equal(state.detail.value.id,id)
 assert.deepEqual(calls,[[id,img]])
 state.retryImage('https://evil.invalid');state.retryImage(id);await flush();assert.equal(calls.length,1)
})
test('hide or scope change clears article content, late image cannot restore',async t=>{
 const delayed=Promise.withResolvers()
 const {state,hooks,scope}=await setup(async()=>({...row,body:'![安全](article-image:'+img+')',imageIds:[img]}),()=>delayed.promise)
 t.after(()=>hooks.unload())
 await state.open(id);hooks.hide();delayed.resolve('/tmp/private');await flush()
 assert.equal(state.detail.value,undefined);assert.deepEqual(state.imagePaths.value,{})
 scope.value='G';hooks.show();await flush();assert.equal(state.detail.value,undefined)
})
test('list failure remains retryable, successful empty response clearly distinguished',async t=>{
 let fail=true
 const {state,hooks}=await setup(async()=>{if(fail)throw Error('offline');return {items:[],total:0}})
 t.after(()=>hooks.unload());await state.search();assert.match(state.error.value,/offline/);assert.equal(state.loaded.value,false)
 fail=false;await state.search();assert.equal(state.loaded.value,true);assert.equal(state.rows.value.length,0)
})
