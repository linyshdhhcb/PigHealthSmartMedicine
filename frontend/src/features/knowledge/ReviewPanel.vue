<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { BookOpen01Icon, ClipboardCheckIcon, Clock01Icon, Download04Icon, FileViewIcon, Layers01Icon, NoteEditIcon, RefreshIcon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, defineAsyncComponent, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElCollapse,
  ElCollapseItem,
  ElDescriptions,
  ElDescriptionsItem,
  ElEmpty,
  ElTag,
  ElInput,
  ElMessage,
  ElPagination,
} from 'element-plus'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { attachmentName, downloadAttachment, type AttachmentSource } from '@/shared/components/attachment-preview/attachment'
import { decodeRanges, decodeReport, qualityVerdict, rangeLocation } from './components/ingestion-detail'
import { knowledgeOriginal } from './components/formats'
const AttachmentPreview = defineAsyncComponent(() => import('@/shared/components/attachment-preview/AttachmentPreview.vue'))
const originalOpen = ref(false), original = ref<AttachmentSource>()
let alive = true
onUnmounted(() => { alive = false })
import { time, err } from '@/shared/utils/format'
type Task = {
  id: string
  title: string
  revision: number
  sourceKey: string
  farmId: string | null
  expiresAt: string
  renewalUntil?: string
  rowVersion: number
  manifestDigest: string
  reportDigest: string
  extension: string
}
type Material = Task & {
  markdown: string
  report: string
  chunks: { body: string; ordinal: number; ranges: string }[]
}
const props = defineProps<{ target: string }>(),
  emit = defineEmits<{ changed: [] }>()
const s = useSession(),
  path = '/review-assignments'
const rows = ref<Task[]>([]),
  detail = ref<Material>(),
  visible = ref(false),
  reason = ref(''),
  busy = ref(false),
  error = ref(''),
  page = ref(1)
