import MarkdownIt from 'markdown-it'
import { richMarkdownOptions } from '../../../../../shared/rich-markdown.ts'

export const imageIdPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export const trustedImageId = (src: unknown) => typeof src === 'string' && src.startsWith('article-image:') && imageIdPattern.test(src.slice(14)) ? src.slice(14).toLowerCase() : null
export const imageAlt = (value: string) => value.replace(/[\[\]()\\\r\n]/g, ' ').trim().slice(0, 240)
export const imageMarkdown = (id: string, alt: string) => imageIdPattern.test(id) ? `![${imageAlt(alt)}](article-image:${id.toLowerCase()})` : ''
export interface TrustedImages {
  allowed: (id: string) => boolean
  url: (id: string) => string | undefined
}
const renderer = new MarkdownIt(richMarkdownOptions).disable(['link', 'autolink', 'reference'])
// The image rule is isolated to this opt-in article renderer. An external URL,
// raw markup, SVG or arbitrary image node never becomes a network request.
export function trustedImageHtml(value: string | null | undefined, images: TrustedImages, editor = false): string {
  const env = { images, editor }
  return renderer.render(value ?? '', env)
}
renderer.renderer.rules.image = (tokens, idx, _options, env) => {
  const token = tokens[idx]!
  const escape = renderer.utils.escapeHtml
  const id = trustedImageId(token.attrGet('src'))
  const alt = imageAlt(token.content || '文章配图')
  const label = escape(alt || '文章配图')
  const config = env?.images as TrustedImages | undefined
  if (!id || !config?.allowed(id)) return `<span class="mz-article-image-missing">[图片不可用：${label}]</span>`
  if (env?.editor) return `<span data-article-image="${id}" data-alt="${label}"></span>`
  const url = config.url(id)
  if (!url?.startsWith('blob:')) return `<span class="mz-article-image-missing">图片暂不可用 · ${label}</span>`
  return `<span class="mz-article-image"><img src="${escape(url)}" alt="${label}" loading="lazy" decoding="async" /><span>${label}</span></span>`
}
// Clipboard HTML enters an inert template, then becomes only the schema's
// passive formatting tags. No pasted src/href/style or forged image node survives.
export function trustedPasteHtml(html: string, images: TrustedImages): string {
  const template = document.createElement('template'); template.innerHTML=html
  const safe = new Set(['P','DIV','SPAN','BR','H1','H2','H3','B','STRONG','I','EM','S','DEL','BLOCKQUOTE','UL','OL','LI','TABLE','THEAD','TBODY','TR','TH','TD'])
  for (const element of Array.from(template.content.querySelectorAll('*'))) {
    if (!safe.has(element.tagName)) {
      if (['SCRIPT','STYLE','IMG','SVG','IFRAME','OBJECT','EMBED','VIDEO','AUDIO','SOURCE','LINK','META'].includes(element.tagName)) element.remove()
      else element.replaceWith(...Array.from(element.childNodes))
      continue
    }
    const id = element.getAttribute('data-article-image') || ''
    const alt = element.getAttribute('data-alt') || ''
    for (const attr of Array.from(element.attributes)) element.removeAttribute(attr.name)
    if (element.tagName==='SPAN' && imageIdPattern.test(id) && images.allowed(id)) {
      element.setAttribute('data-article-image',id); element.setAttribute('data-alt',imageAlt(alt))
    }
  }
  return template.innerHTML
}