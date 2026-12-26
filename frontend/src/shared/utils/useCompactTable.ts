import { onUnmounted, ref } from 'vue'

// Wide tables can opt into a compact record layout before the default mobile breakpoint.
export function useCompactTable(maxWidth = 760) {
  const media = window.matchMedia(`(max-width: ${maxWidth}px)`)
  const compact = ref(media.matches)
  const update = () => { compact.value = media.matches }
  media.addEventListener('change', update)
  onUnmounted(() => media.removeEventListener('change', update))
  return compact
}
