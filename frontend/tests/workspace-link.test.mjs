import test from 'node:test'
import assert from 'node:assert/strict'
import {centerReturn, encodeWorkspaceLink, readWorkspaceLink} from '../src/shared/utils/workspace-link.ts'
test('returning to the inbox accepts only matching, non-sensitive list filters',()=>{
  const target=encodeWorkspaceLink('incidents',crypto.randomUUID(),crypto.randomUUID())
  const filter={tab:'notifications',status:'UNREAD',dueBefore:'2026-12-01T12:00:00Z'}
  const saved={...filter,target,cursor:'omit',actor:'omit'}
  assert.deepEqual(centerReturn(saved,target),filter)
  for(const bad of [{tab:'audit-events'},{status:'PENDING'},{target:''},{dueBefore:'invalid'}])
    assert.equal(centerReturn({...saved,...bad},target),undefined)
})
test('workspace links require the verified farm and an allowed object page',()=>{
 const farm=crypto.randomUUID(), id=crypto.randomUUID()
 const hash=encodeWorkspaceLink('incidents',id,farm)
 assert.deepEqual(readWorkspaceLink(hash,farm),{page:'incidents',id})
 for (const other of ['',undefined,crypto.randomUUID()]) assert.equal(readWorkspaceLink(hash,other),null)
 for(const bad of [hash+'/other',hash+'?query',hash.replace('incidents','accounts'),''])assert.equal(readWorkspaceLink(bad,farm),null)
 assert.equal(encodeWorkspaceLink('incidents','new-incident',farm),'')
})
