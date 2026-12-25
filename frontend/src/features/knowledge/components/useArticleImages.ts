import { onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useSession } from '@/stores/session'
import { imageIdPattern, type TrustedImages } from '@/shared/components/rich-text/trustedImages'
export function useArticleImages() {
  const s = useSession(), ids = reactive(new Set<string>()), urls = reactive<Record<string,string>>({}), failed = reactive(new Set<string>()), loading = ref(false)
  let controller = new AbortController(), epoch = 0
  const trusted: TrustedImages = { allowed: id => ids.has(id), url: id => urls[id] }
  function clear() { epoch++; controller.abort(); controller = new AbortController(); ids.clear(); failed.clear(); for (const url of Object.values(urls)) URL.revokeObjectURL(url); Object.keys(urls).forEach(id => delete urls[id]); loading.value = false }
  async function get(id: string, articleId?: string) {
    if (!imageIdPattern.test(id) || !ids.has(id)) return
    const mine = epoch, signal = controller.signal
    const path = s.platform ? `/platform/articles/images/${id}/content` : s.farm && articleId ? `/farms/${s.farm.id}/articles/${articleId}/images/${id}/content` : ''
    if (!path) return
    try { const blob = await s.apiBlob(path, signal); if (mine !== epoch || signal.aborted) return
      if (!['image/png','image/jpeg'].includes(blob.type.split(';')[0]!) || !blob.size || blob.size > 8 * 1024 * 1024) throw Error('invalid image')
      if (urls[id]) URL.revokeObjectURL(urls[id]!); urls[id] = URL.createObjectURL(blob); failed.delete(id)
    } catch { if (mine === epoch && !signal.aborted) failed.add(id) }
  }
  async function load(values: string[], articleId?: string) { clear(); const mine = epoch
    const queue = [...new Set(values.filter(id => imageIdPattern.test(id)))].slice(0,20); queue.forEach(id => ids.add(id)); loading.value=true
    await Promise.all(Array.from({length:Math.min(3,queue.length)}, async () => { while (queue.length && mine===epoch) { const id = queue.shift()!; await get(id, articleId) } }))
    if (mine===epoch) loading.value=false
  }
  async function retry(articleId?: string) { const queue = [...failed]; for (const id of queue) { if (!ids.has(id)) break; await get(id, articleId) } }
  async function add(id: string) { if (!imageIdPattern.test(id)) throw Error('未取得有效图片标识'); ids.add(id); await get(id) }
  watch([() => s.me?.user.sessionId, () => s.me?.user.contextVersion], clear, {flush: 'sync'})
  onBeforeUnmount(clear)
  return { trusted, loading, failed, load, add, clear, retry }
}