const chunk = computed(() => detail.value?.chunks[page.value - 1])
const ranges = computed(() => decodeRanges(chunk.value?.ranges))
const report = computed(() => decodeReport(detail.value?.report))
const verdict = computed(() => qualityVerdict(report.value?.conclusion))
async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (e) {
    if (!alive) return
    error.value = err(e)
    ElMessage.error(error.value)
  } finally {
    busy.value = false
  }
}
async function refresh() {
  rows.value = await s.api(path)
}
async function open(id: string) {
  detail.value = await s.api(path + '/' + id + '/materials')
  reason.value = ''
  page.value = 1
  visible.value = true
}
onMounted(() =>
  run(async () => {
    await refresh()
    if (props.target) {
      if (rows.value.some((r) => r.id === props.target)) await open(props.target)
      else error.value = '任务已办结、过期或不属于当前空间。'
    }
  }),
)
function originalSource(task: Task): AttachmentSource {
  const originalPath = path + '/' + task.id + '/original'
  return knowledgeOriginal(originalPath, task.title, task.extension)
}
function previewOriginal(task: Task) {
  original.value = originalSource(task)
  originalOpen.value = true
}
function download(task: Task) {
  run(async () => {
    const source = originalSource(task)
    const blob = await s.apiBlob(source.previewPath ?? source.path, undefined, source.previewRepresentation ?? 'binary')
    if (alive) downloadAttachment(blob, attachmentName(source))
  })
}
function decide(task: Task, decision: string) {
  run(async () => {
    await s.api(
      path + '/' + task.id + '/decisions',
      'POST',
      {
        decision,
        reason: reason.value,
        manifestDigest: task.manifestDigest,
        reportDigest: task.reportDigest,
      },
      task.rowVersion,
    )
    visible.value = false
    detail.value = undefined
    emit('changed')
    ElMessage.success('已提交专业复核意见')
    await refresh()
  })
}
watch(visible, (open) => { if (!open) { originalOpen.value = false; original.value = undefined } }, { flush: 'sync' })
</script>
<template>
  <section class="mz-list-page">
    <header class="mz-page-heading">
      <h1><img src="/icons/review.svg" alt="" />我的专业复核</h1>
      <ElButton :loading="busy" @click="run(refresh)">
        <HugeiconsIcon v-if="!busy" :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新任务
      </ElButton>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <ElAlert v-if="error" :title="error" type="warning" />
      <ElEmpty v-else-if="!rows.length && !busy" description="暂无待复核文档" />
      <div v-if="rows.length" class="mz-record-stack">
        <article v-for="r in rows" :key="r.id">
          <img src="/icons/document.svg" alt="" width="38" height="38" />
          <div class="document">
            <div class="mz-action-group"><strong>{{ r.title }}</strong><ElTag>V{{ r.revision }}</ElTag></div>
            <div class="mz-action-group">
              <ElTag type="info" effect="plain">{{ r.farmId ? '本场' : '公共' }}</ElTag>
              <span>{{ r.sourceKey }}</span>
              <span class="mz-fact-label"><HugeiconsIcon :icon="Clock01Icon" :size="16" aria-hidden="true" />{{ time(r.expiresAt) }} 截止</span>
              <ElTag v-if="r.renewalUntil" type="warning">续审至 {{ r.renewalUntil }}</ElTag>
            </div>
          </div>
          <ElButton :icon="actionIcon.verify" link type="primary" :disabled="busy" @click="run(() => open(r.id))">核对材料</ElButton>
        </article>
      </div>
    </ElCard>
  </section>
  <MzDrawer v-model="visible" title="专业复核" :title-icon="ClipboardCheckIcon"
    size="min(720px,100vw)" :close-on-click-modal="false" destroy-on-close>
    <div v-if="detail" class="mz-detail-stack materials">
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="BookOpen01Icon" :size="18" aria-hidden="true" />{{ detail.title }}</h3>
        <ElDescriptions class="mz-facts" border :column="1" label-width="94px">
          <ElDescriptionsItem label="文档来源">{{ detail.farmId ? '本场' : '公共' }} · {{ detail.sourceKey }}</ElDescriptionsItem>
          <ElDescriptionsItem label="文档版本"><ElTag>V{{ detail.revision }}</ElTag></ElDescriptionsItem>
          <ElDescriptionsItem label="复核截止">{{ time(detail.expiresAt) }}</ElDescriptionsItem>
        </ElDescriptions>
        <div class="mz-action-group">
          <ElButton type="primary" :disabled="busy" @click="previewOriginal(detail)">
            <HugeiconsIcon :icon="FileViewIcon" :size="16" aria-hidden="true" />预览原件
          </ElButton>
          <ElButton :disabled="busy" @click="download(detail)">
            <HugeiconsIcon :icon="Download04Icon" :size="16" aria-hidden="true" />下载原件
          </ElButton>
        </div>
        <ElAlert v-if="detail.renewalUntil" type="warning" :closable="false"
          :title="'同原件续审。请核实资料是否可继续使用至 '+detail.renewalUntil+'（北京时间，含当日）。通过后仍须重新抽检发布。'" />
        <p class="mz-detail-note">请对照原件检查缺页、表格、单位和适用范围。通过后仍需管理员抽检发布。</p>
        <ElCollapse>
          <ElCollapseItem title="质量报告">
            <ElAlert :type="verdict.type" :title="verdict.title" :description="verdict.description" :closable="false" show-icon />
            <pre>{{ report ? JSON.stringify(report, null, 2) : detail.report }}</pre>
          </ElCollapseItem>
          <ElCollapseItem title="清洗正文">
            <RichTextView :value="detail.markdown" />
            <ElCollapse>
              <ElCollapseItem title="Markdown 源文（核对定位）"><pre>{{ detail.markdown }}</pre></ElCollapseItem>
            </ElCollapse>
          </ElCollapseItem>
        </ElCollapse>
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="Layers01Icon" :size="18" aria-hidden="true" />分块与原文位置</h3>
        <ElPagination v-model:current-page="page" layout="prev,pager,next"
          :page-size="1" :total="detail.chunks.length" :pager-count="5" />
        <template v-if="chunk">
          <div v-for="(r, i) in ranges" :key="i" class="mz-action-group">
            <ElTag v-for="part in rangeLocation(r)" :key="part" effect="plain">{{ part }}</ElTag>
            <span>正文 {{ r.markdownStart }}–{{ r.markdownEnd }}</span>
          </div>
          <pre class="mz-detail-note">{{ chunk.body }}</pre>
          <ElCollapse>
            <ElCollapseItem title="原始定位数据"><pre>{{ chunk.ranges }}</pre></ElCollapseItem>
          </ElCollapse>
        </template>
        <ElEmpty v-else description="暂无分块" :image-size="64" />
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="NoteEditIcon" :size="18" aria-hidden="true" />复核意见</h3>
        <ElInput v-model.trim="reason" type="textarea" aria-label="复核意见"
          placeholder="填写复核依据或需修正的问题" maxlength="1000" :rows="3" />
        <div class="mz-action-group">
          <ElButton :icon="actionIcon.returnEdit" :disabled="busy || !reason" @click="decide(detail, 'RETURN')">退回修改</ElButton>
          <ElButton :icon="actionIcon.check" :disabled="busy || !reason" type="primary" @click="decide(detail, 'APPROVE')">复核通过</ElButton>
        </div>
      </section>
    </div>
  </MzDrawer>
  <AttachmentPreview v-if="original && visible" v-model="originalOpen" :source="original" />
</template>
<style scoped>
article { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.document { display: grid; flex: 1 1 min(280px, 75%); gap: 6px; min-width: 0; }
.document strong { color: var(--mz-heading); font-size: 16px; font-weight: 600; }
.materials { max-width: 860px; margin-inline: auto; }
.el-button svg { margin-right: 6px; }
pre { white-space: pre-wrap; overflow-wrap: anywhere; color: var(--mz-text); line-height: 1.75; }
@media (max-width: 760px) {
  article .el-button { min-height: 44px; margin-left: auto; }
}
</style>
