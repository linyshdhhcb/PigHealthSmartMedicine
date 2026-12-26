import type { Release } from './PublicationPanel.vue'

export interface IngestionAttempt {
  state: string
  stage: string
  attempt: number
  errorCode?: string | null
}
export interface DocumentChunk { ordinal: number; body: string; kind: string; ranges: string; tokens: number }
export type IngestionJob = Release & IngestionAttempt & {
  topic?: string; validUntil?: string; expired?: boolean
  qualityConclusion?: string; reviewOverdue?: boolean; liveRevision?: boolean
  profile: string; jobId: string; revisionId: string; title: string; sourceKey: string
  revision: number; fileId: string; digest: string; submitter: string; createdAt: string
  finishedAt?: string | null; retryable: boolean; rowVersion: number; history: IngestionAttempt[]
  markdown?: string; report?: string; reportDigest?: string; chunks?: DocumentChunk[]
}
export interface OriginalRange {
  markdownStart: number; markdownEnd: number; blockOrdinal?: number
  pdfPage?: number | null; pptxSlide?: number | null; xlsxSheet?: string | number | null
  xlsxCellRange?: unknown; xlsxTableRows?: unknown; tableSlice?: unknown; docxPageHint?: unknown
}
export interface CoveragePage { number: number; state: string; markdownRange?: unknown }
export interface QualityReport {
  schemaVersion?: number; conclusion?: string; gateVersion?: string; reviewPolicy?: string
  capabilities?: { parser?: string; mimeType?: string; grids?: number; images?: number; nodes?: number; ocrUsed?: boolean; formulas?: number }
  chunks?: { count?: number; sha256?: string }
  cleaning?: { events?: number; version?: string; sha256?: string }
  warnings?: string[]
  diagnostics?: { warnings?: { impact?: string; source?: string; message?: string; shortened?: boolean }[]; warningCount?: number; ocrFailureCount?: number }
  pdfPageCoverage?: { expectedPages?: number; pages?: CoveragePage[] } | null
  provenance?: string; inputSha256?: string; parsedSha256?: string; parserFingerprint?: string; parserProfile?: string
}

