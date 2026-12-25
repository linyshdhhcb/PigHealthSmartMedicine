// Formats are preview capability, never upload permission.
export type PreviewKind = 'pdf' | 'markdown' | 'text' | 'image' | 'docx' | 'csv' | 'xlsx' | 'pptx' | 'epub' | 'odt' | 'rtf' | 'unsupported'
export interface AttachmentSource { path: string; previewPath?: string; previewRepresentation?: 'binary' | 'preview'; kind?: PreviewKind; initialPdfPage?: number; name: string; extension: string }

const rasterTypes: Record<string, string> = {
  png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg', gif: 'image/gif', webp: 'image/webp', bmp: 'image/bmp',
}
export function extensionOf(value: string): string {
  return value.trim().toLowerCase().split(/[./]/).pop() ?? ''
}
export function previewKind(value: string): PreviewKind {
  const ext = extensionOf(value)
  if (ext === 'pdf') return 'pdf'
  if (ext === 'md' || ext === 'markdown') return 'markdown'
  if (['txt','html','htm','xml','json','yaml','log'].includes(ext)) return 'text'
  if (ext === 'csv' || ext === 'tsv') return 'csv'
  if (ext === 'xlsx' || ext === 'pptx' || ext === 'epub' || ext === 'odt' || ext === 'rtf') return ext
  if (Object.hasOwn(rasterTypes, ext)) return 'image'
  if (ext === 'docx') return 'docx'
  return 'unsupported' // HTML, SVG, legacy Office, spreadsheets/slides, executables etc.
}
export function attachmentName(source: AttachmentSource): string {
  const ext = extensionOf(source.extension)
  const safe = source.name.replace(/[\\/:*?"<>|\u0000-\u001f]/g, '_').trim().slice(0, 160) || '附件'
  return ext && /^[a-z0-9]{1,12}$/.test(ext) && !safe.toLowerCase().endsWith('.' + ext) ? safe + '.' + ext : safe
}
export function rasterMime(extension: string): string { return rasterTypes[extensionOf(extension)] ?? '' }
export async function validateSignature(blob: Blob, kind: PreviewKind, extension: string) {
  const bytes = new Uint8Array(await blob.slice(0, 16).arrayBuffer())
  const str = (s: number, n: number) => String.fromCharCode(...bytes.slice(s, s+n))
  if (kind === 'pdf' && str(0, 5) !== '%PDF-') throw new Error('文件不是有效的 PDF 原件')
  if (['docx','xlsx','pptx','epub','odt'].includes(kind) && !(bytes[0] === 0x50 && bytes[1] === 0x4b && bytes[2] === 3 && bytes[3] === 4))
    throw new Error('文件不是有效的压缩文档原件')
  if (kind === 'image') {
    const ext = extensionOf(extension)
    const valid = ({
      png: bytes[0] === 0x89 && str(1,3) === 'PNG' && bytes[4]===13 && bytes[5]===10 && bytes[6]===26 && bytes[7]===10,
      jpg: bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255,
      jpeg: bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255,
      gif: ['GIF87a', 'GIF89a'].includes(str(0,6)),
      webp: str(0, 4) === 'RIFF' && str(8, 4) === 'WEBP',
      bmp: str(0, 2) === 'BM',
    } as Record<string, boolean>)[ext]
    if (!valid) throw new Error('图片类型与原件不一致')
  }
}
export async function decodeText(blob: Blob): Promise<string> {
  const data = new Uint8Array(await blob.arrayBuffer())
  if (data[0] === 0xff && data[1] === 0xfe) return new TextDecoder('utf-16le', { fatal: true }).decode(data)
  if (data[0] === 0xfe && data[1] === 0xff) return new TextDecoder('utf-16be', { fatal: true }).decode(data)
  try { return new TextDecoder('utf-8', { fatal: true }).decode(data) }
  catch { return new TextDecoder('gb18030', { fatal: true }).decode(data) }
}
export function downloadAttachment(blob: Blob, name: string) {
  // Never navigate the main page to untrusted content, even with a misleading media type.
  const url = URL.createObjectURL(new Blob([blob], { type: 'application/octet-stream' }))
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}
