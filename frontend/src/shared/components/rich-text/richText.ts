import MarkdownIt from 'markdown-it'
import { richMarkdownOptions, richMarkdownDisabledRules } from '../../../../../shared/rich-markdown'

const renderer = new MarkdownIt(richMarkdownOptions).disable(richMarkdownDisabledRules)
export function richHtml(value: string | null | undefined): string {
  return renderer.render(value ?? '')
}
