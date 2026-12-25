import { unzipSync, strFromU8 } from 'fflate'

// A conservative read-only subset of OpenXML. Do not render packages that can
// load remote relationships, contain active/embedded content, or exhaust memory.
export async function validateDocx(blob: Blob): Promise<void> {
  if (blob.size > 8 * 1024 * 1024) throw new Error('DOCX 超过安全预览大小，请下载原件')
  let total = 0, parts = 0
  const seen = new Set<string>()
  const zip = unzipSync(new Uint8Array(await blob.arrayBuffer()), { filter(file) {
    const name = file.name.toLowerCase()
    total += file.originalSize
    if (++parts > 512 || total > 32 * 1024 * 1024 || file.originalSize > 8 * 1024 * 1024 ||
        seen.has(name) || /(^\/|\\|\.\.\/|:|[\u0000-\u001f])/.test(name) ||
        /(?:vbaproject|activex|embeddings\/|oleobject|\.svg$|\.html?$|\.mht$|\.bin$)/i.test(name))
      throw new Error('DOCX 含不支持或不安全的内容，请下载原件')
    seen.add(name)
    return true
  }})
  if (!zip['[Content_Types].xml'] || !zip['word/document.xml'] || !zip['_rels/.rels'])
    throw new Error('DOCX 文件结构不完整')
  for (const [name, bytes] of Object.entries(zip)) {
    if (!/\.(xml|rels)$/i.test(name)) continue
    const xml = strFromU8(bytes)
    if (xml.includes('\u0000') || /<!\s*(DOCTYPE|ENTITY)|altChunk|oleObject|<\w*:?(?:object|instrText|fldSimple)\b|macroEnabled|ActiveX/i.test(xml))
      throw new Error('DOCX 含主动内容或字段，请下载原件')
    if (/\.rels$/i.test(name)) {
      // Entity encoding and non-UTF8 relationships are not accepted. Default
      // TargetMode is Internal; reject any other mode and URI/backslash targets.
      if (/TargetMode\s*=\s*["'](?!Internal["'])/i.test(xml) ||
          /Target\s*=\s*["'][^"']*(?:&|:|\\)[^"']*["']/i.test(xml) ||
          /Target\s*=\s*["']\s*\/\//i.test(xml))
        throw new Error('DOCX 含外部资源或链接，请下载原件')
    }
  }
}
