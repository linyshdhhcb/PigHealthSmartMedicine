import { defineStore } from 'pinia'
import { ref, computed, onScopeDispose } from 'vue'

import type { UserProfile, Identity } from '../types/session.ts'
import { messages, ApiFailure, ExpiredUpload, ClaimConflict } from '../api/errors.ts'
import { safeAvatarData } from '../../../shared/profile-avatar.ts'

// Old tab-local credentials are incompatible with the cookie-only Web transport.
// Never read or write a credential in JavaScript storage.
function clearLegacyCredential() {
  try { sessionStorage.removeItem('muzhi.web.session.v1') } catch { /* storage unavailable */ }
}
type RestoreState = 'pending' | 'ready' | 'retry'
type RequestMode = 'business' | 'identity' | 'auth'
const changed = () => new ApiFailure(409, 'SESSION_CHANGED', '登录状态或工作空间已变化，请重新核对结果')

export const useSession = defineStore('workspace', () => {
  clearLegacyCredential()
  const me = ref<Identity>()
  const profile = ref<UserProfile>()
  const busy = ref(false)
  const error = ref('')
  const restoreState = ref<RestoreState>('pending')
  let generation = 0
  let restoration: Promise<void> | undefined
  let authOperation = false
  let checkAfterAuth = false
  let expiryTimer: ReturnType<typeof setTimeout> | undefined
  let lastCheck = 0
  const streams = new Set<AbortController>()
  const drafts = new Map<string, string>()
  const channel = typeof window !== 'undefined' && typeof BroadcastChannel !== 'undefined'
    ? new BroadcastChannel('muzhi-web-session') : undefined
  const farm = computed(() => me.value?.spaces.find((x) => x.id === me.value?.user.spaceId))
  const platform = computed(() => me.value?.user.admin && !me.value.user.spaceId)
  const manager = computed(() => me.value?.bindings.some((b) => b.role === 'FARM_MANAGER'))
  const base = computed(() => (farm.value ? '/farms/' + farm.value.id : '/platform'))
  function invalidateRequests() {
    generation++
    for (const controller of streams) controller.abort()
    streams.clear()
  }
  function clearExpiry() {
    if (expiryTimer !== undefined) clearTimeout(expiryTimer)
    expiryTimer = undefined
  }
  function clearLocal() {
    invalidateRequests()
    clearExpiry()
    drafts.clear()
    me.value = undefined
    profile.value = undefined
    restoreState.value = 'ready'
  }
  function identityKey(value?: Identity) {
    if (!value) return ''
    return JSON.stringify([value.user.sessionId, value.user.id, value.user.spaceId,
      value.user.contextVersion, value.user.admin, value.spaces, value.bindings])
  }
  function validateIdentity(value: Identity): Identity {
    if (typeof value?.user?.sessionId !== 'string' || !value.user.sessionId.trim()
      || typeof value.user.id !== 'string' || !value.user.id.trim() || typeof value.user.admin !== 'boolean'
      || typeof value.user.expiresAt !== 'string' || !Number.isFinite(Date.parse(value.user.expiresAt))
      || !Number.isSafeInteger(value.user.contextVersion) || value.user.contextVersion < 1
      || !Array.isArray(value.spaces) || !Array.isArray(value.bindings))
      throw new Error('登录状态校验返回异常，请稍后重试')
    return value
  }
  function install(value: Identity) {
    const identity = validateIdentity(value)
    if (identityKey(me.value) !== identityKey(identity)) {
      invalidateRequests()
      drafts.clear()
      profile.value = undefined
    }
    me.value = identity
    restoreState.value = 'ready'
    clearExpiry()
    lastCheck = Date.now()
    // The server always enforces its original expiry; a timer merely rechecks promptly.
    if (typeof window !== 'undefined') {
      const delay = Math.max(1_000, Date.parse(identity.user.expiresAt) - Date.now())
      expiryTimer = setTimeout(() => recheck(true), Math.min(delay, 28_800_000))
    }
  }
  function announce() { channel?.postMessage('changed') }
  function businessSession() {
    if (!me.value || authOperation || restoreState.value !== 'ready') throw changed()
    return me.value.user
  }
  function headersFor(sessionId?: string): Record<string, string> {
    const headers: Record<string, string> = {
      'X-PigHealth-Web': '1',
      'X-Context-Version': String(me.value?.user.contextVersion ?? 1),
    }
    if (sessionId) headers['X-Web-Session-Id'] = sessionId
    return headers
  }

  async function request<T>(
    path: string, method: string, body: unknown, version: number | undefined,
    key: string, expectedSession: string | undefined, mode: RequestMode,
    signal?: AbortSignal, asBlob = false,
  ): Promise<T> {
    const sent = generation
    const headers = headersFor(expectedSession)
    headers['Content-Type'] = 'application/json'
    headers['Idempotency-Key'] = key
    if (version !== undefined) headers['If-Match'] = '"' + version + '"'
    const multipart = body instanceof FormData
    if (multipart) delete headers['Content-Type']
    const response = await fetch('/api/v1' + path, {
      method, headers, body: multipart ? body : JSON.stringify(body),
      credentials: 'same-origin', cache: 'no-store', signal,
    })
    if (sent !== generation) throw changed()
    if (response.ok &&
      (asBlob || response.headers.get('content-type')?.startsWith('image/') ||
        response.headers.get('content-type')?.startsWith('text/csv') ||
        response.headers.get('content-type')?.startsWith('application/octet-stream'))) {
      const blob = await response.blob()
      if (sent !== generation) throw changed()
      if (signal?.aborted) throw new DOMException('Aborted', 'AbortError')
      return blob as T
    }
    const raw = await response.text()
    if (sent !== generation) throw changed()
    let data
    if (raw && response.headers.get('content-type')?.includes('json')) {
      try { data = JSON.parse(raw) }
      catch {
        // Keep HTTP error handling (especially revocation) independent of the response body.
        if (response.ok) throw new ApiFailure(502, 'INVALID_RESPONSE', '服务响应无效，请核对操作结果')
      }
    }
    if (!response.ok) {
      if (mode === 'business') {
        if (response.status === 401 && me.value) {
          clearLocal()
          announce()
        } else if (response.status === 409 && ['SESSION_CHANGED', 'CONTEXT_CHANGED'].includes(data?.code)) {
          recheck(true)
        }
      }
      if (response.status === 410 && data?.code === 'UPLOAD_EXPIRED') {
        const label = typeof data.expiredFileId === 'string' ? data.expiredFileId.slice(0, 8) : ''
        throw new ExpiredUpload('图片 ' + label + ' 已过期，请移除后重新上传')
      }
      if (response.status === 412 && data?.code === 'TRIAGE_CLAIMED' && typeof data.vet === 'string')
        throw new ClaimConflict('本次接诊未生效，当前负责人为 ' + data.vet)
      throw new ApiFailure(response.status, data?.code ?? 'FAILED',
        messages[data?.code] ?? '请求失败，请核对输入或检查服务状态')
    }
    return data
  }
  async function api<T = unknown>(
    path: string, method = 'GET', body?: unknown, version?: number, key = crypto.randomUUID(),
  ): Promise<T> {
    if (!me.value && !authOperation && restoreState.value === 'ready'
      && (path === '/auth/password-resets' || path === '/auth/registrations') && method === 'POST')
      return request<T>(path, method, body, version, key, undefined, 'auth')
    // Foreground handlers can request a fresh view during /me. Never queue writes.
    if (method === 'GET' && me.value && restoreState.value === 'pending' && restoration) {
      const sent = generation
      await restoration
      if (sent !== generation) throw changed()
    }
    return request<T>(path, method, body, version, key, businessSession().sessionId, 'business')
  }
  // Explicit binary response without exposing the authenticated endpoint to a renderer.
  // Request and body are cancelled on dialog close or any identity invalidation.
  async function apiBlob(path: string, signal?: AbortSignal, representation: 'binary' | 'preview' = 'binary'): Promise<Blob> {
    const { sessionId } = businessSession()
    const sent = generation
    const controller = new AbortController()
    const abort = () => controller.abort()
    streams.add(controller)
    signal?.addEventListener('abort', abort, { once: true })
    if (signal?.aborted) controller.abort()
    try {
      if (representation === 'binary')
        return await request<Blob>(path, 'GET', undefined, undefined, crypto.randomUUID(),
          sessionId, 'business', controller.signal, true)
      const original = await request<{ contentType: string; sha256: string; data: string }>(
        path, 'GET', undefined, undefined, crypto.randomUUID(),
        sessionId, 'business', controller.signal)
      if (!original || typeof original.data !== 'string' || original.data.length > 24 * 1024 * 1024 ||
          typeof original.contentType !== 'string' || !/^[0-9a-f]{64}$/i.test(original.sha256))
        throw new Error('原件预览数据无效')
      const raw = atob(original.data)
      const bytes = new Uint8Array(raw.length)
      for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i)
      const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes))
      const hex = Array.from(digest, n => n.toString(16).padStart(2, '0')).join('')
      if (hex !== original.sha256.toLowerCase()) throw new Error('原件摘要校验失败')
      if (sent !== generation) throw changed()
      if (controller.signal.aborted) throw new DOMException('Aborted', 'AbortError')
      return new Blob([bytes], { type: original.contentType })
    } finally {
      signal?.removeEventListener('abort', abort)
      streams.delete(controller)
    }
  }
  async function events<T = { text?: string }>(
    path: string, signal: AbortSignal,
    handle: (event: string, data: T) => void,
    post?: { body: unknown; key: string },
  ) {
    const { sessionId } = businessSession()
    const sent = generation
    const controller = new AbortController()
    streams.add(controller)
    const aborted = () => controller.abort()
    signal.addEventListener('abort', aborted, { once: true })
    if (signal.aborted) controller.abort()
    let reader: ReadableStreamDefaultReader<string> | undefined
    try {
      const headers: Record<string, string> = { ...headersFor(sessionId), Accept: 'text/event-stream' }
      if (post) {
        headers.Accept = 'text/event-stream, application/json'
        headers['Content-Type'] = 'application/json'
        headers['Idempotency-Key'] = post.key
      }
      const response = await fetch('/api/v1' + path, {
        signal: controller.signal, cache: 'no-store', credentials: 'same-origin',
        headers, method: post ? 'POST' : 'GET', body: post ? JSON.stringify(post.body) : undefined,
      })
      if (sent !== generation) throw changed()
      if (response.status === 401 && me.value) { clearLocal(); announce() }
      if (post && !response.ok) {
        const failure = await response.json().catch(() => null)
        if (sent !== generation) throw changed()
        const code = typeof failure?.code === 'string' ? failure.code : 'FAILED'
        if (response.status === 409 && (code === 'SESSION_CHANGED' || code === 'CONTEXT_CHANGED')) recheck(true)
        throw new ApiFailure(response.status, code, messages[code] ?? '请求失败，请稍后重试')
      }
      if (response.status === 409) recheck(true)
      if (!response.ok || !response.body) throw new Error('事件流连接失败')
      if (post && !response.headers.get('content-type')?.startsWith('text/event-stream'))
        throw new Error('事件流格式无效')
      reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
      let buffer = ''
      while (!controller.signal.aborted && sent === generation) {
        const part = await reader.read()
        if (part.done) break
        buffer = (buffer + part.value).replaceAll('\r\n', '\n')
        if (post && buffer.length > 256 * 1024) throw new Error('事件流内容超出限制')
        let split
        while ((split = buffer.indexOf('\n\n')) >= 0) {
          const block = buffer.slice(0, split)
          buffer = buffer.slice(split + 2)
          const lines = block.split('\n')
          const event = lines.find((l) => l.startsWith('event:'))?.slice(6).trim()
          const raw = lines.filter((l) => l.startsWith('data:')).map((l) => l.slice(5)).join('\n')
          if (event && raw && !controller.signal.aborted && sent === generation)
            handle(event, JSON.parse(raw))
        }
      }
    } finally {
      signal.removeEventListener('abort', aborted)
      streams.delete(controller)
      await reader?.cancel().catch(() => { /* stream aborted */ })
    }
  }
  async function run(work: () => Promise<void>) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try { await work() }
    catch (e) {
      error.value = e instanceof Error && !(e instanceof TypeError) ? e.message : '连接失败，请检查网络和后端服务'
    } finally { busy.value = false }
  }

  async function readIdentity(expected?: string) {
    return validateIdentity(await request<Identity>('/me', 'GET', undefined, undefined,
      crypto.randomUUID(), expected, 'identity'))
  }

  async function refresh() {
    businessSession()
    const sent = generation
    try {
      const identity = await readIdentity()
      if (sent !== generation) throw changed()
      install(identity)
    } catch (e) {
      if (sent === generation && e instanceof ApiFailure && e.status === 401) clearLocal()
      throw e
    }
  }

  function restore(): Promise<void> {
    if (authOperation) { checkAfterAuth = true; return Promise.resolve() }
    if (restoration) return restoration
    invalidateRequests()
    clearExpiry()
    restoreState.value = 'pending'
    const sent = generation
    const pending = (async () => {
      try {
        const identity = await readIdentity()
        if (sent === generation) install(identity)
      } catch (e) {
        if (sent !== generation) return
        if (e instanceof ApiFailure && e.status === 401) clearLocal()
        else {
          // Do not show cached identity or authorize a write on a transient failure.
          restoreState.value = 'retry'
        }
      } finally {
        lastCheck = Date.now()
      }
    })()
    restoration = pending
    void pending.finally(() => { if (restoration === pending) restoration = undefined })
    return pending
  }
  function recheck(force = false) {
    if (authOperation) { checkAfterAuth = true; return }
    if (!force && (restoration || Date.now() - lastCheck < 800)) return
    if (force) {
      // A cross-tab change invalidates even an already-started identity response.
      invalidateRequests()
      restoration = undefined
    }
    void restore()
  }
  function focus() { if (typeof document === 'undefined' || !document.hidden) recheck() }
  function visible() { if (!document.hidden) recheck() }
  function pageShow(event: PageTransitionEvent) { if (event.persisted) recheck(true) }
  if (typeof window !== 'undefined') {
    window.addEventListener('focus', focus)
    window.addEventListener('pageshow', pageShow)
    document.addEventListener('visibilitychange', visible)
    if (channel) channel.onmessage = (evt) => { if (evt.data === 'changed') recheck(true) }
    onScopeDispose(() => {
      window.removeEventListener('focus', focus)
      window.removeEventListener('pageshow', pageShow)
      document.removeEventListener('visibilitychange', visible)
      channel?.close()
      clearExpiry()
      invalidateRequests()
    })
  }
  async function authLock<T>(work: () => Promise<T>): Promise<T> {
    // Serialize Set-Cookie login and deletion between same-origin tabs where Web Locks are supported.
    if (typeof navigator !== 'undefined' && navigator.locks)
      return navigator.locks.request('muzhi-web-auth', work)
    return work()
  }
  async function login(login: string, password: string) {
    authOperation = true
    restoration = undefined
    invalidateRequests()
    let issued = false
    try {
      await authLock(async () => {
        const result = await request<{ sessionId: string; expiresAt: string }>(
          '/auth/web-sessions', 'POST', { login, password, deviceKey: '牧知 Web' },
          undefined, crypto.randomUUID(), undefined, 'auth')
        issued = true
        announce()
        if (!result?.sessionId || !Number.isFinite(Date.parse(result.expiresAt)))
          throw new Error('登录凭据返回异常，请重新验证')
        const identity = await readIdentity(result.sessionId)
        if (identity.user.sessionId !== result.sessionId) throw changed()
        install(identity)
      })
    } catch (e) {
      if (issued) restoreState.value = 'retry'
      throw e
    } finally {
      authOperation = false
      if (checkAfterAuth) { checkAfterAuth = false; recheck(true) }
    }
  }
  async function logout() {
    const expected = me.value?.user.sessionId
    authOperation = true
    restoration = undefined
    invalidateRequests()
    try {
      await authLock(async () => {
        await request('/auth/web-sessions/current', 'DELETE', undefined, undefined,
          crypto.randomUUID(), expected, 'auth')
        clearLocal()
        announce()
      })
    } catch (e) {
      // Do not falsely claim logout if the server did not confirm revocation.
      restoreState.value = 'retry'
      if (e instanceof ApiFailure && e.status === 409) checkAfterAuth = true
      throw e
    } finally {
      authOperation = false
      if (checkAfterAuth) { checkAfterAuth = false; recheck(true) }
    }
  }
  function acceptProfile(value: UserProfile) {
    if (businessSession().id !== value?.accountId || !Number.isSafeInteger(value.rowVersion) || value.rowVersion < 1)
      throw changed()
    if (profile.value && profile.value.rowVersion > value.rowVersion) return profile.value
    const clean = { ...value, avatarData: safeAvatarData(value.avatarData) }
    profile.value = clean
    return clean
  }
  async function loadProfile() {
    const sent = generation
    const value = await api<UserProfile>('/me/profile')
    if (sent !== generation) throw changed()
    return acceptProfile(value)
  }
  async function select(spaceId: string | null) {
    const identity = await api<Identity>('/me/context', 'PUT', {
      spaceId, contextVersion: me.value?.user.contextVersion,
    })
    install(identity)
    announce()
  }
  return { me, profile, acceptProfile, loadProfile, busy, error, farm, platform, manager, base,
    api, apiBlob, events, run, refresh, restore, restoreState, login, select, logout,
    saveDraft: (key: string, value: string) => drafts.set(key, value),
    draft: (key: string) => drafts.get(key),
    discard: (key: string) => drafts.delete(key),
  }
})
