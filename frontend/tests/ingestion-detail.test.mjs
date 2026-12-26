import test from 'node:test'
import assert from 'node:assert/strict'
import {status,statusType,qualityVerdict,decodeReport,decodeRanges,pdfCoverage,coverageState,rangeLocation,warningLabel} from '../src/features/knowledge/components/ingestion-detail.ts'

test('successful indexing, failed automatic quality and pending independent review are distinct',()=>{
  const job={state:'SUCCEEDED',status:'PENDING_REVIEW',stage:'REVIEW'}
  assert.equal(status(job),'待复核')
  assert.equal(statusType(job),'warning')
  assert.equal(qualityVerdict('FAILED').type,'warning')
  assert.match(qualityVerdict('FAILED').title,/未通过/)
  assert.equal(qualityVerdict('PASSED').type,'success')
  assert.equal(qualityVerdict('REVIEW_REQUIRED').type,'warning')
  assert.match(qualityVerdict('REVIEW_REQUIRED').title,/人工核对/)
  assert.equal(status({ ...job, status:'PUBLISHED' }),'已发布')
  assert.equal(qualityVerdict('UNKNOWN').type,'info')
  assert.equal(status({state:'FAILED',stage:'PARSE',status:'PENDING_REVIEW'}),'处理失败')
})
test('coverage reports only recorded physical pages and independent Markdown mappings',()=>{
  const report=decodeReport(JSON.stringify({pdfPageCoverage:{expectedPages:17,pages:[
    {number:1,state:'PROCESSED_NONEMPTY',markdownRange:null},
    {number:2,state:'EMPTY_OR_UNEXTRACTED',markdownRange:null},
    {number:3,state:'PROCESSED_NONEMPTY',markdownRange:[0,100]}
  ]}}))
  const c=pdfCoverage(report)
  assert.equal(c.expected,17)
  assert.equal(c.pages.length,3)
  assert.equal(c.nonempty,2)
  assert.equal(c.mapped,1)
  assert.equal(coverageState(c.pages[1].state),'空白或未提取')
  assert.match(warningLabel('PDF_MARKDOWN_PAGE_RANGES_INCOMPLETE').description,/不得/)
})
test('source positions never fabricate a physical page from UTF-16 offsets and malformed evidence is explicit',()=>{
  assert.deepEqual(rangeLocation({markdownStart:0,markdownEnd:10,pdfPage:null}),[])
  assert.deepEqual(rangeLocation({markdownStart:2,markdownEnd:12,pdfPage:4}),['PDF 第 4 页'])
  assert.deepEqual(rangeLocation({markdownStart:2,markdownEnd:12,xlsxSheet:'Sheet',xlsxCellRange:'A1:B3'}),['工作表 Sheet','单元格 A1:B3'])
  assert.equal(decodeRanges('[{"markdownStart":8,"markdownEnd":4}]'),null)
  assert.equal(decodeReport('{bad'),null)
  assert.deepEqual(decodeRanges('[]'),[])
})
