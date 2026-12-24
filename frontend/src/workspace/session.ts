import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

export interface Row {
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
}
interface Identity {
  user: {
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
  INELIGIBLE_MEMBER: '成员没有该栏位的有效角色，请重新选择',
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
export const useSession = defineStore('workspace', () => {
  const me = ref<Identity>()
  const busy = ref(false)
  const error = ref('')
  let token = ''
  const farm = computed(() => me.value?.spaces.find((x) => x.id === me.value?.user.spaceId))
  const platform = computed(() => me.value?.user.admin && !me.value.user.spaceId)
  const manager = computed(() => me.value?.bindings.some((b) => b.role === 'FARM_MANAGER'))
  const base = computed(() => (farm.value ? '/farms/' + farm.value.id : '/platform'))
  function clear() {
    token = ''
    me.value = undefined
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
    if (token) headers.Authorization = 'Bearer ' + token
    if (version) headers['If-Match'] = '"' + version + '"'
    const response = await fetch('/api/v1' + path, {
      method,
      headers,
      body: JSON.stringify(body),
      cache: 'no-store',
    })
    const raw = await response.text()
    const data =
      raw && response.headers.get('content-type')?.includes('json') ? JSON.parse(raw) : undefined
    if (!response.ok) {
      if (response.status === 401) clear()
      throw new Error(messages[data?.code] ?? '请求失败，请核对输入或检查服务状态')
    }
    return data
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
    me.value = await api<Identity>('/me')
  }
  async function login(login: string, password: string) {
    const result = await api<{ accessToken: string }>('/auth/sessions', 'POST', {
      login,
      password,
      deviceKey: '牧知 Web',
    })
    token = result.accessToken
    try {
      await refresh()
    } catch (e) {
      clear()
      throw e
    }
  }
  async function select(spaceId: string | null) {
    me.value = await api<Identity>('/me/context', 'PUT', {
      spaceId,
      contextVersion: me.value?.user.contextVersion,
    })
  }
  return { me, busy, error, farm, platform, manager, base, api, run, refresh, login, select, clear }
})
