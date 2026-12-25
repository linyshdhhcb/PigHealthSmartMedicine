<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { ElAlert, ElButton, ElInputNumber, ElTag } from 'element-plus'
import { getDocument, GlobalWorkerOptions, type PDFDocumentProxy, type PDFDocumentLoadingTask, type RenderTask } from 'pdfjs-dist'
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url'
const props = defineProps<{ file: Blob }>()
const emit = defineEmits<{ rendered: []; error: [error: Error] }>()
GlobalWorkerOptions.workerSrc = workerUrl
const canvas = ref<HTMLCanvasElement>()
const container = ref<HTMLElement>()
const pdf = shallowRef<PDFDocumentProxy>()
const page = ref(1), zoom = ref(100), count = ref(0), loading = ref(true)
const status = ref('')
let disposed = false, generation = 0
let documentTask: PDFDocumentLoadingTask | undefined
let renderTask: RenderTask | undefined
let resize: ResizeObserver | undefined
const assetRoot = new URL(import.meta.env.BASE_URL + 'pdf-preview-assets/', location.origin).href

async function render() {
  const ticket = ++generation
  const previous = renderTask
  previous?.cancel()
  await previous?.promise.catch(() => {})
  if (disposed || ticket !== generation || !pdf.value || !canvas.value || !container.value) return
  loading.value = true
  try {
    const current = await pdf.value.getPage(page.value)
    if (disposed || ticket !== generation || !canvas.value || !container.value) return
    const natural = current.getViewport({ scale: 1 })
    const available = Math.max(240, container.value.clientWidth - 24)
    const scale = Math.max(.1, Math.min(3, available / natural.width * zoom.value / 100))
    const viewport = current.getViewport({ scale })
    // Bound one page's bitmap rather than accumulating canvases for a long PDF.
    const pixelRatio = Math.min(devicePixelRatio || 1, 2, 4096 / Math.max(viewport.width, viewport.height),
      Math.sqrt(12_000_000 / (viewport.width * viewport.height)))
    canvas.value.width = Math.max(1, Math.floor(viewport.width * pixelRatio))
    canvas.value.height = Math.max(1, Math.floor(viewport.height * pixelRatio))
    canvas.value.style.width = Math.ceil(viewport.width) + 'px'
    canvas.value.style.height = Math.ceil(viewport.height) + 'px'
    renderTask = current.render({
      canvas: canvas.value,
      viewport,
      transform: [pixelRatio, 0, 0, pixelRatio, 0, 0],
    })
    await renderTask.promise
    if (disposed || ticket !== generation) return
    status.value = '原件第 ' + page.value + ' / ' + count.value + ' 页'
    emit('rendered')
  } catch (error) {
    if (!disposed && ticket === generation && !(error instanceof Error && error.name === 'RenderingCancelledException'))
      emit('error', new Error('PDF 页面无法渲染，请下载原件'))
  } finally {
    if (!disposed && ticket === generation) loading.value = false
  }
}
onMounted(async () => {
  try {
    const data = new Uint8Array(await props.file.arrayBuffer())
    if (disposed) return
    // Only use local bytes, local worker and packaged fonts/CMaps. No viewer,
    // JS scripting manager, annotation link layer, external URL or remote fetch.
    documentTask = getDocument({
      data, cMapUrl: assetRoot + 'cmaps/', cMapPacked: true,
      standardFontDataUrl: assetRoot + 'standard_fonts/', wasmUrl: assetRoot + 'wasm/',
      iccUrl: assetRoot + 'iccs/', useWorkerFetch: true,
      enableXfa: false, maxImageSize: 24_000_000, canvasMaxAreaInBytes: 48_000_000,
    })
    documentTask.onPassword = () => {
      if (!disposed) emit('error', new Error('PDF 已加密，请下载原件后使用本地阅读器打开'))
      void documentTask?.destroy().catch(() => {})
    }
    const result = await documentTask.promise
    if (disposed) return
    pdf.value = result
    count.value = result.numPages
    await nextTick()
    if (container.value && typeof ResizeObserver !== 'undefined') {
      let width = container.value.clientWidth
      resize = new ResizeObserver(() => {
        if (!container.value || width === container.value.clientWidth) return
        width = container.value.clientWidth
        void render()
      })
      resize.observe(container.value)
    }
    await render()
  } catch {
    if (!disposed) emit('error', new Error('PDF 无法解析，请下载原件核对文件'))
  }
})
watch([page, zoom], () => { void render() })
onBeforeUnmount(() => {
  disposed = true
  ++generation
  resize?.disconnect()
  renderTask?.cancel()
  void documentTask?.destroy().catch(() => {})
  pdf.value = undefined
  if (canvas.value) { canvas.value.width = 0; canvas.value.height = 0 }
})
</script>
<template>
  <div class="pdf-canvas-preview">
    <div class="pdf-controls" aria-label="PDF 阅读控制">
      <ElButton :disabled="page <= 1 || !count" @click="page--">上一页</ElButton>
      <ElInputNumber v-model="page" :min="1" :max="count || 1" :disabled="!count" :controls="false" aria-label="PDF 页码" />
      <span>/ {{ count || '—' }} 页</span>
      <ElButton :disabled="page >= count" @click="page++">下一页</ElButton>
      <ElButton :disabled="zoom <= 50 || !count" aria-label="缩小 PDF" @click="zoom -= 25">−</ElButton>
      <ElTag>{{ zoom }}%</ElTag>
      <ElButton :disabled="zoom >= 200 || !count" aria-label="放大 PDF" @click="zoom += 25">+</ElButton>
      <ElButton :disabled="!count || zoom === 100" @click="zoom = 100">适合宽度</ElButton>
    </div>
    <ElAlert v-if="loading" type="info" :closable="false" title="正在渲染 PDF 页面…" />
    <div ref="container" class="pdf-scroll">
      <canvas ref="canvas" role="img" :aria-label="status || 'PDF 原件页面'" />
    </div>
    <span class="pdf-status" role="status">{{ status }}</span>
  </div>
</template>
<style scoped>
.pdf-controls { display:flex; flex-wrap:wrap; align-items:center; gap:8px; padding:8px 0 12px; }
.pdf-controls :deep(.el-button) { margin-left:0; }
.pdf-controls :deep(.el-input-number) { width:60px; }
.pdf-scroll { background:var(--el-fill-color-light); border:1px solid var(--el-border-color-light); border-radius:8px; padding:12px; overflow:auto; max-height:65vh; min-height:180px; }
canvas { display:block; background:#fff; box-shadow:0 2px 12px #0002; margin:0 auto; }
.pdf-status { display:block; font-size:13px; color: var(--el-text-color-secondary); padding-top:8px; }
@media(max-width:600px) { .pdf-controls :deep(.el-button) { min-height:44px; } .pdf-scroll { max-height:57vh; } }
</style>
