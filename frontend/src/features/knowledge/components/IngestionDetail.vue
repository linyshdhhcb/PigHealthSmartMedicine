<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Alert02Icon, BookOpen01Icon, ClipboardCheckIcon, DashboardSpeed01Icon, FileCodeIcon, FileViewIcon, InformationCircleIcon, Layers01Icon, LinkSquare01Icon, TransactionHistoryIcon } from '@hugeicons/core-free-icons'
import { computed, ref, watch } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import { ElAlert, ElButton, ElCollapse, ElCollapseItem, ElDescriptions, ElDescriptionsItem, ElEmpty, ElInputNumber, ElMessage, ElPagination, ElRadioButton, ElRadioGroup, ElTabPane, ElTabs, ElTag, ElTimeline, ElTimelineItem } from 'element-plus'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import PublicationPanel from './PublicationPanel.vue'
import { time } from '@/shared/utils/format'
import { coverageState, decodeRanges, decodeReport, pdfCoverage, qualityVerdict, rangeLocation, stageLabel, status, statusType, warningLabel, type IngestionJob } from './ingestion-detail'
const props=defineProps<{ job:IngestionJob; busy:boolean; libraryTitle?:string }>()
const tab=defineModel<string>('tab',{required:true})
const emit=defineEmits<{preview:[page?:number];download:[];retry:[];changed:[]}>()
const report=computed(()=>decodeReport(props.job.report))
const verdict=computed(()=>qualityVerdict(report.value?.conclusion))
const warnings=computed(()=>Array.isArray(report.value?.warnings)?report.value!.warnings!.filter(x=>typeof x==='string'):[])
const coverage=computed(()=>pdfCoverage(report.value))
const coveragePage=ref(1),chunkPage=ref(1),readingMode=ref<'read'|'source'>('read')
const visiblePages=computed(()=>coverage.value.pages.slice((coveragePage.value-1)*40,coveragePage.value*40))
const chunk=computed(()=>props.job.chunks?.[chunkPage.value-1])
const ranges=computed(()=>decodeRanges(chunk.value?.ranges))
const detailSections=ref<string[]>([])
const humanFormat=computed(()=>props.job.profile?.split('/').pop()?.toUpperCase()||'—')
const compact = useCompactTable()
const columns = computed(() => compact.value ? 1 : 2)
const metrics=computed(()=>[
  {label:'内容分块',value:report.value?.chunks?.count??props.job.chunks?.length,unit:'个'},
  {label:'识别表格',value:report.value?.capabilities?.grids,unit:'个'},
  {label:'识别图片',value:report.value?.capabilities?.images,unit:'张'},
  {label:'清洗事件',value:report.value?.cleaning?.events,unit:'次'},
])
const hashes=computed(()=>[
  {label:'原件 SHA-256',value:props.job.digest},
  {label:'报告 SHA-256',value:props.job.reportDigest},
  {label:'解析产物 SHA-256',value:report.value?.parsedSha256},
  {label:'分块产物 SHA-256',value:report.value?.chunks?.sha256},
].filter(x=>x.value))
watch(()=>props.job.jobId,()=>{chunkPage.value=1;coveragePage.value=1;readingMode.value='read';detailSections.value=[]})
watch(()=>props.job.chunks?.length,n=>{chunkPage.value=Math.max(1,Math.min(chunkPage.value,n||1))})
async function copy(value?:string) {
  if(!value)return
  try { await navigator.clipboard.writeText(value);ElMessage.success('已复制') }
  catch { ElMessage.warning('未能复制，可选择原文手动复制') }
}
function chunkLabel(kind?:string) {
  return ({TEXT:'正文',PARAGRAPH:'段落',TABLE:'表格',HEADING:'标题',IMAGE:'图片',MIXED:'混合内容'} as Record<string,string>)[(kind??'').toUpperCase()] ?? kind ?? '—'
}
</script>
<template>
  <section class="ingestion-detail">
    <header class="detail-document">
      <div class="document-heading">
        <img class="document-mark" src="/icons/document.svg" alt="" width="44" height="44"/>
        <div class="document-heading-main">
          <div class="document-title-row">
            <h2>{{job.title}}</h2>
            <ElTag :type="statusType(job)" effect="light" class="document-status">{{status(job)}}</ElTag>
          </div>
          <p v-if="libraryTitle" class="document-library">{{libraryTitle}}</p>
        </div>
      </div>
      <ElDescriptions class="mz-facts document-meta" border :column="columns" label-width="96px">
        <ElDescriptionsItem label="来源标识">{{ job.sourceKey }}</ElDescriptionsItem>
        <ElDescriptionsItem label="资料版本">V{{ job.revision }} · {{ humanFormat }}</ElDescriptionsItem>
        <ElDescriptionsItem label="提交人">{{ job.submitter || '—' }}</ElDescriptionsItem>
        <ElDescriptionsItem label="登记时间">{{ time(job.createdAt) }}</ElDescriptionsItem>
        <ElDescriptionsItem label="处理状态" :span="columns">{{ stageLabel(job.state) }} · 第 {{ job.attempt }} 次</ElDescriptionsItem>
      </ElDescriptions>
      <div class="document-actions">
        <ElButton :icon="actionIcon.view" type="primary" @click="emit('preview')">预览原件</ElButton>
        <ElButton :icon="actionIcon.download" @click="emit('download')">下载原件</ElButton>
        <ElButton :icon="actionIcon.retry" v-if="job.retryable" :loading="busy" @click="emit('retry')">重新处理</ElButton>
      </div>
      <ElAlert v-if="job.errorCode" type="error" show-icon :title="stageLabel(job.errorCode)" :closable="false"/>
    </header>

    <ElTabs v-model="tab" class="detail-tabs">
      <ElTabPane label="质量报告" name="quality">
        <template #label><span class="mz-option-label"><HugeiconsIcon :icon="DashboardSpeed01Icon" :size="16" aria-hidden="true" />质量报告</span></template>
        <template v-if="report">
          <div class="quality-heading">
            <h3 class="mz-section-title"><HugeiconsIcon :icon="DashboardSpeed01Icon" :size="18" aria-hidden="true" />质量概览</h3>
            <span>报告 {{report.schemaVersion ? 'V'+report.schemaVersion : ''}} · {{report.capabilities?.parser||'解析器未提供'}}</span>
          </div>
          <ElAlert :type="verdict.type" :title="verdict.title" :description="verdict.description" show-icon :closable="false" class="quality-verdict"/>
          <div class="metric-strip" aria-label="文档处理指标">
            <div v-for="m in metrics" :key="m.label" class="quality-metric">
              <span>{{m.label}}</span><strong>{{m.value ?? '—'}}<small v-if="m.value!=null">{{m.unit}}</small></strong>
            </div>
          </div>
          <section class="detail-section risk-section" aria-label="风险提示">
            <div class="section-title">
              <h3 class="mz-section-title"><HugeiconsIcon :icon="Alert02Icon" :size="18" aria-hidden="true" />风险提示</h3>
              <ElTag v-if="warnings.length" type="warning" effect="plain">{{warnings.length}} 项待核验</ElTag>
              <ElTag v-else type="success" effect="plain">未报告警告</ElTag>
            </div>
            <div v-if="warnings.length" class="risk-list">
              <div v-for="(code,i) in warnings" :key="code+i" class="risk-row">
                <span class="risk-marker" aria-hidden="true">!</span>
                <div :title="code"><strong>{{warningLabel(code).title}}</strong><p>{{warningLabel(code).description}}</p></div>
              </div>
            </div>
            <p v-else class="muted">未报告警告不代表专业复核通过，仍需核对原件。</p>
          </section>
          <section v-if="coverage.pages.length || coverage.expected" class="detail-section coverage-section" aria-label="原件页覆盖">
            <div class="section-title"><h3 class="mz-section-title"><HugeiconsIcon :icon="FileViewIcon" :size="18" aria-hidden="true" />PDF 原件页覆盖</h3><span class="muted">点选页码可直接查看原件</span></div>
            <dl class="coverage-summary">
              <div><dt>报告记录</dt><dd>{{coverage.expected??'—'}} <small>页</small></dd></div>
              <div><dt>提取到正文</dt><dd>{{coverage.nonempty}} <small>页</small></dd></div>
              <div><dt>已映射正文</dt><dd>{{coverage.mapped}} <small>页</small></dd></div>
            </dl>
            <div class="page-legend"><span><i class="legend-normal"></i>提取到正文</span><span><i class="legend-warning"></i>空白或未提取／其他状态</span></div>
            <div class="coverage-map">
              <ElButton :icon="actionIcon.page" v-for="p in visiblePages" :key="p.number" plain :type="p.state==='PROCESSED_NONEMPTY'?'default':'warning'"
                :title="'第 '+p.number+' 页 · '+coverageState(p.state)" :aria-label="'预览原件第 '+p.number+' 页，'+coverageState(p.state)"
                @click="emit('preview',p.number)">{{p.number}}</ElButton>
            </div>
            <ElPagination v-if="coverage.pages.length>40" v-model:current-page="coveragePage" :page-size="40" :total="coverage.pages.length" layout="prev,pager,next" :pager-count="5"/>
            <p class="muted">页提取、空白状态和 Markdown 定位分别来自报告，不能据此认定原件全部内容完整。</p>
          </section>
          <section class="detail-section report-extras">
            <div class="section-title"><h3 class="mz-section-title"><HugeiconsIcon :icon="InformationCircleIcon" :size="18" aria-hidden="true" />处理信息</h3></div>
            <dl class="technical-meta">
              <div><dt>解析器</dt><dd>{{report.capabilities?.parser||'—'}}</dd></div>
              <div><dt>媒体类型</dt><dd>{{report.capabilities?.mimeType||'—'}}</dd></div>
              <div><dt>OCR 使用</dt><dd>{{report.capabilities?.ocrUsed==null?'未提供':report.capabilities.ocrUsed?'已使用':'未使用'}}</dd></div>
              <div><dt>校验规则</dt><dd>{{report.gateVersion||'—'}}</dd></div>
            </dl>
          </section>
          <ElCollapse v-model="detailSections" class="technical-collapse">
            <ElCollapseItem name="diagnostics" title="技术诊断与摘要校验">
              <div v-if="warnings.length" class="diagnostic-row warning-codes"><strong>原始警告代码</strong><p v-for="(code,i) in warnings" :key="i"><code>{{code}}</code></p></div>
              <div v-if="report.diagnostics?.warnings?.length" class="diagnostics">
                <div v-for="(w,i) in report.diagnostics.warnings" :key="i" class="diagnostic-row">
                  <strong>{{w.source||'解析诊断'}} <span v-if="w.impact">· {{w.impact}}</span></strong>
                  <p>{{w.message}}</p>
                </div>
              </div>
              <dl class="digest-list">
                <div v-for="h in hashes" :key="h.label"><dt>{{h.label}}</dt><dd><code>{{h.value}}</code><ElButton :icon="actionIcon.copy" link type="primary" :aria-label="'复制'+h.label" @click="copy(h.value)">复制</ElButton></dd></div>
              </dl>
            </ElCollapseItem>
            <ElCollapseItem name="raw" title="完整报告（JSON）">
              <div class="reading-toolbar"><span>原始质量报告 · 只读</span><ElButton :icon="actionIcon.copy" link type="primary" @click="copy(job.report)">复制报告</ElButton></div>
              <pre class="source-body">{{JSON.stringify(report,null,2)}}</pre>
            </ElCollapseItem>
          </ElCollapse>
        </template>
        <template v-else>
          <ElAlert v-if="job.report" type="warning" title="质量报告暂无法解析" description="请刷新详情后重试，原始报告仍可复制核对。" :closable="false" show-icon/>
          <ElEmpty v-else :image-size="76" :description="job.state==='FAILED'?'处理失败，尚无质量报告':'当前尚未生成质量报告'"/>
          <ElCollapse v-if="job.report"><ElCollapseItem title="原始质量报告"><pre class="source-body">{{job.report}}</pre></ElCollapseItem></ElCollapse>
          <dl class="digest-list"><div v-for="h in hashes" :key="h.label"><dt>{{h.label}}</dt><dd><code>{{h.value}}</code><ElButton :icon="actionIcon.copy" link type="primary" @click="copy(h.value)">复制</ElButton></dd></div></dl>
        </template>
        <section class="detail-section history-section">
          <div class="section-title"><h3 class="mz-section-title"><HugeiconsIcon :icon="TransactionHistoryIcon" :size="18" aria-hidden="true" />处理记录</h3><span class="muted">{{job.history?.length||0}} 次</span></div>
          <ElTimeline v-if="job.history?.length">
            <ElTimelineItem v-for="h in job.history" :key="h.attempt" :type="h.state==='FAILED'?'danger':h.state==='SUCCEEDED'?'success':'primary'" :hollow="true">
              <strong>第 {{h.attempt}} 次处理</strong><span class="attempt-stage">{{stageLabel(h.stage)}} · {{stageLabel(h.state)}}</span>
              <p v-if="h.errorCode">{{stageLabel(h.errorCode)}}</p>
            </ElTimelineItem>
          </ElTimeline>
          <p v-else class="muted">暂无历史处理记录</p>
        </section>
      </ElTabPane>
      <ElTabPane v-if="job.state==='SUCCEEDED'" lazy label="复核与发布" name="publish">
        <template #label><span class="mz-option-label"><HugeiconsIcon :icon="ClipboardCheckIcon" :size="16" aria-hidden="true" />复核与发布</span></template>
        <PublicationPanel :key="job.revisionId+job.status" :job="job" @changed="emit('changed')"/>
      </ElTabPane>
      <ElTabPane v-if="job.markdown" lazy label="清洗正文" name="markdown">
        <template #label><span class="mz-option-label"><HugeiconsIcon :icon="BookOpen01Icon" :size="16" aria-hidden="true" />清洗正文</span></template>
        <div class="reading-heading">
          <div><h3 class="mz-section-title"><HugeiconsIcon :icon="BookOpen01Icon" :size="18" aria-hidden="true" />清洗后的正文</h3><p>处理后内容 · {{job.markdown.length.toLocaleString('zh-CN')}} 字符</p></div>
          <ElButton :icon="actionIcon.compare" @click="emit('preview')">对照原件</ElButton>
        </div>
        <ElAlert type="info" :closable="false" title="清洗正文用于核对分块，不等同于原始版式或物理页码。"/>
        <div class="reading-toolbar">
          <ElRadioGroup v-model="readingMode" aria-label="清洗正文阅读方式">
            <ElRadioButton value="read">
              <span class="mz-option-label"><HugeiconsIcon :icon="BookOpen01Icon" :size="16" aria-hidden="true" />排版阅读</span>
            </ElRadioButton>
            <ElRadioButton value="source">
              <span class="mz-option-label"><HugeiconsIcon :icon="FileCodeIcon" :size="16" aria-hidden="true" />Markdown 源文</span>
            </ElRadioButton>
          </ElRadioGroup>
          <ElButton :icon="actionIcon.copy" link type="primary" @click="copy(job.markdown)">复制源文</ElButton>
        </div>
        <div v-if="readingMode==='read'" class="reading-surface"><RichTextView :value="job.markdown"/></div>
        <pre v-else class="source-body">{{job.markdown}}</pre>
      </ElTabPane>
      <ElTabPane v-if="job.chunks?.length" lazy label="分块与定位" name="chunks">
        <template #label><span class="mz-option-label"><HugeiconsIcon :icon="Layers01Icon" :size="16" aria-hidden="true" />分块与定位</span></template>
        <div class="reading-heading">
          <div><h3 class="mz-section-title"><HugeiconsIcon :icon="Layers01Icon" :size="18" aria-hidden="true" />分块与原文定位</h3><p>{{job.chunks.length}} 个分块 · 当前第 {{chunkPage}} 个</p></div>
          <ElButton :icon="actionIcon.compare" @click="emit('preview')">对照原件</ElButton>
        </div>
        <div class="chunk-toolbar">
          <ElPagination v-model:current-page="chunkPage" layout="prev,pager,next" :page-size="1" :total="job.chunks.length" :pager-count="5" size="small"/>
          <label class="chunk-jump">跳至<ElInputNumber v-model="chunkPage" :min="1" :max="job.chunks.length" :precision="0" :controls="false" aria-label="跳至分块"/></label>
        </div>
        <template v-if="chunk">
          <div class="chunk-summary">
            <div><ElTag effect="plain">{{chunkLabel(chunk.kind)}}</ElTag><span>约 {{chunk.tokens}} tokens</span></div>
            <ElButton :icon="actionIcon.copy" link type="primary" @click="copy(chunk.body)">复制分块</ElButton>
          </div>
          <pre class="chunk-body">{{chunk.body}}</pre>
          <div class="section-title evidence-title"><h3 class="mz-section-title"><HugeiconsIcon :icon="LinkSquare01Icon" :size="18" aria-hidden="true" />原文定位</h3><span class="muted">{{ranges?.length??0}} 处范围</span></div>
          <ElAlert v-if="ranges===null" type="warning" title="原文定位数据暂无法解析" :closable="false"/>
          <ElEmpty v-else-if="!ranges.length" :image-size="64" description="当前分块暂无原文定位"/>
          <div v-else class="range-list">
            <section v-for="(range,i) in ranges" :key="i" class="range-row">
              <div class="range-top">
                <div><strong>位置 {{i+1}}</strong><span v-for="loc in rangeLocation(range)" :key="loc" class="range-location">{{loc}}</span></div>
                <ElButton :icon="actionIcon.view" v-if="range.pdfPage && range.pdfPage>0" link type="primary" @click="emit('preview',range.pdfPage)">查看原件第 {{range.pdfPage}} 页</ElButton>
              </div>
              <p class="range-offset">清洗正文 UTF-16 偏移 {{range.markdownStart}}–{{range.markdownEnd}}<span v-if="!rangeLocation(range).length"> · 未提供物理页定位</span></p>
              <pre>{{job.markdown?.slice(range.markdownStart,range.markdownEnd)}}</pre>
            </section>
          </div>
        </template>
      </ElTabPane>
    </ElTabs>
  </section>
