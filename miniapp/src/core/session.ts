import { computed, ref, watch } from 'vue'
import { outbox, uuid, RequestError, requireIdentifier } from './outbox'
import { articleId } from './article-id'
import { safeAvatarData, normalizeProfile, validateAvatarFile, type UserProfile, type ProfileForm } from './profile'
type Identity = {
  user: { id: string; sessionId: string; login: string; spaceId: string | null; contextVersion: number }
  spaces: { id: string; name: string }[]
  bindings: { role: string; houseId?: string; penId?: string }[]
}
export const me = ref<Identity>()
export const profile = ref<UserProfile>()
export const farm = computed(() => me.value?.spaces.find((row) => row.id === me.value?.user.spaceId))
export const worker = computed(() => me.value?.bindings.some((row) => row.role === 'WORKER'))
export const vet = computed(() => me.value?.bindings.some((row) => row.role === 'VET'))
export const canReport = computed(() => !!farm.value && !!(worker.value || vet.value))
function grants(data?: Identity) {
  return (data?.bindings ?? [])
    .map((b) => [b.role, b.houseId, b.penId].join('/'))
    .sort()
    .join(',')
}
export const scope = computed(() =>
  [me.value?.user.sessionId, farm.value?.id, me.value?.user.contextVersion, grants(me.value)].join(':'),
)
watch(scope, () => { profile.value = undefined }, { flush: 'sync' })
export const box = outbox({
  get: (k) => uni.getStorageSync(k),
  set: (k, v) => uni.setStorageSync(k, v),
  remove: (k) => uni.removeStorageSync(k),
  keys: () => uni.getStorageInfoSync().keys,
})
let token = ''
function reset() {
  const id = me.value?.user.id
  token = ''
  profile.value = undefined
  me.value = undefined
  if (id) box.clear(id)
}
const messages: Record<string, string> = {
  WECHAT_NOT_BOUND: '请先使用牧知账号绑定当前微信',
  WECHAT_ALREADY_BOUND: '已存在绑定，请直接登录或在 Web 核对账号',
  WECHAT_NOT_CONFIGURED: '服务端尚未配置微信登录',
  WECHAT_CODE_INVALID: '微信凭证过期，请重新登录',
  WECHAT_UNAVAILABLE: '微信服务暂不可用',
  SCOPE_CHANGED: '账号或猪场已切换，请刷新',
  MOVED: '存栏或栏位已变化，请核对原任务',
  CHANGED: '任务已变化，请核对最新记录',
  PENDING_FEEDBACK: '该版本已有本机反馈，请在工作页草稿中核对回执，勿重复执行',
  DECISION_UNCERTAIN: '操作结果待确认，请到草稿核对回执，勿重复提交',
  RECEIPT_PENDING: '暂未查到回执，请稍后再查并核对最新业务状态。本次未重新提交',
  VET_VERIFICATION_REQUIRED: '请联系本场管理者核验兽医任职后重新邀请',
  INVALID_LOTS: '请核对药品版本、批号长度及重复项',
  STOCK_REQUIRED: '原记录缺少实际库存用量，请先核对回执并联系管理者处理，不能直接重发旧草稿',
  LOT_RECALLED: '批号已召回，请联系管理者核对',
  SUPPLY_CONFLICT: '采购关联或可退数量已变化，请重新核对入库流水',
  STOCK_INSUFFICIENT: '库存不足，请核对已发生用量和可用批次',
  STOCK_EXPIRED: '所选库存批次已过期，请联系管理者',
  STOCK_EXPIRY_UNKNOWN: '所选库存批次有效期未登记，请联系管理者核对',
  STOCK_VERSION_MISMATCH: '库存批次版本变化，请先核对回执及原记录，再核对实际批次',
  INVALID_STOCK_ALLOCATION: '请核对每种药品的实际批次、用量和库存单位',
  INVALID_RECEIPT: '未收到有效业务编号，请联网核对回执',
  ALREADY_RECEIVED: '原记录已送达，请核对回执，无需补录',
  UPLOAD_EXPIRED: '照片已过期，已保留草稿，请在工作页核验后重新选图',
  KEY_REUSED: '编号已用于其他内容，请核对原记录后另建修订',
  DRAFT_EXPIRED: '草稿已过期或已移除',
  CONTEXT_CHANGED: '身份已变化，请刷新',
  INVALID_AVATAR: '仅支持不超过2 MB的有效PNG、JPEG头像图片',
  INVALID_PHONE: '请填写有效联系电话',
  INVALID_EMAIL: '请填写有效邮箱地址',
  DOMAIN_VALIDATION: '资料长度或内容不符合要求',
  EMAIL_VERIFICATION_REQUIRED: '请通过邮箱验证码验证后绑定或更换邮箱',
  EMAIL_VERIFICATION_DISABLED: '邮箱验证服务尚未启用',
  EMAIL_DELIVERY_FAILED: '邮箱验证码未成功发送，请稍后重试',
  EMAIL_RATE_LIMITED: '请求过于频繁或发送次数已达上限，请稍后重试',
  EMAIL_CODE_INVALID: '验证码错误、已过期或已失效，请重新核对',
  EMAIL_UNAVAILABLE: '该邮箱暂不能绑定，请使用其他邮箱',
  VERSION_MISMATCH: '资料已在其他设备更新，请刷新后再编辑',
}
export function describe(e: unknown) {
  if (e instanceof RequestError)
    return (
      messages[e.message] ??
      (
        {
          401: '登录失效或验证失败',
          403: '当前身份无权操作',
          404: '记录不存在或已撤回',
          409: '记录有变化，请刷新核对',
          412: '版本已更新，请重新核对',
          422: '请核对填写内容',
        } as Record<number, string>
      )[e.status] ??
      '请求失败，请核对输入或服务状态'
    )
  return e instanceof Error ? e.message : '网络异常，请稍后重试'
}
function url(path: string) {
  const origin = String(import.meta.env.VITE_API_ORIGIN || '').replace(/\/$/, '')
  if (!/^(https:\/\/[\w.-]+|http:\/\/(localhost|127\.0\.0\.1))(:\d+)?$/.test(origin))
    throw Error('请配置小程序 API 服务地址')
  return origin + '/api/v1' + path
}
function headers(version?: number, key = uuid()) {
  const h: Record<string, string> = {
    'X-Context-Version': String(me.value?.user.contextVersion ?? 1),
    'Idempotency-Key': key,
  }
  if (token) h.Authorization = 'Bearer ' + token
  if (version !== undefined) h['If-Match'] = '"' + version + '"'
  return h
}
export async function api<T = unknown>(
  path: string,
  method: 'GET' | 'POST' | 'DELETE' | 'PUT' = 'GET',
  body?: unknown,
  version?: number,
  key?: string,
): Promise<T> {
  const current = token,
    context = scope.value
  const address = url(path)
  const res = await uni.request({
    url: address,
    method,
    data: body === undefined ? undefined : JSON.stringify(body),
    header: { ...headers(version, key), 'Content-Type': 'application/json' },
    timeout: 15000,
  })
  if (token !== current || scope.value !== context) throw new RequestError(403, 'SCOPE_CHANGED')
  if (res.statusCode < 200 || res.statusCode >= 300) {
    if (res.statusCode === 401 && current) reset()
    const problem = res.data as { code?: string; vet?: string; expiredFileId?: string } | undefined
    throw new RequestError(
      res.statusCode,
      problem?.code ?? 'FAILED',
      problem?.code === 'TRIAGE_CLAIMED' && typeof problem.vet === 'string' ? problem.vet : undefined,
      typeof problem?.expiredFileId === 'string' ? problem.expiredFileId : undefined,
    )
  }
  return res.data as T
}
export function field<T = unknown>(
  path: string,
  method: 'GET' | 'POST' | 'PUT' = 'GET',
  body?: unknown,
  version?: number,
  key?: string,
) {
  if (!farm.value) throw new RequestError(403, 'SCOPE_CHANGED')
  return api<T>('/farms/' + farm.value.id + path, method, body, version, key)
}
export async function refresh() {
  const next = await api<Identity>('/me')
  const old = me.value
  if (
    old?.user.spaceId &&
    (!next.spaces.some((s) => s.id === old.user.spaceId) ||
      grants(old)
        .split(',')
        .some((g) => g && !grants(next).split(',').includes(g)))
  )
    box.clear(old.user.id, old.user.spaceId)
  me.value = next
}
export async function login(bind?: { login: string; password: string }) {
  url('/auth/wechat-sessions')
  const { code } = await uni.login({ provider: 'weixin' })
  if (!code) throw Error('请在微信中登录')
  const res = await api<{ accessToken: string }>('/auth/wechat-sessions', 'POST', {
    code,
    bind: !!bind,
    ...bind,
  })
  token = res.accessToken
  try {
    await refresh()
  } catch (e) {
    reset()
    throw e
  }
}
export async function select(spaceId: string | null) {
  me.value = await api<Identity>('/me/context', 'PUT', {
    spaceId,
    contextVersion: me.value?.user.contextVersion,
  })
}
export async function logout(unlink = false) {
  if (unlink) {
    const items = await api<{ id: string }[]>('/me/wechat-bindings')
    if (items.length !== 1) throw Error('请在 Web 登录设备页核对绑定')
    await api('/me/wechat-bindings/' + items[0].id, 'DELETE')
    reset()
  } else {
    try {
      await api('/me/sessions/' + me.value?.user.sessionId, 'DELETE')
    } finally {
      reset()
    }
  }
}
function acceptProfile(value: UserProfile) {
  if (!me.value || value?.accountId !== me.value.user.id || !Number.isSafeInteger(value.rowVersion) || value.rowVersion < 1)
    throw new RequestError(403, 'SCOPE_CHANGED')
  if (profile.value?.accountId === value.accountId && profile.value.rowVersion > value.rowVersion) return profile.value
  const clean = { ...value, avatarData: safeAvatarData(value.avatarData) }
  profile.value = clean
  return clean
}
export async function loadProfile() {
  return acceptProfile(await api<UserProfile>('/me/profile'))
}
export async function saveProfile(form: ProfileForm, current: UserProfile) {
  if (current.accountId !== me.value?.user.id) throw new RequestError(403, 'SCOPE_CHANGED')
  return acceptProfile(await api<UserProfile>('/me/profile', 'PUT', normalizeProfile(form,current), current.rowVersion))
}
export async function uploadProfileAvatar(current: UserProfile, stillActive: () => boolean) {
  const context = scope.value
  const valid = () => scope.value === context && me.value?.user.id === current.accountId && stillActive()
  if (!valid()) throw new RequestError(403, 'SCOPE_CHANGED')
  const chosen = await uni.chooseImage({ count: 1, sizeType: ['original','compressed'], sourceType: ['album','camera'] })
  if (!valid()) throw new RequestError(403, 'SCOPE_CHANGED')
  const path = chosen.tempFilePaths[0]
  if (!path || (/^https?:\/\//i.test(path) && !/^http:\/\/tmp\//.test(path))) throw Error('请选择本机图片')
  const size = Array.isArray(chosen.tempFiles) ? chosen.tempFiles[0]?.size : undefined
  const length = typeof size === 'number' ? size : (await uni.getFileInfo({ filePath: path })).size
  if (length < 1 || length > 2 * 1024 * 1024) throw Error('头像图片不得超过2 MB')
  const info = await uni.getImageInfo({ src: path })
  validateAvatarFile(length,info)
  if (!valid()) throw new RequestError(403, 'SCOPE_CHANGED')
  const result = await uni.uploadFile({
    url: url('/me/profile/avatar'), filePath: path, name: 'file',
    header: headers(current.rowVersion), timeout: 30000,
  })
  if (!valid()) throw new RequestError(403, 'SCOPE_CHANGED')
  if (result.statusCode === 401) reset()
  let response
  try { response = JSON.parse(result.data) } catch { throw Error('头像上传响应无效，请刷新资料核对') }
  if (result.statusCode < 200 || result.statusCode >= 300)
    throw new RequestError(result.statusCode, response?.code || 'INVALID_AVATAR')
  return acceptProfile(response as UserProfile)
}
export async function removeProfileAvatar(current: UserProfile) {
  if (current.accountId !== me.value?.user.id) throw new RequestError(403, 'SCOPE_CHANGED')
  return acceptProfile(await api<UserProfile>('/me/profile/avatar','DELETE',undefined,current.rowVersion))
}
export async function verifyProfileEmail(email: string, code: string) {
  return acceptProfile(await api<UserProfile>('/me/profile/email/verify','POST',{email,code}))
}
export async function upload() {
  const before = scope.value
  const chosen = await uni.chooseImage({ count: 1, sizeType: ['compressed'] })
  if (before !== scope.value || !farm.value) throw new RequestError(403, 'SCOPE_CHANGED')
  const result = await uni.uploadFile({
    url: url('/farms/' + farm.value.id + '/files'),
    filePath: chosen.tempFilePaths[0],
    name: 'file',
    header: headers(),
    timeout: 30000,
  })
  if (before !== scope.value) throw new RequestError(403, 'SCOPE_CHANGED')
  if (result.statusCode === 401) reset()
  if (result.statusCode < 200 || result.statusCode >= 300) throw Error('上传失败，可标记附件待补')
  try {
    return requireIdentifier(JSON.parse(result.data))
  } catch {
    throw Error('未收到有效附件编号，请重新上传或标记附件待补')
  }
}
export async function downloadPhoto(id: string) {
  const context = scope.value
  if (!farm.value || !/^[a-f0-9-]{36}$/.test(id)) throw Error('无效附件')
  const file = await uni.downloadFile({
    url: url('/farms/' + farm.value.id + '/files/' + id + '/content'),
    header: headers(),
    timeout: 15000,
  })
  if (context !== scope.value) throw new RequestError(403, 'SCOPE_CHANGED')
  if (file.statusCode === 401) reset()
  if (file.statusCode !== 200 || !file.tempFilePath) throw Error('照片不可用或访问权限已变更')
  return file.tempFilePath
}
export async function downloadArticleImage(id: string, imageId: string) {
  const context = scope.value
  if (!farm.value || !articleId(id) || !articleId(imageId)) throw Error('无效文章图片编号')
  const file = await uni.downloadFile({
    url: url('/farms/' + farm.value.id + '/articles/' + id + '/images/' + imageId + '/content'),
    header: headers(), timeout: 15000,
  })
  if (context !== scope.value) throw new RequestError(403, 'SCOPE_CHANGED')
  if (file.statusCode === 401) reset()
  if (file.statusCode !== 200 || !file.tempFilePath) throw Error('文章图片不可用或已撤回')
  return file.tempFilePath
}
export async function photo(id: string, stillVisible: () => boolean) {
  const context = scope.value
  const path = await downloadPhoto(id)
  if (context === scope.value && stillVisible()) await uni.previewImage({ urls: [path] })
}
export function destination(kind: string, id: string) {
  if (!/^[a-f0-9-]{36}$/.test(id)) return ''
  const target: Record<string, string> = {
    INCIDENT: 'work/index?mode=incident',
    INFO: 'work/index?mode=incident',
    INSPECTION: 'work/index?mode=inspection',
    CASE: 'clinical/index?mode=cases',
    CONSULT: 'clinical/index?mode=cases',
    EXECUTION: 'clinical/index?mode=care',
    PREVENTION: 'prevention/index?mode=task',
    RX_EXECUTION: 'prescriptions/index?mode=execute',
  }
  return Object.prototype.hasOwnProperty.call(target, kind) ? '/pages/' + target[kind] + '&id=' + id : ''
}
export const todoTemplateId = String(import.meta.env.VITE_WX_TODO_TEMPLATE_ID || '').trim()
