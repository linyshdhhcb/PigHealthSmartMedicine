// The only supported rich-document format is restricted Markdown. Keep raw HTML,
// clickable links and externally loaded images disabled for both Web and WeChat.
export const richMarkdownOptions = { html: false, breaks: true, linkify: false, typographer: false } as const
export const richMarkdownDisabledRules = ['image', 'link', 'autolink', 'reference']
