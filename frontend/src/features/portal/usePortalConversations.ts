import { computed, nextTick, onActivated, onDeactivated, ref, watch } from 'vue'
import { ApiFailure } from '@/api/errors'
import { useSession } from '@/stores/session'
import type { Reference } from './catalog'

export type Citation = (Reference | { kind: 'PUBLICATION'; slug: string; title: string }) & { key: string }
interface Answer { answer: string; mode: 'GENERATED' | 'RETRIEVAL' | 'SAFETY' | 'NO_MATCH'; references: Citation[] }
interface Summary { id: string; title: string; version: number; updatedAt: string; turnCount: number }
interface Turn { id: string; sequence: number; question: string; answer: Answer | null; createdAt: string }
interface Detail { conversation: Summary; turns: Turn[] }
interface StreamEvent { text?: string; code?: string; conversation?: Summary; turn?: Turn }
interface Request { conversationId: string | null; question: string; version: number; requestId: string }

const base = '/me/portal-conversations'
const failures: Record<string, string> = {
  VERSION_CONFLICT: '会话已在其他页面更新，请查看最新记录后再操作。',
  NOT_FOUND: '此会话已删除或无法访问。',
  EVIDENCE_CHANGED: '引用的公开资料已更新，请重新提问。',
  REQUEST_CONFLICT: '正在核对上次提问，请稍后刷新会话。',
  DOMAIN_VALIDATION: '请输入有效的问题或会话标题。',
  CANCELLED: '已停止生成。',
  RATE_LIMITED: '提问过于频繁，请稍后再试。',
}

