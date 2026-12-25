import { unzipSync } from 'fflate'
import { decodeText, extensionOf, rasterMime, validateSignature } from './attachment.ts'

export interface Grid { headers: string[]; rows: Record<string, string>[] }
export interface Section { title: string; lines: string[]; images: string[] }
export type Archive = Record<string, Uint8Array>
const LIMIT = 8 * 1024 * 1024

export async function readArchive(file: Blob): Promise<Archive> {
  if (file.size > LIMIT) throw new Error('压缩文档超过预览大小限制')
  let size = 0, entries = 0
  const seen = new Set<string>()
  const files = unzipSync(new Uint8Array(await file.arrayBuffer()), { filter(item) {
    const name = item.name
    size += item.originalSize
    if (++entries > 1024 || size > 64 * 1024 * 1024 || item.originalSize > 16 * 1024 * 1024 ||
        seen.has(name.toLowerCase()) || /(^|\/)(__proto__|prototype|constructor)(\/|$)/i.test(name) || /(^\/|\\|(^|\/)\.\.?(\/|$)|:|[\u0000-\u001f])/.test(name) ||
        /(?:vbaProject|activex\/|embeddings\/|oleObject|\.exe$|\.dll$)/i.test(name))
      throw new Error('压缩文档含不支持或不安全的内容')
    seen.add(name.toLowerCase())
    return true
  } })
  if (Object.values(files).reduce((sum, a) => sum + a.length, 0) > 64 * 1024 * 1024)
    throw new Error('文档解压内容超过预览限制')
  return files
}
function xml(files: Archive, path: string): XMLDocument {
  const bytes = files[path]
  if (!bytes) throw new Error('原件缺少必要结构：' + path)
  const text = new TextDecoder('utf-8', { fatal: true }).decode(bytes)
  if (text.includes('\u0000') || /<!\s*(DOCTYPE|ENTITY)/i.test(text)) throw new Error('不允许外部 XML 实体或 DTD')
  const doc = new DOMParser().parseFromString(text, 'application/xml')
  if (doc.getElementsByTagName('parsererror').length) throw new Error('原件 XML 格式无法安全解析')
  return doc
}
const nodes = (parent: Document | Element, name: string) => Array.from(parent.getElementsByTagNameNS('*', name))
const text = (el?: Element) => el?.textContent ?? ''
const attr = (el: Element, name: string) => el.getAttribute(name) ?? ''
const relId = (el: Element, name = 'id') => el.getAttributeNS('http://schemas.openxmlformats.org/officeDocument/2006/relationships', name) || el.getAttribute('r:' + name) || ''
function resolvePath(base: string, target: string): string {
  let value: string
  try { value = decodeURIComponent(target.split('#')[0] ?? '') } catch { throw new Error('原件引用路径无效') }
  if (!value || /[:\\\u0000-\u001f]/.test(value) || value.startsWith('//')) throw new Error('禁止外部资源路径')
  const parts = value.startsWith('/') ? [] : base.split('/').slice(0, -1)
  for (const part of value.replace(/^\//, '').split('/')) {
    if (!part || part === '.') continue
    if (part === '..') {
      if (!parts.length) throw new Error('原件包含越界路径')
      parts.pop()
    } else parts.push(part)
  }
  return parts.join('/')
}
function relationships(files: Archive, path: string): Map<string, string> {
  const parts = path.split('/')
  const name = parts.pop()
  const rels = [...parts, '_rels', name + '.rels'].join('/')
  if (!files[rels]) return new Map()
  const result = new Map<string, string>()
  for (const item of nodes(xml(files, rels), 'Relationship')) {
    if (attr(item, 'TargetMode').toLowerCase() === 'external') continue
    const target = attr(item, 'Target')
    if (target) result.set(attr(item, 'Id'), resolvePath(path, target))
  }
  return result
}
const cellLimit = 500_000
function gridFromRows(rows: string[][]): Grid {
  const width = Math.max(1, rows.reduce((max, row) => Math.max(max, row.length), 0))
  if (width > 2048 || rows.length * width > 2_000_000) throw new Error('表格过大，请下载原件查看完整数据')
  const headers = Array.from({ length: width }, (_, i) => columnName(i))
  return { headers, rows: rows.map(row => Object.fromEntries(row.map((v, i) => [headers[i]!, v]))) }
}
function columnName(index: number): string {
  let s = '', n = index + 1
  while (n) { n--; s = String.fromCharCode(65 + n % 26) + s; n = Math.floor(n / 26) }
  return s
}
function columnIndex(value: string): number {
  let n = 0
  for (const c of value) n = n * 26 + c.charCodeAt(0) - 64
  return n - 1
}
export function parseDelimited(value: string, delimiter: ',' | '\t'): Grid {
  const rows: string[][] = []
  let row: string[] = [], field = '', quoted = false, cells = 0
  const push = () => { if (++cells > cellLimit) throw new Error('表格单元格过多，请下载完整原件'); row.push(field); field = '' }
  for (let i = 0; i < value.length; i++) {
    const c = value[i]!
    if (quoted) {
      if (c === '"') {
        if (value[i + 1] === '"') { field += '"'; i++ } else quoted = false
      } else field += c
    } else if (c === '"' && !field) quoted = true
    else if (c === delimiter) push()
    else if (c === '\n' || c === '\r') {
      if (c === '\r' && value[i + 1] === '\n') i++
      push(); rows.push(row); row = []
    } else field += c
  }
  if (quoted) throw new Error('表格引号不完整，请下载原件核对')
  if (row.length || field || !rows.length) { push(); rows.push(row) }
  return gridFromRows(rows)
}
export function workbook(files: Archive): { title: string; path: string }[] {
  const path = 'xl/workbook.xml'
  const rels = relationships(files, path)
  return nodes(xml(files, path), 'sheet').map(el => ({ title: attr(el, 'name'), path: rels.get(relId(el)) ?? '' })).filter(x => x.path && files[x.path])
}
export function spreadsheet(files: Archive, path: string): Grid {
  const shared = files['xl/sharedStrings.xml'] ? nodes(xml(files, 'xl/sharedStrings.xml'), 'si')
    .map(item => nodes(item, 't').map(el => text(el)).join('')) : []
  const doc = xml(files, path), rows: Record<string, string>[] = [], headers = new Set<string>()
  let cellCount = 0
  for (const src of nodes(doc, 'row')) {
    const row: Record<string, string> = {}
    let index = 0
    for (const c of nodes(src, 'c')) {
      if (++cellCount > cellLimit) throw new Error('工作表单元格过多，请下载原件')
      const col = /^[A-Z]{1,3}/.exec(attr(c, 'r'))?.[0] ?? columnName(index)
      index = columnIndex(col) + 1
      headers.add(col)
      const v = text(nodes(c, 'v')[0]), type = attr(c, 't'), formula = text(nodes(c, 'f')[0])
      row[col] = type === 's' ? (shared[Number(v)] ?? '') : type === 'inlineStr' ? nodes(c, 't').map(el => text(el)).join('')
        : type === 'b' ? (v === '1' ? 'TRUE' : 'FALSE') : v || (formula ? '=' + formula : '')
    }
    row.__row = attr(src, 'r') || String(rows.length + 1)
    rows.push(row)
  }
  return { headers: [...headers].sort((a, b) => columnIndex(a) - columnIndex(b)), rows }
}
function raster(path: string) { return Boolean(rasterMime(extensionOf(path))) }
function readParagraphs(parent: Document | Element): string[] {
  const result: string[] = []
  for (const p of nodes(parent, 'p')) {
    const run = nodes(p, 't')
    const s = (run.length ? run.map(x => text(x)).join('') : text(p)).trim()
    if (s) result.push(s)
  }
  return result
}
export function slides(files: Archive): Section[] {
  const path = 'ppt/presentation.xml', rels = relationships(files, path)
  const list = nodes(xml(files, path), 'sldId').map(el => rels.get(relId(el))).filter((x): x is string => Boolean(x))
  return list.map((slide, i) => {
    const doc = xml(files, slide), slideRels = relationships(files, slide)
    const lines = readParagraphs(doc)
    const images = nodes(doc, 'blip').map(x => slideRels.get(relId(x, 'embed')) ?? '').filter(x => raster(x) && files[x])
    return { title: '幻灯片 ' + (i + 1), lines, images: [...new Set(images)] }
  })
}
function readableSections(doc: XMLDocument): string[] {
  const lines: string[] = []
  const root = nodes(doc, 'body')[0] ?? doc.documentElement
  // Read original XML text only, never insert untrusted nodes into the app.
  const walk = (n: Element) => {
    const name = n.localName.toLowerCase()
    if (['script', 'style', 'iframe', 'object', 'embed', 'head', 'metadata'].includes(name)) return
    if (['p', 'h', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'li', 'blockquote', 'pre', 'caption', 'table-row', 'tr'].includes(name)) {
      const s = ['table-row', 'tr'].includes(name) ? Array.from(n.children).map(c => text(c).trim()).join(' | ') : text(n).trim()
      if (s) lines.push(s)
    } else for (const child of Array.from(n.children)) walk(child)
  }
  walk(root)
  return lines.length ? lines : [text(root).trim()]
}
export function odt(files: Archive): Section[] {
  const path = 'content.xml', doc = xml(files, path)
  const images = nodes(doc, 'image').map(x => x.getAttributeNS('http://www.w3.org/1999/xlink', 'href') ?? attr(x, 'xlink:href'))
    .filter(x => x && !/[:\\]/.test(x)).map(x => resolvePath(path, x)).filter(x => raster(x) && files[x])
  return [{ title: 'ODT 文档', lines: readableSections(doc), images: [...new Set(images)] }]
}
export function epub(files: Archive): Section[] {
  const container = xml(files, 'META-INF/container.xml')
  const rootfile = nodes(container, 'rootfile')[0]
  if (!rootfile) throw new Error('EPUB 缺少书籍清单')
  const path = attr(rootfile, 'full-path'), packageDoc = xml(files, path)
  const manifest = new Map(nodes(packageDoc, 'item').map(x => [attr(x, 'id'), attr(x, 'href')]))
  const chapters: Section[] = []
  for (const item of nodes(packageDoc, 'itemref')) {
    const href = manifest.get(attr(item, 'idref'))
    if (!href) continue
    const chapterPath = resolvePath(path, href)
    const doc = xml(files, chapterPath)
    const title = text(nodes(doc,'title')[0]).trim() || text(nodes(doc,'h1')[0]).trim() || '章节 ' + (chapters.length+1)
    const images = nodes(doc,'img').map(x => attr(x,'src')).filter(x => x && !/[:\\]/.test(x))
      .map(x => resolvePath(chapterPath,x)).filter(x=>raster(x)&&files[x])
    chapters.push({ title, lines: readableSections(doc), images: [...new Set(images)] })
    if (chapters.length > 500) throw new Error('EPUB 章节过多')
  }
  return chapters
}
export function docxText(files: Archive): Section[] {
  const path='word/document.xml',doc=xml(files,path), rels=relationships(files,path)
  const images=nodes(doc,'blip').map(x=>rels.get(relId(x,'embed'))??'').filter(x=>raster(x)&&files[x])
  return [{title:'DOCX 文档正文',lines:readParagraphs(doc),images:[...new Set(images)]}]
}
export async function rasterUrls(files: Archive, paths: string[]): Promise<{url:string;alt:string}[]> {
  const output: {url:string;alt:string}[]=[]
  try {
    for (const path of paths.slice(0, 24)) {
      const data=files[path]; if (!data) continue
      const ext=extensionOf(path),copy=new Uint8Array(data)
      const b=new Blob([copy],{type:rasterMime(ext)})
      await validateSignature(b,'image',ext)
      output.push({url:URL.createObjectURL(b),alt:path.split('/').pop()??'原件图片'})
    }
    return output
  } catch (e) { for(const x of output) URL.revokeObjectURL(x.url); throw e }
}
// Conservative RTF text reader: no rendering of object/picture/field destinations.
// Rich layout is intentionally not reproduced; the raw RTF remains downloadable.
export function rtfText(source:string): string {
  if (!/^\s*\{\\rtf\d/i.test(source)) throw new Error('无效 RTF 原件')
  const cp=/\\ansicpg(\d+)/.exec(source)?.[1]
  const charset=cp==='936'?'gb18030':cp==='950'?'big5':cp==='65001'?'utf-8':'windows-1252'
  const decoder = new TextDecoder(charset)
  const skipDest=new Set(['fonttbl','colortbl','stylesheet','info','pict','object','objdata','header','footer','headerl','headerr','footerl','footerr','filetbl','listtable','listoverridetable','revtbl','generator','fldinst','annotation','themedata','datastore','xmlnstbl'])
  const stack:{skip:boolean;uc:number}[]=[]
  let skip=false,uc=1,fallback=0,out=''
  for(let i=0;i<source.length;i++){
    const c=source[i]!
    if(c==='{'){ if(stack.length>256)throw new Error('RTF 嵌套过深');stack.push({skip,uc});continue }
    if(c==='}'){ const prev=stack.pop();if(prev){skip=prev.skip;uc=prev.uc}continue }
    if(c==='\r'||c==='\n')continue
    if(c!=='\\'){ if(fallback>0)fallback--;else if(!skip)out+=c;continue }
    const next=source[++i];if(!next)break
    if(next==='*'){skip=true;continue}
    if(next==='\\'||next==='{'||next==='}'){if(fallback>0)fallback--;else if(!skip)out+=next;continue}
    if(next==="'"){
      const bytes:number[]=[]
      do { const hex=source.slice(i+1,i+3);if(!/^[a-f0-9]{2}$/i.test(hex))throw new Error('RTF 字节编码无效');bytes.push(parseInt(hex,16));i+=2;if(source.slice(i+1,i+3)!=="\\'")break;i+=2 }while(i<source.length)
      const decoded=decoder.decode(new Uint8Array(bytes));if(fallback>0)fallback=Math.max(0,fallback-bytes.length);else if(!skip)out+=decoded
      continue
    }
    const m=/^([a-z]+)(-?\d+)? ?/i.exec(source.slice(i))
    if(!m){if(!skip&&next==='~')out+=' ';continue}
    i+=m[0].length-1
    const word=m[1]!.toLowerCase(),num=m[2]===undefined?undefined:Number(m[2])
    if(skipDest.has(word))skip=true
    else if(word==='uc'&&num!==undefined)uc=Math.max(0,Math.min(8,num))
    else if(!skip&&word==='u'&&num!==undefined){out+=String.fromCharCode((num+65536)%65536);fallback=uc}
    else if(!skip&&['par','line','page'].includes(word))out+='\n'
    else if(!skip&&word==='tab')out+='\t'
  }
  return out.trim()
}
export async function readDelimited(file: Blob, extension: string) { return parseDelimited(await decodeText(file), extension==='tsv'?'\t':',') }
