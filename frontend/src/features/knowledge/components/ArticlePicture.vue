<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref, watch, onMounted, onBeforeUnmount, computed } from 'vue'
import { ElButton } from 'element-plus'
import { useSession } from '@/stores/session'
import { imageIdPattern } from '@/shared/components/rich-text/trustedImages'
const props = defineProps<{ id?: string | null; articleId?: string; alt: string; eager?: boolean; contain?: boolean }>()
const s = useSession(), host = ref<HTMLElement>(), url = ref(''), failed = ref(false), visible = ref(false)
const path = computed(() => {
  if (!props.id || !imageIdPattern.test(props.id)) return ''
  if (s.platform) return `/platform/articles/images/${props.id}/content`
  return s.farm && props.articleId && imageIdPattern.test(props.articleId) ? `/farms/${s.farm.id}/articles/${props.articleId}/images/${props.id}/content` : ''
})
let ctl: AbortController | undefined, observer: IntersectionObserver | undefined, epoch = 0
function clear() { epoch++; ctl?.abort(); if (url.value) URL.revokeObjectURL(url.value); url.value = ''; failed.value = false }
async function load() {
  clear()
  if (!path.value || !(visible.value || props.eager)) return
  const mine = epoch; const controller = ctl = new AbortController()
  try {
    const blob = await s.apiBlob(path.value, controller.signal)
    if (mine !== epoch || controller.signal.aborted) return
    if (!['image/jpeg','image/png'].includes(blob.type.split(';')[0]!) || blob.size > 8 * 1024 * 1024 || !blob.size) throw new Error('图片无效')
    url.value = URL.createObjectURL(blob)
  } catch { if (mine === epoch && !controller.signal.aborted) failed.value = true }
}
function onImageError() { if (url.value) URL.revokeObjectURL(url.value); url.value = ''; failed.value = true }
watch([path, () => s.me?.user.sessionId, () => s.me?.user.contextVersion, visible], load)
onMounted(() => {
  if (props.eager || !('IntersectionObserver' in window)) visible.value = true
  else { observer = new IntersectionObserver(entries => { if (entries.some(e => e.isIntersecting)) { visible.value = true; observer?.disconnect() } }, { rootMargin: '120px' }); if (host.value) observer.observe(host.value) }
})
onBeforeUnmount(() => { observer?.disconnect(); clear() })
</script>
<template>
  <div ref="host" class="article-picture" :class="{'has-image':url,'fit-contain':contain}">
    <img v-if="url" :src="url" :alt="alt" decoding="async" @error="onImageError" />
    <div v-else class="picture-placeholder">
      <img src="/icons/document.svg" alt="" />
      <span>{{ !id ? '无封面' : failed ? '图片暂不可用' : '图片加载中' }}</span>
      <ElButton :icon="actionIcon.retry" v-if="failed" size="small" text @click="load">重试</ElButton>
    </div>
  </div>
</template>
<style scoped>
.article-picture{aspect-ratio:16/9;min-width:0;background:var(--mz-page);border:1px solid var(--mz-row-line);border-radius:8px;overflow:hidden;display:grid;grid-template-columns:minmax(0,1fr);grid-template-rows:minmax(0,1fr);place-items:center}.article-picture>img{width:100%;height:100%;object-fit:cover;display:block;min-height:0;min-width:0}.article-picture.fit-contain>img{object-fit:contain}.picture-placeholder{display:grid;justify-items:center;gap:4px;color:var(--mz-muted);font-size:12px;text-align:center;padding:8px}.picture-placeholder img{width:24px;height:24px;opacity:.6}
</style>