import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { ApiFailure } from '../../api/errors.ts'
import type { useSession } from '../../stores/session.ts'

type Counts = { pending: number; unread: number }
type Session = Pick<ReturnType<typeof useSession>, 'farm' | 'platform' | 'base' | 'api' | 'restore' | 'restoreState' | 'busy'>

export function useInboxBadge(session: Session, scope: Readonly<Ref<string>>) {
  const counts = ref<Counts>({ pending: 0, unread: 0 })
  let timer: ReturnType<typeof setTimeout> | undefined
  let pending: object | undefined
  let due = false
  let disposed = false

  function updateBadge() {
    due = true
    void read()
  }

  async function read() {
    const sent = scope.value
    if (disposed || !due || pending || !sent || document.hidden ||
        session.restoreState !== 'ready' || session.busy) return
    clearTimeout(timer)
    const ticket = {}
    pending = ticket
    due = false
    const current = () => pending === ticket && sent === scope.value && !disposed
    const base = session.farm || session.platform ? session.base : '/me'
    try {
      const next = await session.api<Counts>(base + '/inbox-counts')
      if (current() && !due && Number.isSafeInteger(next?.pending) && next.pending >= 0 &&
          Number.isSafeInteger(next.unread) && next.unread >= 0) counts.value = next
    } catch (error) {
      // The session store handles 401 and context changes. Only a denied
      // scope needs another identity check. Keep drafts on network errors.
      if (current() && error instanceof ApiFailure &&
          ((error.status === 403 && error.code === 'ACTION_FORBIDDEN') ||
           (error.status === 404 && error.code === 'NOT_FOUND'))) {
        counts.value = { pending: 0, unread: 0 }
        due = false
        await session.restore()
      }
    } finally {
      if (current()) {
        pending = undefined
        // Coalesce mutations into one fresh count. Periodic polling starts
        // after completion, so a slow response never queues another tick.
        if (due) void read()
        else if (!document.hidden) timer = setTimeout(updateBadge, 30_000)
      }
    }
  }

  function visibility() {
    clearTimeout(timer)
    if (!document.hidden) updateBadge()
  }
  document.addEventListener('visibilitychange', visibility)
  watch(scope, () => {
    clearTimeout(timer)
    pending = undefined
    counts.value = { pending: 0, unread: 0 }
    updateBadge()
  }, { immediate: true })
  watch([() => session.restoreState, () => session.busy], () => { void read() })
  onScopeDispose(() => {
    disposed = true
    clearTimeout(timer)
    document.removeEventListener('visibilitychange', visibility)
  })
  return { counts, updateBadge }
}
