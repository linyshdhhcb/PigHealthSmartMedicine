import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

export interface Row {
  proposedCount?: number
  initial?: string
  snapshot?: string
  reason?: string
  resolution?: string
  eventId?: string
  movement?: string
  effectiveCount?: number
  correctsId?: string
  earTags?: string
  type?: string
  earTag?: string
  grantId: string
  activated: boolean
  recipient: boolean
  id: string
  code: string
  login: string
  name: string
  status: string
  enabled: boolean
  admin: boolean
  rowVersion: number
  houseId: string
  penId: string
  batchId: string
  count: number
  version: number
  archived: boolean
  roles: string
  grantDetails?: string
  validTo?: string
}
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
export interface UserProfile {
  accountId: string
  login: string
  displayName: string
  realName: string
  phone: string
  email: string | null
  emailVerifiedAt: string | null
  bio: string
  avatarData: string | null
  rowVersion: number
  updatedAt: string | null
  emailVerificationEnabled: boolean
}
interface Identity {
  user: {
    id?: string
    login: string
    sessionId: string
    spaceId: string | null
    contextVersion: number
    admin: boolean
  }
  spaces: Row[]
  bindings: { role: string }[]
}
const messages: Record<string, string> = {
  INVALID_EMAIL: '请输入有效邮箱地址',
  INVALID_PHONE: '请输入有效联系电话',
  INVALID_AVATAR: '请选择不超过 2 MB 的 JPEG 或 PNG 图片，图片最多 800 万像素',
  EMAIL_VERIFICATION_DISABLED: '当前系统未启用邮箱验证码',
  EMAIL_VERIFICATION_REQUIRED: '更换邮箱需先通过验证码验证',
  EMAIL_CODE_INVALID: '验证码无效、已过期或尝试次数已用尽',
  EMAIL_RATE_LIMITED: '发送过于频繁，请稍后再试',
  EMAIL_DELIVERY_FAILED: '验证码发送失败，请联系管理员核对 SMTP 配置后重试',
  EMAIL_UNAVAILABLE: '此邮箱已被验证绑定，请使用其他邮箱',
  ARTICLE_STATE: '文章状态已变化，请刷新；已发布文章须先撤回再编辑或归档',
  INVALID_STOCK_QUANTITY: '请核对实物数量，最多三位小数',
  INVALID_STOCK_IDENTIFIER: '请核对批号和计量单位',
  STOCK_LOT_EXISTS: '本场已有相同药品批号，请使用该批号的入库操作',
  INVALID_STOCK_MOVEMENT: '请核对库存操作及关联流水',
  INVALID_STOCK_BALANCE: '库存不足或超出允许范围，请刷新核对',
  STOCK_REVERSAL_CONFLICT: '仅可以冲销最新未冲销的非冲销流水',
  VET_VERIFICATION_REQUIRED: '兽医任职尚未核验，请联系本场管理者核验后重新授权或邀请',
  INVALID_LOTS: '请核对药品版本、批号长度及重复项',
  INVALID_DOCUMENT: '请选择有效的 UTF-8 文本、Markdown 或 PDF 文件',
  DOCUMENT_SIZE: '文档应非空且不超过 8 MB',
  INVALID_FILENAME: '请使用不含路径的文件名',
  INDEX_BUSY: '入库队列已满，请稍后重试',
  NOT_RETRYABLE: '当前任务不能重试，请核对原件和最近尝试',
  DIGEST_MISMATCH: '文件摘要与登记记录不符，请重新核对原件',
  HISTORY_PENDING: '请在对应任务中核实历史补传，再提交复查或结案',
  REVIEW_REQUIRED: '请先完成本轮复查，并确认可以结案',
  WEB_REQUIRED: '请使用 Web 登录后办理',
  TASKS_REMAIN: '请先处理未结任务和方案草稿',
  CASE_CLOSED: '病例已结案，请刷新查看',
  INVALID_TRANSITION: '当前状态无法执行此操作，请刷新核对',
  RECHECK_PLAN: '请重新核对方案的授权、存栏、专业确认与时限',
  ALREADY_INVITED: '该兽医已在会诊授权期内',
  NOT_PENDING: '反馈已核实或不属于当前任务',
  NOT_HISTORICAL: '当前任务请通过执行入口回填',
  INVALID_TIME: '请核对时间，观察时间不得晚于现在或早于任务时段',
  NO_STOCK_AT_TIME: '该时段没有对应存栏，请核对批次和发现时间',
  INVALID_COUNT: '请核对数量，数量未知请勾选待核实',
  COUNT_EXPLANATION: '受影响数量超过事发时存栏，请说明差异',
  INVALID_CHECKLIST: '请完整填写检查项，各项名称不能重复',
  INCIDENT_REQUIRED: '异常巡检需同步提交至少一条异常',
  TASK_STATE: '任务状态已变化，请刷新后核对',
  LOCATION_CHANGED: '存栏已变化，请联系管理者核对',
  STORAGE_OFFLINE: '附件服务暂不可用，可先提交文字并标记待补',
  MEDIA_UNSUPPORTED: '仅支持有效的 JPEG 和 PNG 图片',
  FILE_TOO_LARGE: '每张图片最多 8 MB，最多 1600 万像素',
  KEY_REUSED: '原提交标识已使用，请刷新并核实提交结果',
  CASE_HANDOVER_UNAVAILABLE: '病例状态或兽医任职已变化，请刷新待办后重新选择接任人',
  INELIGIBLE_MEMBER: '成员没有该栏位的有效角色，请重新选择',
  EVIDENCE_REQUIRED: '请至少选择一条已发布的公开依据',
  CANDIDATES_CHANGED: '重排候选或顺序有变化，无法直接对照，请按原配置复跑建立新基线',
  MISSING_CANDIDATES: '旧报告缺少候选记录，请按原配置复跑建立新基线',
  INVALID_EXPERIMENT: '请确认题目、标注和模型选择符合实验要求',
  CORPUS_CHANGED: '该模型的已发布资料已增减，请新建实验重新标注',
  EXPERIMENT_UNAVAILABLE: '报告对应资料已变更或不可访问，请重新选择实验',
  INVALID_LABEL: '问题或标注重复，或标注不属于当前模型的已发布资料',
  EVIDENCE_CHANGED: '依据已变更，请重新选择当前已发布的分块',
  CITATION_NOT_SELECTED: '正文引用与勾选的依据不一致',
  FACTS_CHANGED: '业务范围或病例版本已变化，请重新提问',
  FACTS_UNAVAILABLE: '当前病例不可分析或统计记录过多，请核对范围',
  ANSWER_IN_PROGRESS: '当前会话已有回答正在生成',
  MODEL_SCOPE: '该模型未获准处理当前范围的数据',
  ACCESS_CHANGED: '权限已变化，请刷新后重试',
  TAG_CAPACITY: '存栏版本已变化或已全部登记，请刷新核对',
  TAG_EXISTS: '本场已有此耳标，请核对历史档案',
  INVALID_ANIMALS: '请选择来源栏位的耳标，数量不能超过变动总数',
  ANIMAL_MOVED: '耳标已离开来源栏位，请刷新核对',
  PLAN_TARGET_CHANGED: '调整计划不能更换批次或栏位，请新建计划',
  PLAN_DISPATCH_PENDING: '原计划有已到期的时段等待派发，请稍后刷新并核对任务后再调整',
  PLAN_SLOT_ISSUED: '该时段已派发任务，请选择晚于最后一次派单的时间',
  REVIEW_NOT_APPLICABLE: '仅未归档且存在后续记录的流水可申请核查',
  REVIEW_PENDING: '该流水已有待核查申请，请到历史更正核查查看',
  STOCK_HISTORY_CONFLICT: '已有后续流水或现场记录，不能直接更正，请勾选申请历史核查并提交',
  STOCK_ALREADY_CORRECTED: '数量未变化或原流水已冲销，请刷新后核对',
  TAGGED_REMAIN: '变动后存栏不足，请选择本次转移或出栏的耳标',
  ANIMAL_LINKED: '该耳标已关联此异常',
  INVALID_WINDOW: '请核对执行时间窗和截止时间',
  INVALID_TARGET: '请检查栏位、完成头数和关联处方',
  PREVENTION_HANDOVER_UNAVAILABLE: '责任兽医或接任权限已变化，请刷新后重新核对',
  PREVENTION_CONFLICT: '计划编号、时间窗或任务状态冲突，请刷新并核对',
  RX_EXECUTION_REQUIRED: '请先核对关联处方的实际执行记录',
  RX_OPEN: '目标仍有关联处方，请先撤回或核实解除限制',
  RX_INVALID: '处方条件已变化，请刷新并由责任兽医核对',
  MEDICINE_CHANGED: '药品资料或依据已变化，请重新选择',
  RX_CHECK_REQUIRED: '请核对执行对象和限制项',
  INVALID_PRESCRIPTION: '请核对有效期、药品版本及重复项目',
  SELF_REVIEW: '复核人须与提交人和指派人不同',
  REVIEW_CHANGED: '材料已变化，请重新核对后提交',
  INVALID_ORDINAL: '请核对分块序号',
  PUBLICATION_CHANGED: '线上版本已改变，请刷新后再操作',
  BUILD_INVALID: '候选构建不可用，请重新抽检',
  PROFILE_DISABLED: '模型已停用或超出授权范围，请重新选择',
  ENDPOINT_UNKNOWN: '服务端点未登记，请刷新配置',
  ENDPOINT_UNAVAILABLE: '服务地址已变化或凭证未就绪',
  PROBE_REQUIRED: '请先通过连接测试',
  INVALID_DEADLINE: '截止时间必须晚于现在',
  WORK_CLOSED: '任务已结束，请刷新',
  SAME_MEMBER: '请选择其他负责人',
  INVALID_REQUEST: '请核对筛选条件或输入格式',
  HANDOVER_UNAVAILABLE: '请核对管理者状态，紧急接任仅用于原管理者已停用的冻结场',
  INVALID_LOGIN: '账号需为 3–64 位英文、数字或 . _ @ + -',
  INVALID_PASSWORD: '密码至少 12 个字符，最多 72 字节',
  INVALID_CREDENTIALS: '账号或密码错误，或账号不可用',
  INVALID_CHALLENGE: '激活码无效或已过期',
  SESSION_EXPIRED: '会话已失效，请重新登录',
  CONTEXT_CHANGED: '空间已变化，请刷新数据',
  NOT_FOUND: '对象不存在或已失去访问权限',
  ACTION_FORBIDDEN: '当前角色无此权限',
  INVALID_CODE: '编码仅支持英文、数字、下划线和短横线',
  DATA_CONFLICT: '编码、账号或待处理邀请已存在',
  TARGET_UNAVAILABLE: '目标账号不存在、不可用或已加入本场',
  DOMAIN_VALIDATION: '请检查必填字段与长度',
  VERSION_MISMATCH: '记录已变更，请关闭窗口并刷新后重试',
  BATCH_PENDING: '仍有在办事项，请刷新归档清单并处理后重试',
  STOCK_REMAINS: '仍有存栏，无法停用或归档',
  ACTIVE_PENS: '请先停用下属栏位',
  INVALID_MOVEMENT: '请选择不同的来源和目标',
  INVALID_BALANCE: '数量超出可用存栏',
  INVALID_GRANT: '请核对角色与责任区，勿重复授权',
  INVALID_EXPIRY: '授权截止时间必须晚于现在',
  INVALID_ZONE: '请输入有效时区，例如 Asia/Shanghai',
  RATE_LIMITED: '请求过于频繁，请稍后重试',
  MANAGER_REQUIRED: '请先恢复该场管理者账号',
}
export class ApiFailure extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message)
  }
}
export class ExpiredUpload extends Error {}
export class ClaimConflict extends Error {}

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
