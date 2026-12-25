import MarkdownIt from 'markdown-it'
import { richMarkdownOptions, richMarkdownDisabledRules } from '../../../shared/rich-markdown.ts'

import { articleId } from './article-id.ts'
export { articleId } from './article-id.ts'
export const articleCategories = ['疾病防控', '饲养管理', '生物安全', '营养健康', '兽医科普', '其他']
export type ArticleSummary = {
  id: string; title: string; category: string; summary: string; source: string
  status: string; updatedAt: string; publishedAt?: string | null; rowVersion: number
  coverImageId?: string | null
}
export type ArticleDetail = ArticleSummary & { body: string; imageIds?: string[] }
export type ArticlePart = { kind: 'html'; html: string } | { kind: 'image'; id: string; alt: string }

// Only this reader enables the image Markdown rule. Actual approved images are
// displayed by a separate native image element, never by rich-text or a remote URL.
const md = new MarkdownIt(richMarkdownOptions).disable(richMarkdownDisabledRules.filter(rule => rule !== 'image'))
const imageId = (src: unknown) => {
  const value = typeof src === 'string' ? src.match(/^article-image:([0-9a-f-]+)$/i)?.[1] : undefined
  return articleId(value) ? value : undefined
}
md.validateLink = src => !!imageId(src)
md.renderer.rules.image = () => ''
type Token = ReturnType<typeof md.parse>[number]

export function articleParts(body: string, allowedIds: string[] = []): ArticlePart[] {
  const allowed = new Set(allowedIds.filter(articleId))
  const parts: ArticlePart[] = [], tokens = md.parse(body, {})
  let depth = 0, group: Token[] = []
  function emit() {
    const images: ArticlePart[] = []
    for (const token of group) {
      for (const child of token.children || []) {
        if (child.type !== 'image') continue
        const id = imageId(child.attrGet('src'))
        if (id && allowed.has(id)) images.push({ kind: 'image', id, alt: child.content || '文章配图' })
      }
    }
    const html = md.renderer.render(group, md.options, {}).trim()
    // Standalone image paragraphs do not leave an empty rich-text node.
    if (html && html.replace(/<p>\s*<\/p>/g, '').trim()) parts.push({ kind: 'html', html })
    parts.push(...images)
    group = []
  }
  for (const token of tokens) {
    group.push(token); depth += token.nesting
    if (!depth) emit()
  }
  if (group.length) emit()
  return parts
}
