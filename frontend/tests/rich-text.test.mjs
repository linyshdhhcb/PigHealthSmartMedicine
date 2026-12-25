import test from 'node:test'
import assert from 'node:assert/strict'
import MarkdownIt from 'markdown-it'
import { richMarkdownOptions, richMarkdownDisabledRules } from '../../shared/rich-markdown.ts'
const md = new MarkdownIt(richMarkdownOptions).disable(richMarkdownDisabledRules)
test('paragraphs, headings, marks, lists, blockquotes and tables render', () => {
  const html=md.render('## 标题\n\n**加粗** *斜体* ~~删除~~\n\n- 第一项\n- 第二项\n\n> 提示\n\n| A | B |\n| --- | --- |\n| 1 | 2 |')
  for (const tag of ['h2','strong','em','s','ul','blockquote','table']) assert.match(html,new RegExp('<'+tag+'(?:>| )'))
})
test('raw HTML and remote images never become executable or loaded elements', () => {
  const html=md.render('<script>window.pwn=1</script>\n\n<img src=x onerror=alert(1)>\n\n![image](https://example.invalid/tracker.png)\n\n[x](javascript:alert(1))\n\n<https://example.invalid>')
  assert.doesNotMatch(html,/<(?:script|img|a|iframe|svg)\b/i)
  assert.match(html,/&lt;script&gt;/)
  assert.match(html,/&lt;img/)
})
test('existing plain text, literal citation labels and line breaks remain readable', () => {
  const html=md.render('旧内容\n第二行 [D1] [S2] <参考>')
  assert.match(html,/旧内容/); assert.match(html,/<br>/); assert.match(html,/\[D1\] \[S2\]/); assert.match(html,/&lt;参考&gt;/)
})
