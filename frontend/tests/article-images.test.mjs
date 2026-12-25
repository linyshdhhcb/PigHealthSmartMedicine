import test from 'node:test'
import assert from 'node:assert/strict'
import { trustedImageHtml, trustedImageId, imageMarkdown, imageAlt } from '../src/shared/components/rich-text/trustedImages.ts'
const id='12345678-1234-1234-1234-123456789abc'
const images={allowed:value=>value===id,url:()=> 'blob:http://localhost/authorized'}
test('only approved article UUID references render local Blob images; editor nodes never use network URLs',()=>{
  const md=imageMarkdown(id,'猪舍图片 <caption>')
  assert.equal(trustedImageId(`article-image:${id}`),id)
  const read=trustedImageHtml(md,images)
  assert.match(read, /<img src="blob:http:\/\/localhost\/authorized"/)
  assert.match(read,/&lt;caption&gt;/)
  const ed=trustedImageHtml(md,images,true)
  assert.match(ed,new RegExp(`data-article-image="${id}"`));assert.doesNotMatch(ed,/<img|src=/)
  assert.doesNotMatch(trustedImageHtml(md,{...images,allowed:()=>false}),/<img/)
})
test('external URLs, raw HTML, forged IDs and arbitrary URL resolver values are inert',()=>{
  const input=`![remote](https://evil.invalid/pixel.png)\n![data](data:image/png;base64,aaa)\n<img src=x onerror=alert(1)>\n![forged](article-image:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa)\n[link](https://evil.invalid)\n${imageMarkdown(id,'\" onclick=\"alert(1)')}`
  const html=trustedImageHtml(input,{...images,url:()=> 'https://evil.invalid/steal'})
  assert.doesNotMatch(html,/<(?:img|script|a|svg|iframe)\b/i)
  assert.match(html,/&lt;img/)
  assert.equal(imageMarkdown('broken','alt'),'');assert.equal(imageAlt('x]\n(hey)'), 'x   hey')
})