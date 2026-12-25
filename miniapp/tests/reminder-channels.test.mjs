import {test} from 'node:test'
import assert from 'node:assert/strict'
import {reminderChannels,deliveryLabel,mayRetry} from '../src/core/reminder-channels.ts'
const gateway={channel:'GATEWAY',configured:true,eligible:true,subscriptionId:'g',items:[]}
const email={channel:'EMAIL',configured:true,eligible:false,subscriptionId:null,items:[]}
test('legacy gateway preserved; server channels ordered, no invented email access',()=>{
 assert.deepEqual(reminderChannels({configured:true,subscriptionId:'g',items:[]}),[gateway])
 assert.deepEqual(reminderChannels({configured:true,channels:[email,gateway]}),[gateway,email])
 assert.deepEqual(reminderChannels(),[])
})
test('unknown result never retryable, accepted not claimed read; eligibility and service gate retry',()=>{
 const failed={id:'a',state:'FAILED',retries:0,retryable:true}
 assert.equal(mayRetry(gateway,failed),true)
 assert.equal(mayRetry(gateway,{...failed,lastError:'UNKNOWN'}),false)
 assert.equal(mayRetry(gateway,{...failed,retryable:false}),false)
 assert.equal(mayRetry({...email,subscriptionId:'e'},failed),false)
 assert.equal(mayRetry({...gateway,configured:false},failed),false)
 assert.equal(mayRetry(gateway,{...failed,state:'SENT'}),false)
 assert.match(deliveryLabel({...failed,lastError:'UNKNOWN'}),/未知/)
 assert.match(deliveryLabel({...failed,state:'SENT'}),/非已读/)
})
