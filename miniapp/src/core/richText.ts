import MarkdownIt from 'markdown-it'
import { richMarkdownOptions, richMarkdownDisabledRules } from '../../../shared/rich-markdown'

const renderer = new MarkdownIt(richMarkdownOptions).disable(richMarkdownDisabledRules)
export const richHtml = (value?: string | null): string => renderer.render(value ?? '')
