<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import { BookOpen01Icon, FileCodeIcon } from '@hugeicons/core-free-icons'
import { computed, defineAsyncComponent, onBeforeUnmount, onErrorCaptured, ref, shallowRef, watch } from 'vue'
import { ElAlert, ElButton, ElEmpty, ElImage, ElPagination, ElSkeleton, ElTabPane, ElTabs, ElTag } from 'element-plus'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { err } from '@/shared/utils/format'
import { attachmentName, decodeText, downloadAttachment, previewKind, rasterMime, validateSignature, type AttachmentSource } from './attachment'

const PdfCanvas = defineAsyncComponent(() => import('./PdfCanvas.vue'))
const StructuredPreview = defineAsyncComponent(() => import('./StructuredPreview.vue'))
// vue-files-preview 1.0.43's deep imports still share its heavyweight
// aggregation graph. Reserve it for guarded Office documents only; normal
// PDF/text/image previews never download that chunk.
const DocxPreview = defineAsyncComponent(() => import('vue-files-preview/es/packages/preview/supports/docx-preview/index.mjs'))
const props = defineProps<{ modelValue: boolean; source?: AttachmentSource }>()
const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()
const s = useSession()
const visible = computed({ get: () => props.modelValue, set: (v: boolean) => emit('update:modelValue', v) })
const kind = computed(() => props.source?.kind ?? previewKind(props.source?.extension ?? ''))
const isStructured = computed(() => ['csv','xlsx','pptx','epub','odt','rtf'].includes(kind.value))
const officeFallback = ref(false)
const label = computed(() => props.source ? attachmentName(props.source) : '原件')
const blob = shallowRef<Blob>()
const text = ref('')
const localUrl = ref('')
const status = ref<'idle' | 'loading' | 'ready' | 'error'>('idle')
const error = ref('')
const downloadBusy = ref(false)
const tab = ref('preview')
const textPage=ref(1)
const textPages=computed(()=>Math.max(1,Math.ceil(text.value.length/180000)))
const pagedText=computed(()=>text.value.slice((textPage.value-1)*180000,textPage.value*180000))
let request: AbortController | undefined
let downloadRequest: AbortController | undefined
let sequence = 0

function clear() {
  ++sequence
  request?.abort()
  downloadRequest?.abort()
  request = downloadRequest = undefined
  downloadBusy.value = false
  if (localUrl.value) URL.revokeObjectURL(localUrl.value)
  localUrl.value = ''
  blob.value = undefined
  text.value = ''
  error.value = ''
  status.value = 'idle'
  tab.value = 'preview'
  textPage.value = 1
  officeFallback.value = false
}
async function load() {
  clear()
  const source = props.source
  if (!props.modelValue || !source || kind.value === 'unsupported') return
  const ticket = sequence
  const mode = kind.value
  const controller = request = new AbortController()
  status.value = 'loading'
  const active = () => props.modelValue && ticket === sequence && !controller.signal.aborted
  try {
    const bytes = await s.apiBlob(source.previewPath ?? source.path, controller.signal, source.previewRepresentation ?? 'binary')
    if (!active()) return
    if (!bytes.size) throw new Error('原件为空')
    // Existing knowledge upload limit is 8 MB. Bound reusable previews too.
    if (bytes.size > 16 * 1024 * 1024) throw new Error('文件较大，请下载原件阅读')
    await validateSignature(bytes, mode, source.extension)
    if (mode === 'markdown' || mode === 'text') {
      // Text reader pages the original content instead of building an unbounded DOM.
      const decoded = await decodeText(bytes)
      if (!active()) return
      text.value = decoded
    }
    if (mode === 'docx') {
      const { validateDocx } = await import('./officeGuard')
      try { await validateDocx(bytes) } catch { officeFallback.value = true }
    }
    if (!active()) return
    if (mode === 'image') {
      // Use our own URL rather than library File mode (which does not revoke it).
      localUrl.value = URL.createObjectURL(bytes.slice(0, bytes.size, rasterMime(source.extension)))
    }
    blob.value = mode === 'docx' ? new File([bytes], 'preview.docx', {
        type: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
      }) : bytes
    status.value = 'ready'
  } catch (e) {
    if (!active()) return
    error.value = err(e)
    status.value = 'error'
  }
}
async function download() {
  const source = props.source
  if (!source || downloadBusy.value || !props.modelValue) return
  const ticket = sequence
  const controller = downloadRequest = new AbortController()
  downloadBusy.value = true
  try {
    // Reauthorize each download; an old preview is not a bearer capability.
    const bytes = await s.apiBlob(source.previewPath ?? source.path, controller.signal, source.previewRepresentation ?? 'binary')
    if (props.modelValue && ticket === sequence && !controller.signal.aborted)
      downloadAttachment(bytes, attachmentName(source))
  } catch (e) {
    if (ticket === sequence && !controller.signal.aborted) error.value = err(e)
  } finally {
    if (ticket === sequence) downloadBusy.value = false
  }
}
function docxRenderError() { officeFallback.value = true }
function renderError(e: unknown) {
  if (status.value !== 'ready' || !props.modelValue) return
  error.value = e instanceof Error ? e.message : '原件无法预览，请下载阅读'
  if (localUrl.value) URL.revokeObjectURL(localUrl.value)
  localUrl.value = ''
  blob.value = undefined
  text.value = ''
  status.value = 'error'
}
// Close on session revalidation, logout, account/space changes, or parent close.
// flush:sync prevents a teleported dialog from displaying old privileged bytes.
watch(() => [s.restoreState, s.me?.user.sessionId, s.me?.user.id, s.me?.user.spaceId, s.me?.user.contextVersion],
  () => { clear(); if (props.modelValue) visible.value = false }, { flush: 'sync' })
