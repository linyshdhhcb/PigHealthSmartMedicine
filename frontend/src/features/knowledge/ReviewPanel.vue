<script setup lang="ts">
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { defineAsyncComponent, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElCollapse,
  ElCollapseItem,
  ElEmpty,
  ElInput,
  ElMessage,
  ElPagination,
} from 'element-plus'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { attachmentName, downloadAttachment, type AttachmentSource } from '@/shared/components/attachment-preview/attachment'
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
  <ElCard shadow="never" class="mz-list-page mz-list-surface"
    ><div class="mz-page-heading"><h1>我的专业复核</h1>
    <ElButton :loading="busy" @click="run(refresh)">刷新任务</ElButton></div>
    <ElAlert v-if="error" :title="error" type="warning" />
    <ElEmpty v-if="!rows.length && !busy" description="暂无待复核文档" />
    <article v-for="r in rows" :key="r.id">
      <div>
        <strong>{{ r.title }} · V{{ r.revision }}</strong>
        <p v-if="r.renewalUntil">续审至 {{r.renewalUntil}}</p>
        <p>{{ r.farmId ? '本场' : '公共' }} · {{ r.sourceKey }} · {{ time(r.expiresAt) }} 截止</p>
      </div>
      <ElButton link type="primary" :disabled="busy" @click="run(() => open(r.id))">核对材料</ElButton>
    </article>
  </ElCard>
  <MzDrawer v-model="visible" title="专业复核" size="min(720px,98vw)" :close-on-click-modal="false" destroy-on-close>
    <template v-if="detail">
      <h3>{{ detail.title }} · V{{ detail.revision }}</h3>
      <ElButton type="primary" :disabled="busy" @click="previewOriginal(detail)">预览原件</ElButton>
      <ElButton :disabled="busy" @click="download(detail)">下载原件</ElButton>
      <ElAlert v-if="detail.renewalUntil" type="warning" :closable="false"
        :title="'同原件续审。请核实资料是否可继续使用至 '+detail.renewalUntil+'（北京时间，含当日）。通过后仍须重新抽检发布。'" />
      <p>请对照原件检查缺页、表格、单位和适用范围。通过后仍需管理员抽检发布。</p>
      <ElCollapse
        ><ElCollapseItem title="质量报告">
          <pre>{{ JSON.stringify(JSON.parse(detail.report), null, 2) }}</pre>
        </ElCollapseItem>
        <ElCollapseItem title="清洗正文">
          <RichTextView :value="detail.markdown" />
          <ElCollapse><ElCollapseItem title="Markdown 源文（核对定位）"><pre>{{ detail.markdown }}</pre></ElCollapseItem></ElCollapse>
        </ElCollapseItem></ElCollapse
      >
      <h4>分块与原文位置</h4>
      <ElPagination
        v-model:current-page="page"
        layout="prev,pager,next"
        :page-size="1"
        :total="detail.chunks.length"
        :pager-count="5"
      />
      <pre>{{ detail.chunks[page - 1]?.body }}</pre>
      <p>{{ detail.chunks[page - 1]?.ranges }}</p>
      <ElInput
        v-model.trim="reason"
        type="textarea"
        placeholder="填写复核依据或需修正的问题"
        maxlength="1000"
        :rows="3"
      />
      <article>
        <ElButton :disabled="busy || !reason" @click="decide(detail, 'RETURN')">退回修改</ElButton>
        <ElButton :disabled="busy || !reason" type="primary" @click="decide(detail, 'APPROVE')"
          >复核通过</ElButton
        >
      </article>
    </template></MzDrawer
  >
  <AttachmentPreview v-if="original && visible" v-model="originalOpen" :source="original" />
</template>
<style scoped>
article {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 24px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
  flex-wrap: wrap;
}
p,
pre {
  font-size: 14px;
  line-height: 1.7;
  overflow-wrap: anywhere;
  color: var(--mz-text);
}
pre {
  white-space: pre-wrap;
  background: #f5f8f7;
  padding: 14px;
}
</style>