export function usePortalConversations() {
  const s = useSession()
  const account = computed(() => s.me && [s.me.user.id, s.me.user.sessionId, s.me.user.contextVersion].join('/'))
  const active = ref(false)
  const ready = computed(() => active.value && !!account.value && s.restoreState === 'ready')
  const history = ref<Summary[]>([]), loadingHistory = ref(false), more = ref(false), listError = ref(false)
  const selected = ref<Summary>(), turns = ref<Turn[]>([]), transcript = ref<HTMLElement>()
  const composer = ref<HTMLElement>()
  const loading = ref(false), saving = ref(false), loadFailed = ref(false)
  const question = ref(''), pending = ref(false), error = ref(''), stage = ref(''), partial = ref('')
  const historyOpen = ref(false), renameOpen = ref(false), deleteOpen = ref(false), title = ref('')
  const hasEarlier = computed(() => (selected.value?.turnCount ?? 0) > turns.value.length)
  let listId = 0, view = 0, offset = 0
  let currentId: string | null = null
  let attempt: Request | undefined
  let stream: AbortController | undefined

  async function list(append = false) {
    if (!ready.value) return
    const id = ++listId
    const start = append ? offset : 0
    listError.value = false
    loadingHistory.value = true
    try {
      const page = await s.api<Summary[]>(base + '?offset=' + start)
      if (id !== listId) return
      const known = new Set(append ? history.value.map(row => row.id) : [])
      history.value = append ? [...history.value, ...page.filter(row => !known.has(row.id))] : page
      offset = start + page.length
      more.value = page.length === 20
    } catch {
      if (id === listId) listError.value = true
    } finally {
      if (id === listId) loadingHistory.value = false
    }
  }

  function scrollToLatest(follow = false) {
    const id = view
    void nextTick(() => {
      const el = transcript.value
      if (id !== view || !el) return
      el.scrollTop = el.scrollHeight
      if (follow) composer.value?.scrollIntoView({ block: 'nearest' })
    })
  }

  // Abort locally first. Never send a cancellation under a replacement identity.
  function interrupt(notify: boolean) {
    if (!stream) return
    stream.abort()
    stream = undefined
    pending.value = false
    stage.value = partial.value = ''
    if (notify && attempt && ready.value) {
      const id = view
      void s.api(base + '/streams/' + attempt.requestId, 'DELETE').catch(() => {
        if (id === view && !stream) error.value = '已停止接收，请刷新会话确认保存情况。'
      })
    }
  }

  function stop() {
    interrupt(true)
    attempt = undefined
    error.value = '已停止生成，可编辑后重新发送。'
  }

  function reset(id: string | null, clearInput = true) {
    ++view
    currentId = id
    selected.value = undefined
    turns.value = []
    loading.value = saving.value = loadFailed.value = false
    renameOpen.value = deleteOpen.value = historyOpen.value = false
    title.value = error.value = ''
    if (clearInput) {
      attempt = undefined
      question.value = ''
    }
  }

  async function select(id: string | null, keepInput = false) {
    interrupt(true)
    reset(id, !keepInput)
    if (!id || !ready.value) return
    const ticket = view
    loading.value = true
    try {
      const data = await s.api<Detail>(base + '/' + id)
      if (ticket !== view) return
      selected.value = data.conversation
      turns.value = data.turns
      scrollToLatest()
    } catch (e) {
      if (ticket !== view) return
      if (e instanceof ApiFailure && e.status === 404) {
        reset(null)
        error.value = failures.NOT_FOUND
        void list()
      } else {
        loadFailed.value = true
        error.value = '无法加载会话，请重试。'
      }
    } finally {
      if (ticket === view) loading.value = false
    }
  }

  function refresh() {
    void list()
    void select(currentId, true)
  }

  onActivated(() => { active.value = true })
  onDeactivated(() => { active.value = false })
  watch([account, ready], ([owner, enabled], [previous]) => {
    interrupt(false)
    ++listId
    history.value = []
    loadingHistory.value = listError.value = more.value = false
    const changed = owner !== previous
    reset(changed ? null : currentId, changed)
    if (enabled) refresh()
  }, { flush: 'sync' })

  async function earlier() {
    if (!selected.value || !turns.value.length || loading.value || pending.value) return
    const ticket = view
    const { id, version } = selected.value
    loading.value = true
    error.value = ''
    try {
      const data = await s.api<Detail>(base + '/' + id + '?before=' + turns.value[0].sequence)
      if (ticket !== view) return
      if (data.conversation.version !== version) { fail('VERSION_CONFLICT'); return }
      const el = transcript.value
      const previous = el ? el.scrollHeight - el.scrollTop : 0
      turns.value = [...data.turns, ...turns.value]
      await nextTick()
      if (ticket === view && el) el.scrollTop = el.scrollHeight - previous
    } catch (e) {
      if (ticket !== view) return
      if (e instanceof ApiFailure && e.status === 404) fail('NOT_FOUND')
      else error.value = '无法加载更早的问答，请重试。'
    } finally {
      if (ticket === view) loading.value = false
    }
  }

  function fail(code: string) {
    if (['ACCESS_CHANGED', 'SESSION_CHANGED', 'CONTEXT_CHANGED', 'SESSION_EXPIRED'].includes(code)) {
      void s.restore()
      return
    }
    if (code === 'NOT_FOUND') {
      reset(null)
      void list()
    } else if (code === 'VERSION_CONFLICT' || code === 'EVIDENCE_CHANGED') refresh()
    error.value = failures[code] ?? '回答中断，请查看历史会话或重新发送。'
  }

  async function save(remove: boolean) {
    if (!selected.value || saving.value || !ready.value) return
    const { id, version } = selected.value
    const ticket = view
    saving.value = true
    error.value = ''
    try {
      if (remove) {
        await s.api(base + '/' + id + '?version=' + version, 'DELETE')
        if (ticket !== view) return
        reset(null)
      } else {
        const row = await s.api<Summary>(base + '/' + id, 'PATCH', { title: title.value.trim(), version })
        if (ticket !== view) return
        selected.value = row
        renameOpen.value = false
      }
      void list()
    } catch (e) {
      if (ticket !== view) return
      renameOpen.value = deleteOpen.value = false
      if (e instanceof ApiFailure && ['NOT_FOUND', 'VERSION_CONFLICT'].includes(e.code)) fail(e.code)
      else error.value = '未能确认操作结果，请刷新历史会话。'
    } finally {
      if (ticket === view) saving.value = false
    }
  }

  async function ask() {
    const text = question.value.trim()
    if (!text || !ready.value || pending.value || loading.value || saving.value || loadFailed.value) return
    const version = selected.value?.version ?? 0
    if (attempt?.question !== text || attempt.conversationId !== currentId || attempt.version !== version)
      attempt = { question: text, conversationId: currentId, version, requestId: crypto.randomUUID() }
    const control = new AbortController()
    stream = control
    pending.value = true
    error.value = partial.value = ''
    stage.value = '正在查找公开依据…'
    scrollToLatest(true)
    let failure = ''
    try {
      await s.events<StreamEvent>(base + '/stream', control.signal, (event, data) => {
        if (stream !== control || failure) return
        if (event === 'stage' && data.text) stage.value = data.text
        if (event === 'delta' && data.text) {
          partial.value += data.text
          scrollToLatest(true)
        }
        if (event === 'failed') {
          failure = data.code || 'STREAM_FAILED'
          partial.value = ''
        }
        if (event === 'completed' && data.conversation && data.turn) {
          if (currentId && currentId !== data.conversation.id) throw new Error('会话不匹配')
          currentId = data.conversation.id
          selected.value = data.conversation
          const turn = data.turn
          turns.value = [...turns.value.filter(t => t.id !== turn.id), turn]
          stream = attempt = undefined
          pending.value = false
          stage.value = partial.value = question.value = ''
          scrollToLatest(true)
          void list()
        }
      }, { body: attempt, key: attempt.requestId })
    } catch (e) {
      failure = e instanceof ApiFailure ? e.code : 'STREAM_FAILED'
    } finally {
      if (stream === control) {
        interrupt(false)
        fail(failure || 'STREAM_FAILED')
      }
    }
  }

  return {
    ready, history, loadingHistory, listError, more, historyOpen, selected, turns, transcript, composer,
    loading, loadFailed, saving, renameOpen, deleteOpen, title, question, pending, partial, stage,
    error, hasEarlier, list, select, refresh, earlier, save, ask, stop,
  }
}
