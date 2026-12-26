import test from 'node:test'
import assert from 'node:assert/strict'
import {encodeWorkspaceLink, readWorkspaceLink} from '../src/shared/utils/workspace-link.ts'
test('workspace links require the verified farm and an allowed object page',()=>{
 const farm=crypto.randomUUID(), id=crypto.randomUUID()
 const hash=encodeWorkspaceLink('incidents',id,farm)
 assert.deepEqual(readWorkspaceLink(hash,farm),{page:'incidents',id})
 for (const other of ['',undefined,crypto.randomUUID()]) assert.equal(readWorkspaceLink(hash,other),null)
 for(const bad of [hash+'/other',hash+'?query',hash.replace('incidents','accounts'),''])assert.equal(readWorkspaceLink(bad,farm),null)
 assert.equal(encodeWorkspaceLink('incidents','new-incident',farm),'')
})
