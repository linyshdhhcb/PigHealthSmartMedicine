import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

import type { Row, UserProfile, Identity } from '../types/session.ts'
import { messages, ApiFailure, ExpiredUpload, ClaimConflict } from '../api/errors.ts'

// Only the current browser tab may resume this server-issued, fixed-lifetime session.
const sessionStorageKey = 'muzhi.web.session.v1'
interface StoredSession {
  accessToken: string
  expiresAt: string
}
function readSession(): StoredSession | undefined {
  try {
    const raw = sessionStorage.getItem(sessionStorageKey)
    if (!raw) return
    const value = JSON.parse(raw)
    if (
      typeof value.accessToken === 'string' &&
      /^[A-Za-z0-9_-]{43}$/.test(value.accessToken) &&
      typeof value.expiresAt === 'string' &&
      Number.isFinite(Date.parse(value.expiresAt)) &&
      Date.parse(value.expiresAt) > Date.now()
    ) return value
  } catch {
    // Disabled storage or malformed entries must not prevent manually signing in.
  }
  removeSession()
}
function removeSession() {
  try { sessionStorage.removeItem(sessionStorageKey) } catch { /* Storage unavailable. */ }
}
function saveSession(value: StoredSession) {
  try { sessionStorage.setItem(sessionStorageKey, JSON.stringify(value)) } catch { /* In-memory login still works. */ }
}
export const useSession = defineStore('workspace', () => {
  const me = ref<Identity>()
  const profile = ref<UserProfile>()
  const busy = ref(false)
  const error = ref('')
  let token = ''
  const restoreState = ref<'pending' | 'ready' | 'retry'>('pending')
  let restoring = false
  const drafts = new Map<string, string>()
  const farm = computed(() => me.value?.spaces.find((x) => x.id === me.value?.user.spaceId))
  const platform = computed(() => me.value?.user.admin && !me.value.user.spaceId)
  const manager = computed(() => me.value?.bindings.some((b) => b.role === 'FARM_MANAGER'))
  const base = computed(() => (farm.value ? '/farms/' + farm.value.id : '/platform'))
  function clear() {
    drafts.clear()
    token = ''
    removeSession()
    me.value = undefined
    profile.value = undefined
    restoreState.value = 'ready'
  }
  async function api<T = unknown>(
    path: string,
    method = 'GET',
    body?: unknown,
    version?: number,
    key = crypto.randomUUID(),
  ): Promise<T> {
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      'X-Context-Version': String(me.value?.user.contextVersion ?? 1),
      'Idempotency-Key': key,
    }
    const requestToken = token
    if (requestToken) headers.Authorization = 'Bearer ' + requestToken
    if (version) headers['If-Match'] = '"' + version + '"'
    const multipart = body instanceof FormData
    if (multipart) delete headers['Content-Type']
    const response = await fetch('/api/v1' + path, {
      method,
      headers,
      body: multipart ? body : JSON.stringify(body),
      cache: 'no-store',
    })
    if (
      response.ok &&
      (response.headers.get('content-type')?.startsWith('image/') ||
        response.headers.get('content-type')?.startsWith('text/csv') ||
        response.headers.get('content-type')?.startsWith('application/octet-stream'))
    )
      return (await response.blob()) as T
    if (response.status === 401 && requestToken && requestToken === token) clear()
    const raw = await response.text()
    const data =
      raw && response.headers.get('content-type')?.includes('json') ? JSON.parse(raw) : undefined
    if (!response.ok) {
      if (response.status === 410 && data?.code === 'UPLOAD_EXPIRED') {
        const label = typeof data.expiredFileId === 'string' ? data.expiredFileId.slice(0, 8) : ''
        throw new ExpiredUpload('图片 ' + label + ' 已过期，请移除后重新上传')
      }
      if (response.status === 412 && data?.code === 'TRIAGE_CLAIMED' && typeof data.vet === 'string')
        throw new ClaimConflict('本次接诊未生效，当前负责人为 ' + data.vet)
      throw new ApiFailure(
        response.status,
        data?.code ?? 'FAILED',
        messages[data?.code] ?? '请求失败，请核对输入或检查服务状态',
      )
    }
    return data
  }
  async function events(
    path: string,
    signal: AbortSignal,
    handle: (event: string, data: { text?: string }) => void,
  ) {
    const requestToken = token
    const response = await fetch('/api/v1' + path, {
      signal,
      cache: 'no-store',
      headers: {
        Authorization: 'Bearer ' + requestToken,
        'X-Context-Version': String(me.value?.user.contextVersion),
        Accept: 'text/event-stream',
      },
    })
    if (response.status === 401 && requestToken && requestToken === token) clear()
    if (!response.ok || !response.body) throw new Error('事件流连接失败')
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
    let buffer = ''
    try {
      while (!signal.aborted) {
        const part = await reader.read()
        if (part.done) break
        buffer = (buffer + part.value).replaceAll('\\r\\n', '\\n')
        let split
        while ((split = buffer.indexOf('\\n\\n')) >= 0) {
          const block = buffer.slice(0, split)
          buffer = buffer.slice(split + 2)
          const lines = block.split('\\n')
          const event = lines
            .find((l) => l.startsWith('event:'))
            ?.slice(6)
            .trim()
          const raw = lines
            .filter((l) => l.startsWith('data:'))
            .map((l) => l.slice(5))
            .join('\\n')
          if (event && raw && !signal.aborted) handle(event, JSON.parse(raw))
        }
      }
    } finally {
      await reader.cancel()
    }
  }
  async function run(work: () => Promise<void>) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
      await work()
    } catch (e) {
      error.value =
        e instanceof Error && !(e instanceof TypeError) ? e.message : '连接失败，请检查网络和后端服务'
    } finally {
      busy.value = false
    }
  }
  async function refresh() {
    const requestToken = token
    const identity = await api<Identity>('/me')
    if (!identity?.user?.sessionId || !Array.isArray(identity.spaces) || !Array.isArray(identity.bindings))
      throw new Error('登录状态校验返回异常，请稍后重试')
    if (requestToken && requestToken === token) me.value = identity
  }
  async function restore() {
    if (restoring || me.value) {
      if (me.value) restoreState.value = 'ready'
      return
    }
    const saved = readSession()
    if (!saved) {
      clear()
      return
    }
    restoring = true
    restoreState.value = 'pending'
    token = saved.accessToken
    try {
      // Never populate identity/permissions from browser storage.
      await refresh()
      if (token === saved.accessToken) restoreState.value = 'ready'
    } catch {
      // A 401 clears the credential. Transient network/server errors instead
      // keep the existing session and offer an explicit retry.
      if (token === saved.accessToken) restoreState.value = 'retry'
    } finally {
      restoring = false
    }
  }
  async function login(login: string, password: string) {
    const result = await api<StoredSession>('/auth/sessions', 'POST', {
      login,
      password,
      deviceKey: '牧知 Web',
    })
    token = result.accessToken
    try {
      await refresh()
      if (token === result.accessToken && me.value) saveSession({ accessToken: token, expiresAt: result.expiresAt })
    } catch (e) {
      clear()
      throw e
    }
  }
  function acceptProfile(value: UserProfile) {
    if (me.value?.user.id === value.accountId) profile.value = value
  }
  async function loadProfile() {
    const sessionId = me.value?.user.sessionId
    const value = await api<UserProfile>('/me/profile')
    if (sessionId && sessionId === me.value?.user.sessionId) acceptProfile(value)
    return value
  }
  async function select(spaceId: string | null) {
    me.value = await api<Identity>('/me/context', 'PUT', {
      spaceId,
      contextVersion: me.value?.user.contextVersion,
    })
  }
  return {
    me,
    profile,
    acceptProfile,
    loadProfile,
    busy,
    error,
    farm,
    platform,
    manager,
    base,
    api,
    events,
    run,
    refresh,
    restore,
    restoreState,
    login,
    select,
    clear,
    saveDraft: (key: string, value: string) => drafts.set(key, value),
    draft: (key: string) => drafts.get(key),
    discard: (key: string) => drafts.delete(key),
  }
})