export const stages: Record<string, string> = {
  REGISTERED:'等待处理', FETCH:'获取原件', PARSE:'解析与分块', VALIDATE:'校验产物', STORE:'保存产物',
  IMPORT:'登记分块', PENDING_REVIEW:'待复核', IN_REVIEW:'复核中', APPROVED:'待抽检发布', RETURNED:'已退回',
  PUBLISHED:'已发布', ARCHIVED:'已归档', WITHDRAWN:'已撤回', REVIEW:'待复核', BACKOFF:'等待重试',
  FAILED:'处理失败', SUCCEEDED:'处理完成', QUEUED:'排队中', RUNNING:'处理中',
  STORAGE_OFFLINE:'文件存储暂不可用', FARM_FROZEN:'猪场冻结时已中止，确认资料仍有效后可重试',
  WORKER_LOST:'上次处理超时中断', TIMEOUT:'解析超时', PROCESS_FAILED:'处理异常',
  INVALID_ARTIFACT:'产物校验失败，请检查原件', DIGEST_MISMATCH:'原件摘要不符',
}
export const stageLabel = (value?: string | null) => value ? stages[value] ?? value : '—'
export function status(row: IngestionJob) {
  if (row.state === 'SUCCEEDED' && stages[row.status]) return stages[row.status]
  return row.state === 'FAILED' ? stages.FAILED : stageLabel(row.stage || row.state)
}
export function statusType(row: IngestionJob): 'success'|'warning'|'danger'|'info'|'primary' {
  if (row.state === 'FAILED' || row.status === 'RETURNED') return 'danger'
  if (row.state !== 'SUCCEEDED') return 'info'
  if (row.status === 'PUBLISHED') return 'success'
  if (['ARCHIVED','WITHDRAWN'].includes(row.status)) return 'info'
  return row.status === 'APPROVED' ? 'primary' : 'warning'
}
export function decodeReport(value?: string): QualityReport | null {
  if (!value) return null
  try {
    const parsed: unknown=JSON.parse(value)
    return parsed && typeof parsed==='object' && !Array.isArray(parsed) ? parsed as QualityReport : null
  } catch { return null }
}
export function decodeRanges(value?: string): OriginalRange[] | null {
  if (!value) return []
  try {
    const values:unknown=JSON.parse(value)
    if (!Array.isArray(values) || values.some(v=>!v || !Number.isInteger(v.markdownStart) || !Number.isInteger(v.markdownEnd) ||
      v.markdownStart<0 || v.markdownEnd<v.markdownStart)) return null
    return values as OriginalRange[]
  } catch { return null }
}
export function qualityVerdict(conclusion?:string) {
  if (conclusion==='REVIEW_REQUIRED') return { type:'warning' as const, title:'自动质检提示需人工核对', description:'请对照原件核实风险提示。专业复核结果见「复核与发布」。' }
  if (conclusion==='FAILED') return { type:'warning' as const, title:'自动质检未通过，需人工核对', description:'入库处理可以完成，但质量报告仍有待核验项。请对照原件确认缺页、表格、单位与适用范围。' }
  if (['PASSED','PASS','SUCCESS'].includes(conclusion??'')) return { type:'success' as const, title:'自动质检通过', description:'自动检查通过不代替专业复核；请继续核对原件和分块。' }
  return { type:'info' as const, title:conclusion ? '质检结论：'+conclusion : '质量结论未提供', description:'请结合原件、质量报告及独立专业复核判断。' }
}
const riskLabels:Record<string,{title:string;description:string}>={
  PDF_PAGE_COVERAGE_INCOMPLETE:{ title:'PDF 页提取覆盖不完整', description:'存在空白或未提取页；请逐页对照原件，不据此直接判断为漏页。' },
  PDF_MARKDOWN_PAGE_RANGES_INCOMPLETE:{ title:'正文与 PDF 页码映射不完整', description:'部分正文未关联到物理页，不得把正文偏移当作准确页码。' },
  ORIGINAL_PAGE_COVERAGE_UNKNOWN:{ title:'原件页码覆盖情况未知', description:'报告未提供可确认的页覆盖证据，请人工核对。' },
  PARSER_REPORTED_WARNINGS:{ title:'解析器报告了警告', description:'查看技术诊断中的原始信息，核实是否影响完整性和可读性。' },
  OCR_FAILURE:{ title:'OCR 存在失败项', description:'图片或扫描页可能未完整提取，需对照原件。' },
  PPTX_SLIDE_COVERAGE_INCOMPLETE:{ title:'幻灯片提取覆盖不完整', description:'请按原件顺序核对所有幻灯片。' },
}
export function warningLabel(code:string) {
  return riskLabels[code]??{title:'待核验风险',description:'请检查原始报告中的此项警告并与原件对照。'}
}
export function pdfCoverage(report:QualityReport|null) {
  const c=report?.pdfPageCoverage
  const pages=Array.isArray(c?.pages)?c.pages.filter(x=>x && Number.isInteger(x.number) && x.number>0):[]
  const expected=typeof c?.expectedPages==='number'&&c.expectedPages>0?c.expectedPages:undefined
  return {pages,expected,nonempty:pages.filter(x=>x.state==='PROCESSED_NONEMPTY').length,
    mapped:pages.filter(x=>x.markdownRange!=null).length}
}
export function coverageState(value:string) {
  return value==='PROCESSED_NONEMPTY'?'提取到正文':value==='EMPTY_OR_UNEXTRACTED'?'空白或未提取':value==='PROCESSED_EMPTY'?'空白页':stageLabel(value)
}
export function rangeLocation(r:OriginalRange):string[] {
  const parts:string[]=[]
  if (Number.isInteger(r.pdfPage) && r.pdfPage!>0) parts.push('PDF 第 '+r.pdfPage+' 页')
  if (Number.isInteger(r.pptxSlide) && r.pptxSlide!>0) parts.push('幻灯片 '+r.pptxSlide)
  if (r.xlsxSheet!=null) parts.push('工作表 '+r.xlsxSheet)
  if (r.xlsxCellRange!=null) parts.push('单元格 '+(typeof r.xlsxCellRange==='string'?r.xlsxCellRange:JSON.stringify(r.xlsxCellRange)))
  if (r.xlsxTableRows!=null) parts.push('表格行 '+(typeof r.xlsxTableRows==='string'?r.xlsxTableRows:JSON.stringify(r.xlsxTableRows)))
  if (r.docxPageHint!=null) parts.push('DOCX 页提示 '+(typeof r.docxPageHint==='string'?r.docxPageHint:JSON.stringify(r.docxPageHint)))
  if (r.tableSlice!=null) parts.push('表格片段 '+(typeof r.tableSlice==='string'?r.tableSlice:JSON.stringify(r.tableSlice)))
  return parts
}
