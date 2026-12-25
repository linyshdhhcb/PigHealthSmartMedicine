import { extensionOf, previewKind, type AttachmentSource, type PreviewKind } from '@/shared/components/attachment-preview/attachment'

export interface KnowledgeFormat { extension: string; label: string; contentType: string; previewMode: PreviewKind }
export interface KnowledgeFormatManifest { maxBytes: number; formats: KnowledgeFormat[] }

// Backend manifest is the only upload allowlist. Viewer capabilities are checked
// against it; a mismatched deployment cannot silently accept unsupported types.
export function checkKnowledgeFormats(value: KnowledgeFormatManifest): KnowledgeFormatManifest {
  if (!value || !Number.isInteger(value.maxBytes) || value.maxBytes <= 0 || value.maxBytes > 16*1024*1024 ||
    !Array.isArray(value.formats) || !value.formats.length ||
    value.formats.some(x => !/^[a-z0-9]{1,12}$/.test(x.extension) || !x.label || !x.contentType ||
      x.previewMode === 'unsupported' || previewKind(x.extension) !== x.previewMode) ||
    new Set(value.formats.map(x=>x.extension)).size !== value.formats.length)
    throw new Error('格式清单与当前前端预览能力不一致，请刷新或联系管理员')
  return value
}
export function knowledgeOriginal(path: string, name: string, extension: string, manifest?: KnowledgeFormatManifest): AttachmentSource {
  const ext = extensionOf(extension)
  const kind = manifest?.formats.find(x=>x.extension===ext)?.previewMode ?? previewKind(ext)
  const encoded = ['docx','xlsx','pptx','epub','odt'].includes(kind)
  return { path, name, extension: ext, kind,
    previewPath: kind==='unsupported' ? undefined : path + '?preview=true' + (encoded?'&encoding=base64':''),
    previewRepresentation: encoded?'preview':'binary',
  }
}

// A deployment-window compatibility contract for the already proven old API.
// Use only when the manifest endpoint does not exist (HTTP 404); never on a
// network or authorization error, and never enable new formats via fallback.
export const legacyKnowledgeFormats: KnowledgeFormatManifest = {
  maxBytes: 8*1024*1024,
  formats: [
    { extension:'pdf',label:'PDF',contentType:'application/pdf',previewMode:'pdf' },
    { extension:'md',label:'Markdown',contentType:'text/plain',previewMode:'markdown' },
    { extension:'txt',label:'纯文本',contentType:'text/plain',previewMode:'text' },
  ],
}
