import test from 'node:test'
import assert from 'node:assert/strict'
import { summarizeCalls } from '../src/features/ai/call-summary.ts'

test('empty history has no inferred rate',()=>assert.deepEqual(summarizeCalls([]),[]))
test('probe and real calls use independent denominators and nearest rank',()=>{
  const calls=Array.from({length:20},(_,i)=>({operation:'CHAT',outcome:i?'OK':'MODEL_TIMEOUT',inputChars:2,durationMs:20-i}))
  const result=summarizeCalls([...calls,{operation:'PROBE',outcome:'MODEL_HTTP_ERROR',durationMs:10,inputChars:0}])
  assert.deepEqual(result,[
    {operation:'CHAT',count:20,failures:1,successRate:'95.0',p95:19,inputChars:40},
    {operation:'PROBE',count:1,failures:1,successRate:'0.0',p95:10,inputChars:0},
  ])
})