</template>
<style scoped>
.ingestion-detail {
  --detail-line:var(--mz-control-line);
  --el-color-primary:var(--mz-primary);
  --el-color-primary-dark-2:var(--mz-primary-hover);
  color:var(--mz-text);
  max-width:1160px;
  margin:0 auto;
  font-size:14px;
  line-height:1.6;
  min-width:0;
}
.ingestion-detail h2,.ingestion-detail h3,.ingestion-detail strong{color:var(--mz-heading);margin:0;font-weight:600}
.ingestion-detail h2{font-size:var(--mz-title-size);line-height:1.38;overflow-wrap:anywhere}
.ingestion-detail p{margin:0;overflow-wrap:anywhere}
.document-heading{display:flex;align-items:flex-start;gap:14px}
.document-mark{flex:0 0 44px;object-fit:contain;margin-top:2px}
.document-heading-main{flex:1;min-width:0}
.document-title-row{display:flex;align-items:flex-start;justify-content:space-between;gap:14px}
.document-status{flex:none;height:28px;padding-inline:10px;margin-top:1px}
.document-library{margin-top:5px!important;color:var(--mz-muted);font-size:13px}
.document-meta{margin:16px 0}
.technical-meta div,.coverage-summary div{min-width:0}
.technical-meta dt,.coverage-summary dt{color:var(--mz-muted);font-size:13px}
.technical-meta dd,.coverage-summary dd{margin:4px 0 0;color:var(--mz-heading);overflow-wrap:anywhere;font-variant-numeric:tabular-nums}
.document-actions{display:flex;align-items:center;flex-wrap:wrap;gap:var(--mz-action-gap);margin-bottom:12px}
.document-actions .el-button{margin:0}
.ingestion-detail :deep(.el-button:focus-visible),.ingestion-detail :deep(.el-input__inner:focus-visible),.ingestion-detail :deep(.el-tabs__item:focus-visible){outline:2px solid var(--mz-primary);outline-offset:2px}
.detail-document{padding:2px 0 10px;border-bottom:1px solid var(--mz-row-line)}
.detail-tabs{margin-top:8px}
.detail-tabs :deep(.el-tabs__header){margin:0 0 16px;position:sticky;top:0;z-index:3;background:var(--el-bg-color)}
.detail-tabs :deep(.el-tabs__item){height:44px;font-size:14px}
.detail-tabs :deep(.el-tabs__item.is-active){font-weight:600}
.quality-heading,.section-title{display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap}
.quality-heading{margin-bottom:10px}
.quality-heading>span,.muted{color:var(--mz-muted);font-size:13px}
.quality-verdict{margin-bottom:14px}
.quality-verdict :deep(.el-alert__title){font-weight:600;font-size:14px}
.quality-verdict :deep(.el-alert__description){line-height:1.55}
.quality-verdict.el-alert--warning :deep(.el-alert__title),.quality-verdict.el-alert--warning :deep(.el-alert__description){color:var(--mz-attention)}
.ingestion-detail :deep(.el-tag--warning){--el-tag-text-color:var(--mz-attention)}
.metric-strip{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));background:var(--mz-page);border:1px solid var(--mz-row-line);border-radius:var(--mz-radius);overflow:hidden}
.quality-metric{padding:12px 15px;display:grid;gap:3px;min-width:0}
.quality-metric+.quality-metric{border-left:1px solid var(--mz-control-line)}
.quality-metric>span{font-size:14px;font-weight:600;color:var(--mz-heading)}
.quality-metric>strong{font-size:var(--mz-number-size);line-height:1.4;font-weight:650;color:var(--mz-primary);font-variant-numeric:tabular-nums}
.quality-metric small,.coverage-summary small{font-size:13px;font-weight:400;margin-left:4px;color:var(--mz-muted)}
.detail-section{margin-top:18px;padding-top:14px;border-top:1px solid var(--mz-row-line)}
.section-title{margin-bottom:10px}
.risk-list{display:grid;gap:0}
.risk-row{display:grid;grid-template-columns:22px minmax(0,1fr);gap:10px;padding:9px 0;border-bottom:1px solid var(--mz-row-line)}
.risk-row:last-child{border-bottom:0}
.risk-marker{display:grid;place-items:center;width:20px;height:20px;border-radius:50%;background:var(--el-color-warning-light-9);color:var(--mz-attention);font-size:13px;font-weight:700}
.risk-row strong{font-size:14px}
.risk-row p{margin:2px 0;color:var(--mz-text);font-size:13px;line-height:1.55}
.warning-codes{margin-bottom:10px}.warning-codes code{font-size:12px;color:var(--mz-text);overflow-wrap:anywhere}
.coverage-summary,.technical-meta{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px;margin:8px 0 12px}
.coverage-summary dd{font-size:var(--mz-number-size);font-weight:650;color:var(--mz-primary)}
.page-legend{display:flex;flex-wrap:wrap;gap:14px;font-size:13px;color:var(--mz-muted);margin-bottom:10px}
.page-legend span{display:flex;align-items:center;gap:5px}
.page-legend i{display:block;width:9px;height:9px;border:1px solid var(--mz-control-line);border-radius:2px;background:var(--mz-surface)}
.page-legend .legend-warning{border-color:var(--el-color-warning);background:var(--el-color-warning-light-9)}
.coverage-map{display:grid;grid-template-columns:repeat(auto-fill,minmax(68px,1fr));gap:7px;margin-bottom:10px}
.coverage-map .el-button{margin:0;min-height:36px;min-width:0;padding:0;font-variant-numeric:tabular-nums}
.technical-meta{grid-template-columns:repeat(2,minmax(0,1fr))}
.technical-collapse{margin-top:16px}
.diagnostics{display:grid;gap:8px;margin:4px 0 16px}
.diagnostic-row{padding:10px 12px;background:var(--mz-page);border-radius:6px}
.diagnostic-row p{margin-top:5px}
.diagnostic-row strong>span{font-weight:400;color:var(--mz-muted)}
.digest-list{margin:0}
.digest-list>div{padding:9px 0;border-bottom:1px solid var(--mz-row-line)}
.digest-list dt{color:var(--mz-muted);font-size:13px;margin-bottom:4px}
.digest-list dd{margin:0;display:flex;align-items:flex-start;gap:12px}
.digest-list code{font-size:12px;line-height:1.5;overflow-wrap:anywhere;flex:1;min-width:0;color:var(--mz-text)}
.digest-list .el-button{flex:none;margin:0}
.history-section :deep(.el-timeline){padding-left:4px;margin:12px 0 0}
.attempt-stage{margin-left:10px;color:var(--mz-muted);font-size:13px}
.reading-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:10px;margin-bottom:14px}
.reading-heading p{font-size:13px;color:var(--mz-muted);margin-top:4px}
.reading-heading .el-button{margin:0;flex:none}
.reading-toolbar,.chunk-toolbar,.chunk-summary{display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;margin:12px 0}
.reading-toolbar>span,.chunk-summary span{font-size:13px;color:var(--mz-muted)}
.reading-surface{border:1px solid var(--mz-row-line);border-radius:var(--mz-radius);padding:18px;background:var(--mz-surface);min-width:0;overflow:auto}
.source-body,.chunk-body,.range-row pre{white-space:pre-wrap;overflow-wrap:anywhere;font-size:14px;line-height:1.7;margin:0;border-radius:var(--mz-radius);background:var(--mz-page);padding:14px;color:var(--mz-text)}
.source-body{font-family:ui-monospace,Consolas,monospace;font-size:12px;max-height:65vh;overflow:auto}
.chunk-toolbar{padding:8px 0 10px;border-bottom:1px solid var(--mz-row-line)}
.chunk-jump{display:flex;align-items:center;gap:6px;color:var(--mz-muted);font-size:13px}
.chunk-jump :deep(.el-input-number){width:66px}
.chunk-summary>div{display:flex;align-items:center;gap:10px}
.chunk-body{min-height:68px}
.evidence-title{margin-top:22px}
.range-list{border-top:1px solid var(--mz-row-line)}
.range-row{padding:13px 0;border-bottom:1px solid var(--mz-row-line)}
.range-top,.range-top>div{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px}
.range-top>div{justify-content:flex-start}
.range-location{font-size:13px;color:var(--mz-primary)}
.range-offset{font-size:12px;color:var(--mz-muted);margin:4px 0 9px!important}
.range-row pre{padding:10px 12px;font-size:13px}
@media(max-width:600px){
  .document-heading{gap:10px}.document-mark{width:36px;height:36px;flex-basis:36px}
  .document-title-row{flex-direction:column;gap:7px}
  .document-actions .el-button{min-height:44px}
  .metric-strip{grid-template-columns:repeat(2,minmax(0,1fr))}
  .quality-metric{padding:11px 13px}.quality-metric:nth-child(3){border-left:0}
  .quality-metric:nth-child(n+3){border-top:1px solid var(--mz-control-line)}
  .detail-tabs :deep(.el-tabs__item){height:52px;padding-inline:8px}
  .detail-tabs :deep(.el-tabs__item) .mz-option-label{flex-direction:column;gap:3px;font-size:13px}
  .coverage-map{gap:6px}
  .coverage-map .el-button,.reading-heading .el-button{min-height:44px}
  .reading-surface{padding:12px}.reading-heading{flex-wrap:wrap}
  .digest-list dd{gap:8px}
}
</style>
