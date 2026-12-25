import { Node } from '@tiptap/core'
import { VueNodeViewRenderer } from '@tiptap/vue-3'
import TrustedImageNode from './TrustedImageNode.vue'
import { imageAlt, imageIdPattern, imageMarkdown, type TrustedImages } from './trustedImages'

export const TrustedImageNodeExtension = (images: TrustedImages) => Node.create({
  name: 'trustedArticleImage', group: 'inline', inline: true, atom: true, selectable: true,
  addOptions() { return { images } },
  addAttributes() { return { id: { default: '' }, alt: { default: '文章配图' } } },
  parseHTML() { return [{ tag: 'span[data-article-image]', getAttrs: element => {
    const id = element.getAttribute('data-article-image')?.toLowerCase() || ''
    return imageIdPattern.test(id) && images.allowed(id) ? { id, alt: imageAlt(element.getAttribute('data-alt') || '文章配图') } : false
  } }] },
  renderHTML({ node }) { return ['span', { 'data-article-image': node.attrs.id, 'data-alt': node.attrs.alt }] },
  renderMarkdown(node) { return images.allowed(String(node.attrs?.id)) ? imageMarkdown(String(node.attrs?.id), String(node.attrs?.alt || '文章配图')) : '' },
  addNodeView() { return VueNodeViewRenderer(TrustedImageNode) },
})