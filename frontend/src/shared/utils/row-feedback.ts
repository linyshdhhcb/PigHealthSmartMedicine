import { onUnmounted, ref } from 'vue'

// Mark only ids confirmed by a write and the subsequent list read. Never
// compare full records or infer an edit from filtering, sorting or paging.
export type RowChange = 'added' | 'updated'
type RowEffect = RowChange | 'moved'

export function useRowFeedback() {
  const active = ref<{ kind: RowEffect; ids: Set<string> }>()
  const reading = ref(false)
  const readFailed = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined

  function clear() {
    clearTimeout(timer)
    active.value = undefined
  }
  function mark(kind: RowEffect, ids: string[]) {
    clear()
    if (!ids.length) return
    active.value = { kind, ids: new Set(ids) }
    timer = setTimeout(clear, kind === 'moved' ? 220 : 1400)
  }
  function rowClass({ row }: { row: { id: string } }) {
    const change = active.value
    return change?.ids.has(row.id) ? 'mz-row-' + change.kind : ''
  }

  // These lists serialize writes and reads. Opening details after a list read
  // must not keep the list skeleton running or turn an empty result into an error.
  async function read<T>(request: () => Promise<T>) {
    clear()
    reading.value = true
    readFailed.value = false
    try {
      return await request()
    } catch (e) {
      readFailed.value = true
      throw e
    } finally {
      reading.value = false
    }
  }

  onUnmounted(clear)
  return { mark, clear, rowClass, read, reading, readFailed }
}