watch(() => [props.modelValue, props.source?.path, props.source?.extension], () => { void load() }, { immediate: true, flush: 'sync' })
onErrorCaptured(() => { renderError(new Error('预览组件加载失败，请重试或下载原件')); return false })
onBeforeUnmount(clear)
function blockLink(e: Event) {
  if (e.target instanceof Element && e.target.closest('a')) { e.preventDefault(); e.stopPropagation() }
}
</script>

<template>
  <MzDialog v-model="visible" :title="'原件预览 · ' + label" width="min(96vw,1080px)"
    append-to-body destroy-on-close :close-on-click-modal="false" @close="clear">
    <div class="attachment-meta">
      <ElTag>{{ (source?.extension || '文件').toUpperCase().split('/').pop() }}</ElTag>
      <span v-if="blob">{{ Math.max(1, Math.round(blob.size / 1024)) }} KiB</span>
      <span>原件内容仅在当前浏览器内读取</span>
    </div>
    <ElSkeleton v-if="status === 'loading'" animated :rows="6" aria-label="正在加载原件" />
    <ElAlert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <ElEmpty v-if="kind === 'unsupported'" description="该格式暂不支持安全在线预览，请下载原件" />
    <ElEmpty v-else-if="status === 'error'" description="未能预览原件，可重试或下载阅读" />
    <div v-else-if="status === 'ready' && blob" class="attachment-content">
      <Suspense>
        <template #default>
          <PdfCanvas v-if="kind === 'pdf'" :file="blob" :initial-page="source?.initialPdfPage" @error="renderError" />
          <div v-else-if="kind === 'markdown'">
          <ElPagination v-if="textPages>1" v-model:current-page="textPage" :page-size="1" :total="textPages" layout="prev,pager,next" :pager-count="5"/>
          <ElTabs v-model="tab">
            <ElTabPane label="阅读" name="preview">
              <template #label><span class="mz-option-label"><HugeiconsIcon :icon="BookOpen01Icon" :size="16" aria-hidden="true" />阅读</span></template>
              <RichTextView :value="pagedText" />
            </ElTabPane>
            <ElTabPane label="Markdown 源文" name="source">
              <template #label><span class="mz-option-label"><HugeiconsIcon :icon="FileCodeIcon" :size="16" aria-hidden="true" />Markdown 源文</span></template>
              <pre>{{ pagedText }}</pre>
            </ElTabPane>
          </ElTabs></div>
          <div v-else-if="kind === 'text'">
            <ElAlert v-if="source?.extension !== 'txt'" type="info" :closable="false" title="原件源文 · 不执行 HTML、XML、脚本或外部链接"/>
            <ElPagination v-if="textPages>1" v-model:current-page="textPage" :page-size="1" :total="textPages" layout="prev,pager,next" :pager-count="5"/>
            <pre>{{ pagedText }}</pre>
          </div>
          <ElImage v-else-if="kind === 'image'" :src="localUrl" fit="contain" :alt="label" class="raster-preview" @error="renderError(new Error('图片无法解码，请下载原件'))" />
          <StructuredPreview v-else-if="isStructured || (kind === 'docx' && officeFallback)" :file="blob" :kind="kind" :extension="source?.extension ?? ''" @error="renderError"/>
          <div v-else-if="kind === 'docx'" class="office-content" @click.capture="blockLink" @auxclick.capture="blockLink">
            <DocxPreview :file="blob" :options="{ renderAltChunks: false, renderComments: false, useBase64URL: true }" @error="docxRenderError" />
          </div>
        </template>
        <template #fallback><ElSkeleton animated :rows="5" /></template>
      </Suspense>
    </div>
    <template #footer>
      <div class="attachment-actions">
        <ElButton :icon="actionIcon.cancel" @click="visible = false">关闭</ElButton>
        <ElButton :icon="actionIcon.retry" v-if="status === 'error'" @click="load">重试预览</ElButton>
        <ElButton :icon="actionIcon.download" type="primary" :loading="downloadBusy" :disabled="!source" @click="download">下载原件</ElButton>
      </div>
    </template>
  </MzDialog>
</template>

<style scoped>
.attachment-meta { display:flex; flex-wrap:wrap; align-items:center; gap:10px; color:var(--el-text-color-secondary); margin-bottom:14px; overflow-wrap:anywhere; }
.attachment-content { min-height:160px; max-height:70vh; overflow:auto; }
.attachment-actions { display:flex; flex-wrap:wrap; justify-content:flex-end; gap:8px; }
.attachment-actions :deep(.el-button) { margin-left:0; }
.attachment-content pre, .attachment-content :deep(.txt-preview) { white-space:pre-wrap; overflow-wrap:anywhere; line-height:1.7; margin:0; padding:12px; }
.raster-preview { display:block; max-width:100%; max-height:65vh; margin:auto; }
.raster-preview :deep(img) { max-height:65vh; }
.office-content { overflow:auto; }
.office-content :deep(a) { pointer-events:none; color:inherit; text-decoration:none; }
@media(max-width:600px) { .attachment-actions :deep(.el-button) { min-height:44px; } .attachment-content { max-height:62vh; } }
</style>
