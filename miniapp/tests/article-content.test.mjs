import {test} from 'node:test'
import assert from 'node:assert/strict'
import {articleId,articleParts} from '../src/core/article-content.ts'
const id='11111111-1111-4111-8111-111111111111', other='22222222-2222-4222-8222-222222222222'
test('only allowlisted scoped article-image identifiers become native image parts in original block order',()=>{
 const parts=articleParts('## 标题\n\n**前文**\n\n![配图](article-image:'+id+')\n\n后文',[id])
 assert.deepEqual(parts.map(p=>p.kind),['html','html','image','html'])
 assert.match(parts[0].html,/<h2>/);assert.match(parts[1].html,/<strong>/)
 assert.deepEqual(parts[2],{kind:'image',id,alt:'配图'})
})
test('external URLs, raw HTML, script and unknown image ids never load remote media',()=>{
 const text='![外链](https://evil.invalid/no)\n\n![未知](article-image:'+other+')\n\n<img src="https://evil.invalid/"><script>alert(1)</script>\n\n[点我](https://evil.invalid)\n\n`![代码](article-image:'+id+')`'
 const parts=articleParts(text,[id])
 assert.ok(parts.every(p=>p.kind==='html'))
 const html=parts.map(p=>p.html).join('')
 assert.doesNotMatch(html,/<img|<script|<a\s/)
 assert.match(html,/&lt;script/)
 assert.equal(articleId('../'+id),false)
})
test('duplicate images keep display position and code/table Markdown remains passive',()=>{
 const parts=articleParts('![一](article-image:'+id+')\n\n| A | B |\n| --- | --- |\n| x | y |\n\n![二](article-image:'+id+')',[id])
 assert.deepEqual(parts.map(p=>p.kind),['image','html','image'])
 assert.match(parts[1].html,/<table>/)
})
