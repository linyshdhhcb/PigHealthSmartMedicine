<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Add01Icon, ComputerPhoneSyncIcon, DashboardSpeed01Icon, RefreshIcon, WechatIcon } from '@hugeicons/core-free-icons'
import { centerReturn, type CenterFilter, encodeWorkspaceLink, linkedPages, readWorkspaceLink } from '@/shared/utils/workspace-link'
import NameCorrection from '@/features/farm/NameCorrection.vue'
import ChangeRequests from '@/features/notifications/ChangeRequests.vue'
import { useInboxBadge } from '@/features/notifications/useInboxBadge'
import ReviewCoverage from '@/features/medicine/components/ReviewCoverage.vue'
import { computed, nextTick, ref, watch, onUnmounted } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import {
  ElSelect,
  ElOption,
  ElButton,
  ElPopconfirm,
  ElMenu,
  ElMenuItem,
  ElCard,
  ElAlert,
  ElTable,
  ElTableColumn,
  ElEmpty,
  ElSkeleton,
  ElMessage,
  ElTag,
  ElBadge,
  ElAvatar,
} from 'element-plus'
import { lazyPanel } from './lazyPanel'
import CommandDialog from '@/layouts/components/CommandDialog.vue'
import ReminderSettings from '@/features/notifications/ReminderSettings.vue'
import { dismissMessageBoxes } from '@/shared/components/overlay/message-box'
import { useRowFeedback, type RowChange } from '@/shared/utils/row-feedback'
import { useSession } from '@/stores/session'
import type { Row } from '@/types/session'
const BatchLocations = lazyPanel(() => import('@/features/farm/BatchLocations.vue'))
const historyBatch = ref<Row>()
const ProfilePanel = lazyPanel(() => import('@/features/profile/ProfilePanel.vue'))
const DashboardPanel = lazyPanel(() => import('@/features/dashboard/DashboardPanel.vue'))
const SmartFarmPanel = lazyPanel(() => import('@/features/farm/smart-farm/SmartFarmPanel.vue'))
const DigitalScreenPanel = lazyPanel(() => import('@/features/dashboard/screen/DigitalScreenPanel.vue'))
const CenterPanel = lazyPanel(() => import('@/features/notifications/CenterPanel.vue'))
const AssistantPanel = lazyPanel(() => import('@/features/ai/AssistantPanel.vue'))
const ArticlePanel = lazyPanel(() => import('@/features/knowledge/ArticlePanel.vue'))
const CatalogPanel = lazyPanel(() => import('@/features/knowledge/CatalogPanel.vue'))
const ReviewPanel = lazyPanel(() => import('@/features/knowledge/ReviewPanel.vue'))
const ModelPanel = lazyPanel(() => import('@/features/ai/ModelPanel.vue'))
const LibraryPanel = lazyPanel(() => import('@/features/knowledge/LibraryPanel.vue'))
const Animals = lazyPanel(() => import('@/features/farm/Animals.vue'))
const Prevention = lazyPanel(() => import('@/features/medicine/Prevention.vue'))
const MedicineInventory = lazyPanel(() => import('@/features/medicine/MedicineInventory.vue'))
const Prescriptions = lazyPanel(() => import('@/features/medicine/Prescriptions.vue'))
const CareTasks = lazyPanel(() => import('@/features/clinical/CareTasks.vue'))
const CasePanel = lazyPanel(() => import('@/features/clinical/CasePanel.vue'))
const FieldPanel = lazyPanel(() => import('@/features/health/FieldPanel.vue'))
const s = useSession()
const page = ref('sessions')
const profileReturn = ref('sessions')
const profileName = computed(() => s.profile?.displayName || s.me?.user.login || '')
const profileAvatar = computed(() => s.profile?.avatarData || undefined)
const workNavigation = ref<InstanceType<typeof ElMenu>>()
const verifiedScope = computed(() => s.me ? JSON.stringify([
  s.me.user.id, s.me.user.sessionId, s.me.user.contextVersion, s.me.user.spaceId, s.me.user.admin,
  s.me.spaces, s.me.bindings,
]) : '')
const { counts, updateBadge } = useInboxBadge(s, verifiedScope)
watch(verifiedScope, dismissMessageBoxes)
onUnmounted(dismissMessageBoxes)
const revision = ref(0)
const target = ref('')
const returnFilter = ref<CenterFilter>()
const inboxFilter = ref<CenterFilter>()
const fieldPage = computed(
  () => page.value === 'triage' || page.value === 'inspection' || page.value === 'incidents',
)
const center = computed(() => page.value === 'center' || page.value === 'audit-events')
const directory = ref<Record<string, Row[]>>({})
const bindings = ref<{ id: string; createdAt: string }[]>([])
function unlink(id: string) {
  s.run(async () => {
    await s.api('/me/wechat-bindings/' + id, 'DELETE')
    await load()
  })
}
const records = ref<Row[]>([])
const feedback = useRowFeedback()
const { reading, readFailed } = feedback
const removing = ref('')
type ExitTotal = { category: string; heads: number }
const ledgerCursor = ref('')
const exitTotals = ref<ExitTotal[]>([])
const exitLabels: Record<string,string> = {DEATH:'死亡', CULL:'淘汰', SALE:'销售', OTHER:'其他', UNKNOWN:'未分类'}
const totalOut = computed(() => exitTotals.value.reduce((sum,item) => sum + item.heads, 0))
async function ledgerPage(cursor = '') {
  const filter = cursor ? '&cursor=' + encodeURIComponent(cursor)
    : target.value ? '&eventId=' + encodeURIComponent(target.value) : ''
  const result = await s.api<{ items: Row[]; nextCursor?: string; exits: ExitTotal[] }>(
    s.base + '/stock-events/page?limit=30' + filter,
  )
  if (page.value !== 'stock-events' || !s.manager) return
  records.value = cursor ? records.value.concat(result.items) : result.items
  ledgerCursor.value = result.nextCursor || ''
  if (!cursor) exitTotals.value = result.exits
}
function moreLedger() {
  if (ledgerCursor.value && !s.busy) s.run(() => ledgerPage(ledgerCursor.value))
}
const locatedRecord = computed(() => ['houses','pens','batches','members'].includes(page.value) && target.value ? records.value.find(r=>r.id===target.value) : undefined)
function sourceRowClass({ row }: { row: Row }) {
  return feedback.rowClass({ row }) || (locatedRecord.value && locatedRecord.value.id === row.id ? 'smart-farm-source-row' : '')
}
const dialog = ref<InstanceType<typeof CommandDialog>>()
const labels: Record<string, string> = {
  dashboard: '工作台',
  'smart-farm': '3D 智慧猪场',
  'digital-screen': '智慧养殖大屏',
  inspection: '健康巡检',
  incidents: '异常上报',
  triage: '接诊队列',
  casebook: '病例与会诊',
  care: '处置任务',
  animals: '个体档案',
  prevention: '防疫计划',
  prescriptions: '处方与用药',
  medicineStock: '药品库存',
  catalogReviews: '目录复核',
  assistant: '智能问答',
  catalog: '疾病与兽药',
  articleAdmin: '文章管理',
  articles: '健康科普',
  reviews: '专业复核',
  library: '知识库',
  models: '模型配置',
  handovers: '管理交接',
  accounts: '账号管理',
  farms: '猪场管理',
  houses: '场舍',
  pens: '栏位',
  batches: '猪群批次',
  balances: '分栏存栏',
  'stock-events': '存栏流水',
  'stock-reviews': '历史更正核查',
  members: '成员与分工',
  invitations: '待接受邀请',
  'audit-events': '操作审计',
  sessions: '登录设备',
}
const scenes: Record<string, string> = {
  inspection: 'inspection', incidents: 'inspection', animals: 'inspection',
  triage: 'triage', casebook: 'triage', prescriptions: 'triage', prevention: 'triage',
  care: 'execution', medicineStock: 'execution', center: 'execution', 'audit-events': 'execution',
  catalog: 'knowledge', catalogReviews: 'knowledge', library: 'knowledge', reviews: 'knowledge',
  articleAdmin: 'knowledge', articles: 'knowledge',
  models: 'models', assistant: 'models',
}
const icons: Record<string, string> = {
  animals: 'animal',
  prevention: 'prevention',
  prescriptions: 'prescription',
  medicineStock: 'prescription',
  handovers: 'review',
  accounts: 'permission',
  farms: 'farm',
  houses: 'farm',
  pens: 'inspection',
  batches: 'herd',
  balances: 'herd',
  'stock-events': 'transfer',
  'stock-reviews': 'review',
  members: 'members',
  invitations: 'inbox',
  sessions: 'profile',
}
const menu = computed(() => [
  ...(s.farm || s.platform ? ['dashboard'] : []),
  ...(s.farm && s.manager ? ['smart-farm', 'digital-screen'] : []),
  ...(s.farm && s.me?.bindings.some((b) => ['WORKER', 'VET'].includes(b.role)) ? ['prescriptions'] : []),
  ...(s.farm ? ['inspection', 'incidents', 'care', 'prevention'] : []),
  ...(s.farm && s.me?.bindings.some((b) => b.role === 'VET') ? ['triage', 'casebook'] : []),
  ...(s.platform
    ? ['farms', 'accounts']
    : s.farm
      ? ['houses', 'pens', 'batches', 'balances', 'animals']
      : []),
  ...(s.farm ? ['assistant'] : []),
  ...(s.farm || s.platform ? ['catalog'] : []),
  ...(s.platform ? ['articleAdmin'] : s.farm ? ['articles'] : []),
  ...(s.manager ? ['stock-events', 'stock-reviews', 'medicineStock', 'members', 'invitations'] : []),
  ...(s.manager || s.platform ? ['library', 'models', 'audit-events'] : []),
  ...((!s.farm && !s.platform) || s.me?.bindings.some((b) => b.role === 'VET')
    ? ['reviews', 'catalogReviews']
    : []),
  'sessions',
  'handovers',
])
// The navigation is the only horizontal scroll region. Keep the selected item in view
// whenever the current workspace or page changes, without scrolling the document.
async function revealActiveNavigation() {
  await nextTick()
  const nav = workNavigation.value?.$el as HTMLElement | undefined
  if (!nav) return
  const active = nav.querySelector<HTMLElement>('.work-tab[aria-current="page"]')
  if (!active || !nav.clientWidth) {
    delete nav.dataset.marker
    return
  }
  const view = nav.getBoundingClientRect(), item = active.getBoundingClientRect()
  const recenter = item.left < view.left || item.right > view.right
  // Store the marker in scroll coordinates. Never fly across offscreen tabs.
  const x = item.left - view.left + nav.scrollLeft
  const previous = Number(nav.dataset.marker) - nav.scrollLeft
  nav.toggleAttribute('data-slide', !recenter && previous >= 0 && previous <= view.width)
  nav.dataset.marker = String(x + item.width / 2)
  nav.style.setProperty('--work-marker', `translateX(${x}px) scaleX(${item.width})`)
  if (recenter)
    nav.scrollLeft += item.left - view.left - Math.max(0, (view.width - item.width) / 2)
}
watch([page, menu, workNavigation, () => s.restoreState], revealActiveNavigation, { flush: 'post' })
window.addEventListener('resize', revealActiveNavigation)
onUnmounted(() => window.removeEventListener('resize', revealActiveNavigation))
const compact = useCompactTable()

const fields: Record<string, string[]> = {
  handovers: ['code', 'name', 'login', 'status', 'reason', 'expiresAt'],
  accounts: ['login', 'activated', 'enabled', 'admin'],
  farms: ['code', 'name', 'timezone', 'status'],
  houses: ['code', 'name', 'enabled'],
  pens: ['code', 'house', 'name', 'enabled'],
  batches: ['code', 'openedAt', 'archived'],
  balances: ['code', 'pen', 'count'],
  members: ['login', 'scopes', 'vetStatus', 'validTo', 'status'],
  invitations: ['login', 'vetStatus', 'expiresAt'],
  sessions: ['channel', 'deviceKey', 'expiresAt'],
}
const title: Record<string, string> = {
  id: '流水编号',
  requestedAt: '申请时间',
  proposedCount: '申请头数',
  resolver: '核查人',
  resolution: '核查意见',
  resolvedAt: '核查时间',
  eventId: '原流水编号',
  code: '编码',
  name: '名称',
  timezone: '时区',
  status: '状态',
  login: '账号',
  activated: '已激活',
  admin: '平台管理员',
  enabled: '已启用',
  house: '所属舍',
  openedAt: '建档时间',
  archived: '已归档',
  pen: '栏位',
  count: '存栏（头）',
  happenedAt: '记账生效时间',
  occurredAt: '现场发生时间',
  exitCategory: '出栏分类',
  type: '类型',
  effectiveCount: '有效变动头数',
  correctsId: '原流水编号',
  delta: '当时变动',
  balance: '结余',
  earTags: '涉及耳标',
  reason: '原因',
  action: '动作',
  subject: '关联编号',
  channel: '登录渠道',
  deviceKey: '设备',
  expiresAt: '到期时间',
  scopes: '角色与范围',
  vetStatus: '兽医任职',
  validTo: '授权截止',
}
const names: Record<string, string> = {
  OPEN: '待核查',
  VERIFIED: '已核实',
  DISMISSED: '已驳回',
  PENDING: '待接任人确认',
  ACCEPTED: '待平台复核',
  PREPARING: '筹备中',
  ACTIVE: '正常',
  FROZEN: '冻结',
  REMOVED: '已退场',
  SUSPENDED: '已暂停',
  IN: '入栏',
  OUT: '出栏',
  TRANSFER: '转栏',
  CORRECTION: '盘点更正',
  REGROUP: '拆并批次',
}
function display(value: unknown, col: string) {
  if (col === 'exitCategory') return exitLabels[String(value)] || '—'
  if (col === 'channel') return value === 'MINIAPP' ? '微信小程序' : 'Web'
  if (typeof value === 'boolean') return value ? '是' : '否'
  if (value == null) return '—'
  if (/(At|To)$/.test(col)) return new Date(String(value)).toLocaleString('zh-CN', { hour12: false })
  return (
    names[String(value)] ??
    String(value)
      .replaceAll('FARM_MANAGER', '管理者')
      .replaceAll('WORKER', '养殖人员')
      .replaceAll('VET', '兽医')
  )
}
const create = computed(
  () =>
    (
      ({
        farms: '登记猪场',
        accounts: '创建账号',
        houses: '新建场舍',
        pens: '新建栏位',
        batches: '新建批次',
        members: '邀请成员',
        handovers: s.manager ? '发起交接' : '',
        invitations: '邀请成员',
        balances: '存栏变动',
        'stock-events': '存栏变动',
      }) as Record<string, string>
    )[page.value],
)
function actions(r: Row) {
  switch (page.value) {
    case 'stock-reviews':
      return r.status === 'OPEN' ? ['核查差异'] : ['查看核查']
    case 'stock-events':
      return s.manager && !r.correctsId && r.effectiveCount ? ['盘点更正'] : []
    case 'accounts':
      if (r.admin) return r.login === s.me?.user.login ? [] : ['撤销管理权', '全部下线']
      return r.enabled ? ['重发验证码', '全部下线', '停用', ...(r.activated ? ['授予管理权'] : [])] : ['启用']
    case 'farms':
      return r.status === 'FROZEN'
        ? ['恢复', '紧急接任']
        : [r.status === 'PREPARING' ? '重发邀请' : '冻结']
    case 'handovers':
      if (r.recipient && r.status === 'PENDING') return ['接受交接', '取消交接']
      return s.platform && r.status === 'ACCEPTED' ? ['确认交接', '取消交接'] : ['取消交接']
    case 'houses':
    case 'pens':
      return [r.enabled ? '停用' : '启用']
    case 'members':
      return r.roles?.includes('FARM_MANAGER') || r.status === 'REMOVED'
        ? []
        : r.status === 'ACTIVE'
          ? ['调整授权', '暂停', '退场']
          : ['重新授权', '退场']
    case 'batches':
      return r.archived ? ['存栏轨迹'] : ['存栏轨迹', '归档']
    case 'invitations':
      return ['撤销']
    case 'sessions':
      return [r.id === s.me?.user.sessionId ? '退出登录' : '移除设备']
    default:
      return []
  }
}
const canAct = computed(
  () =>
    page.value === 'sessions' ||
    page.value === 'handovers' ||
    ((s.manager || s.platform) && !['audit-events', 'balances'].includes(page.value)),
)
type DirectoryColumn = {
  label: string
  keys: string[]
  minWidth: number
  commands?: boolean
}
const stockColumns: Record<string, DirectoryColumn[]> = {
  'stock-events': [
    { label: '批次与栏位', keys: ['code', 'pen'], minWidth: 130 },
    { label: '变动类型', keys: ['type', 'exitCategory'], minWidth: 116 },
    { label: '存栏（头）', keys: ['delta', 'balance', 'effectiveCount'], minWidth: 160 },
    { label: '时间记录', keys: ['happenedAt', 'occurredAt'], minWidth: 184 },
    { label: '变动说明', keys: ['reason', 'earTags'], minWidth: 227 },
    { label: '关联流水', keys: ['id', 'correctsId'], minWidth: 222 },
  ],
  'stock-reviews': [
    { label: '状态', keys: ['status'], minWidth: 90 },
    { label: '申请记录', keys: ['login', 'requestedAt'], minWidth: 180 },
    { label: '变动（头）', keys: ['effectiveCount', 'proposedCount'], minWidth: 150 },
    { label: '申请原因', keys: ['reason'], minWidth: 220 },
    { label: '核查记录', keys: ['resolver', 'resolvedAt', 'resolution'], minWidth: 247 },
    { label: '原流水编号', keys: ['eventId'], minWidth: 199 },
  ],
}
const columns = computed<DirectoryColumn[]>(() => {
  const current = page.value
  const list = stockColumns[current] ?? (fields[current] ?? []).map(key => ({
    label: title[key]!, keys: [key],
    minWidth: key === 'scopes' ? 230 : /At|To/.test(key) ? 175 : key === 'login' ? 140 : 110,
  }))
  if (compact.value) {
    const values = list.flatMap(column => column.keys)
    // Keep the short location code visible beside its name, even during row feedback.
    const location = current === 'houses' || current === 'pens'
    return [
      ...(location ? [{ label: '编码', keys: ['code'], minWidth: 88 }] : []),
      { label: labels[current]!, keys: location ? values.slice(1) : values, minWidth: 160, commands: canAct.value },
    ]
  }
  if (!canAct.value) return list
  const width = current === 'accounts' ? 410 : current === 'sessions' ? 124
    : ['houses', 'pens', 'invitations', 'stock-events', 'stock-reviews'].includes(current) ? 112 : 232
  return [...list, { label: '操作', keys: [], minWidth: width, commands: true }]
})
function fieldTone(value: unknown, key: string) {
  if (value === false || (key === 'vetStatus' && value !== '已核验') ||
      ['REMOVED', 'SUSPENDED', 'FROZEN', 'DISMISSED'].includes(String(value))) return 'info'
  return ['PENDING', 'OPEN', 'ACCEPTED'].includes(String(value)) ? 'warning' : 'success'
}
function clear() {
  feedback.clear()
  exitTotals.value = []
  ledgerCursor.value = ''
  historyBatch.value = undefined
  records.value = []
  bindings.value = []
  directory.value = {}
}
async function load(first = false, preserveBadge = false) {
  clear()
  if (!preserveBadge) updateBadge()
  if (first) target.value = ''
  if (first || (!['center', 'profile'].includes(page.value) && !menu.value.includes(page.value))) page.value = menu.value[0]!
  if (page.value === 'profile') return
  if (
    page.value === 'dashboard' ||
    page.value === 'smart-farm' ||
    page.value === 'digital-screen' ||
    center.value ||
    fieldPage.value ||
    page.value === 'casebook' ||
    page.value === 'animals' ||
    page.value === 'prevention' ||
    page.value === 'prescriptions' ||
    page.value === 'medicineStock' ||
    page.value === 'care' ||
    ['assistant', 'catalogReviews', 'catalog', 'reviews', 'library', 'models', 'articleAdmin', 'articles'].includes(page.value)
  ) {
    // Change the key before the first await. Vue batches this with the page
    // change, so an already-loaded child mounts exactly once.
    revision.value++
    return
  }
  await feedback.read(readRecords)
}
async function readRecords() {
  // Personal device and handover pages do not use the farm directory.
  if (s.farm && !['sessions', 'handovers'].includes(page.value))
    directory.value = await s.api('/farms/' + s.farm.id + '/directory')
  if (page.value === 'sessions') bindings.value = await s.api('/me/wechat-bindings')
  if (s.manager && ['balances', 'stock-events'].includes(page.value))
    directory.value.animals = await s.api(s.base + '/animals')
  if (s.manager && page.value === 'stock-events') return ledgerPage()
  records.value =
    directory.value[page.value] ??
    (await s.api(
      (page.value === 'sessions' || (page.value === 'handovers' && !s.platform) ? '/me' : s.base) +
        '/' +
        page.value,
    ))
}
function refresh(id?: string, change: RowChange = 'updated') {
  s.run(async () => {
    const scope = verifiedScope.value
    clear()
    await feedback.read(s.refresh)
    await load()
    if (id && scope === verifiedScope.value && records.value.some(row => row.id === id)) {
      feedback.mark(change, [id])
    }
  })
}
// Only restore approved workspace targets after verifying the current session and farm.
function rememberTarget() {
  const value = encodeWorkspaceLink(page.value, target.value, s.farm?.id)
  const url = location.pathname + location.search + value
  if (value || location.hash.startsWith('#work/')) {
    const state = { ...history.state }
    if (value && returnFilter.value) state.workReturn = { ...returnFilter.value, target: value }
    else delete state.workReturn
    history.replaceState(state, '', url)
  }
}
let initialHash = location.hash
function restoreTarget() {
  const link = readWorkspaceLink(initialHash,s.farm?.id)
  initialHash = ''
  if (link && (link.page === 'center' || menu.value.includes(link.page))) {
    returnFilter.value = centerReturn(history.state?.workReturn, location.hash)
    page.value = link.page
    target.value = link.id
    return true
  }
  if (location.hash.startsWith('#work/')) history.replaceState(history.state,'',location.pathname+location.search)
  return false
}
// Space selection installs the identity before the command finishes. Do not
// mount the previous page against the new space before choosing its landing page.
const loadedScope = ref('')
watch([verifiedScope, () => s.restoreState, () => s.busy], ([scope, state, busy]) => {
  if (scope !== loadedScope.value) {
    clear()
    inboxFilter.value = undefined
    returnFilter.value = undefined
  }
  if (!scope) {
    loadedScope.value = ''
    return
  }
  if (state === 'ready' && !busy && scope !== loadedScope.value) {
    loadedScope.value = scope
    // Login, restore and space selection already installed a verified identity.
    // Select its landing page before the next paint, never after the first menu click.
    // The incoming scope has already cleared its badge. Counting must not lock navigation.
    const linked = restoreTarget()
    void s.run(() => load(!linked, true))
    void s.loadProfile().catch(() => { /* Profile failures must not block workspace login. */ })
  }
}, { immediate: true })
function change(space: string) {
  s.run(async () => {
    clear()
    await s.select(space || null)
  })
}
function openProfile() {
  if (s.busy || page.value === 'profile') return
  profileReturn.value = page.value
  page.value = 'profile'
  clear()
}
function backProfile() {
  navigate(menu.value.includes(profileReturn.value) || profileReturn.value === 'center' ? profileReturn.value : menu.value[0]!)
}
function openHandover(id: string) {
  s.run(async () => {
    page.value = 'handovers'
    await load()
    records.value = records.value.filter((row) => row.id === id)
    if (!records.value.length) throw new Error('交接已结束或无权查看，请刷新')
  })
}
function navigate(key: string, source?: unknown) {
  navigateFrom(key, source)
}
function navigateFrom(key: string, source?: unknown, origin?: CenterFilter) {
  if (!s.busy)
    s.run(async () => {
      inboxFilter.value = key === 'center' && !source ? returnFilter.value : undefined
      returnFilter.value = origin
      page.value = key
      target.value = typeof source === 'string' ? source : ''
      // Navigation does not change inbox state. Polling and successful
      // commands still refresh the badge; preserve it when switching menus.
      await load(false, true)
      rememberTarget()
      if (locatedRecord.value) {
        await nextTick()
        document.querySelector('.smart-farm-source-row')?.scrollIntoView({block:'nearest',inline:'nearest'})
      }
      if (key === 'stock-reviews' && target.value) {
        const item = records.value.find((r) => r.id === target.value)
        if (item) act(item.status === 'OPEN' ? '核查差异' : '查看核查', item)
      }
    })
}
function act(label: string, row?: Row) {
  if (label === '存栏轨迹') {
    historyBatch.value = row
    return
  }
  if (label === '退出登录' || label === '移除设备') {
    s.run(async () => {
      if (label === '退出登录') await s.logout()
      else {
        removing.value = row!.id
        const index = records.value.findIndex(item => item.id === removing.value)
        const following = records.value.slice(index + 1, index + 7).map(item => item.id)
        try {
          await s.api('/me/sessions/' + row!.id, 'DELETE')
          ElMessage.success('已移除设备')
        } finally {
          removing.value = ''
        }
        await load()
        feedback.mark('moved', following)
      }
    })
  } else dialog.value?.open(label, row)
}
</script>
<template>
    <DigitalScreenPanel v-if="s.me && loadedScope === verifiedScope && s.restoreState === 'ready' && page === 'digital-screen' && s.farm && s.manager" :key="verifiedScope" @open="navigate" />
    <main v-else-if="s.me && loadedScope === verifiedScope" v-show="s.restoreState === 'ready'" :key="verifiedScope" class="live">
      <header class="work-header">
        <RouterLink class="work-brand" to="/" title="返回牧知官网" aria-label="返回牧知官网"><img src="/brand/pig.webp" alt="" width="38" />牧知 <small>MuZhi</small></RouterLink>
        <ElSelect
          class="work-space"
          aria-label="切换空间"
          :model-value="s.farm?.id ?? 'personal'"
          :disabled="s.busy"
          @change="(v: string) => change(v === 'personal' ? '' : v)"
        >
          <ElOption value="personal" :label="s.me.user.admin ? '平台管理' : '个人空间'" />
          <ElOption v-for="f in s.me.spaces" :key="f.id" :value="f.id" :label="f.name + ' · ' + f.code" />
        </ElSelect>
        <ElBadge class="work-messages" :value="counts.unread" :hidden="!counts.unread" :max="99">
          <ElButton
            class="mz-press"
            :disabled="s.busy"
            :type="page === 'center' ? 'primary' : 'default'"
            @click="navigate('center')"
          >
            <img src="/icons/inbox.svg" alt="" width="26" />消息中心 · {{ counts.pending }} 待办
          </ElButton>
        </ElBadge>
        <ElButton :icon="actionIcon.invite" class="work-invite mz-press" plain type="primary" :disabled="s.busy" @click="act('处理邀请')">处理邀请</ElButton>
        <div class="work-user">
          <ElButton link class="profile-trigger" aria-label="进入个人中心" :disabled="s.busy" @click="openProfile">
            <ElAvatar :size="38" :src="profileAvatar" class="header-avatar">{{ profileName.slice(0, 1).toUpperCase() }}</ElAvatar>
            <span class="profile-name">{{ profileName }}</span>
          </ElButton>
          <ElButton :icon="actionIcon.logout" link :disabled="s.busy" @click="act('退出登录', { id: s.me.user.sessionId } as Row)">退出登录</ElButton>
        </div>
      </header>
      <section class="work-content" :data-scene="scenes[page]">
        <ElMenu ref="workNavigation" class="work-navigation" mode="horizontal" :ellipsis="false" aria-label="业务导航" :default-active="page" @select="navigate">
          <ElMenuItem v-for="key in menu" :key="key" :index="key" class="work-tab"
            :aria-current="page === key ? 'page' : undefined" :disabled="s.busy">
            <span class="mz-option-label"><component :is="actionIcon.forPage(key)" />{{ labels[key] }}</span>
          </ElMenuItem>
        </ElMenu>
        <ElAlert v-if="s.error" :title="s.error" type="error" :closable="false" />
        <ElButton :icon="actionIcon.back" v-if="returnFilter" link type="primary" :disabled="s.busy" @click="navigate('center')">
          返回{{ returnFilter.tab === 'notifications' ? '站内通知' : '统一待办' }}
        </ElButton>
        <ElButton :icon="actionIcon.back" v-else-if="target && linkedPages.has(page) && page !== 'stock-events'" link
          :disabled="s.busy" @click="navigate(page)">返回{{labels[page] || '待办'}}列表</ElButton>
        <ElAlert
          v-if="!s.farm && !s.platform" class="workspace-entry-alert"
          type="info"
          :closable="false"
          :title="s.me.spaces.length ? '您当前位于个人空间，进入猪场后才可使用场内业务' : '当前为普通账号，可直接使用官网问答。加入猪场需要管理者邀请。'"
        >
          <div v-if="s.me.spaces.length" class="workspace-entry-guide">
            <span>3D 智慧猪场、智慧养殖大屏等管理功能，仅在具备管理者角色的猪场空间中显示。</span>
            <ElButton :icon="actionIcon.enter" v-if="s.me.spaces.length === 1" size="small" type="primary" :disabled="s.busy" @click="change(s.me.spaces[0]!.id)">
              进入猪场：{{ s.me.spaces[0]!.name }}
            </ElButton>
            <span v-else>请使用顶部空间下拉框选择要进入的猪场。</span>
          </div>
          <div v-else class="workspace-entry-guide">
            <RouterLink to="/ask">前往智能问答 →</RouterLink>
          </div>
        </ElAlert>
        <ElAlert v-if="s.platform && page === 'dashboard'" class="workspace-entry-alert" type="info" :closable="false"
          title="3D 智慧猪场和智慧养殖大屏是场内管理者功能，平台管理角色不代表猪场管理权限。" />
        <ProfilePanel v-if="page === 'profile'" :key="s.me.user.sessionId" @back="backProfile" />
        <DashboardPanel v-else-if="page === 'dashboard'" :signal-id="target" :key="s.base + revision" @open="navigate" />
        <SmartFarmPanel v-else-if="page === 'smart-farm' && s.farm && s.manager" :key="s.base + revision" @open="navigate" />
        <AssistantPanel
          :target="target"
          @open="navigate"
          v-else-if="page === 'assistant' && s.farm"
          :key="s.base + revision"
        />
        <ArticlePanel v-else-if="(page === 'articleAdmin' && s.platform) || (page === 'articles' && s.farm)" :key="s.base + revision" />
        <CatalogPanel
          v-else-if="page === 'catalog' || page === 'catalogReviews'"
          :review="page === 'catalogReviews'"
          :key="s.base + revision"
          :target="target"
          @changed="updateBadge"
        />
        <ReviewPanel
          v-else-if="page === 'reviews'"
          :key="s.base + revision"
          :target="target"
          @changed="updateBadge"
        /><ModelPanel
          v-else-if="page === 'models' && (s.manager || s.platform)"
          :key="s.base + revision"
        />
        <LibraryPanel
          v-else-if="page === 'library' && (s.manager || s.platform)"
          :key="s.base + revision"
        />
        <Animals
          v-else-if="page === 'animals' && s.farm"
          :compact="compact"
          :key="s.farm.id + revision"
          :target="target"
          @open="navigate"
        />
        <Prevention
          v-else-if="page === 'prevention' && s.farm"
          :key="s.farm.id + revision"
          :target="target"
          @changed="updateBadge"
          @open="navigate"
        />
        <MedicineInventory
          v-else-if="page === 'medicineStock' && s.manager && s.farm"
          :key="s.farm.id + revision"
        />
        <Prescriptions
          v-else-if="page === 'prescriptions' && s.farm"
          :key="s.farm.id + revision"
          :target="target"
          @changed="updateBadge"
          @open="navigate"
        />
        <CareTasks
          v-else-if="page === 'care' && s.farm"
          :key="s.farm.id + revision"
          :target="target"
          @changed="updateBadge"
        />
        <CasePanel
          v-else-if="page === 'casebook' && s.farm"
          :key="s.farm.id + revision"
          :target="target"
          @changed="updateBadge"
          @open="navigate"
        />
        <FieldPanel
          v-else-if="fieldPage && s.farm"
          :key="s.farm.id + page + revision"
          :incidents="page !== 'inspection'"
          :triage="page === 'triage'"
          :target="target"
          @changed="updateBadge"
          @open="navigate"
        />
        <CenterPanel
          :target="target"
          v-else-if="center"
          :key="revision"
          :audit="page === 'audit-events'"
          :initial-filter="inboxFilter"
          @source="openHandover"
          @field="navigateFrom"
          @invite="act('处理邀请')"
          @changed="updateBadge"
        />
        <section v-else class="work-directory mz-list-page">
          <header class="mz-page-heading">
            <h1 :key="page"><img :src="'/icons/' + icons[page] + '.svg'" alt="" />{{ labels[page] }}</h1>
            <div class="mz-action-group">
              <ElButton :loading="reading" :disabled="s.busy" @click="refresh()">
                <HugeiconsIcon v-if="!reading" :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新
              </ElButton>
              <ElButton
                v-if="create && (s.manager || s.platform)"
                type="primary"
                :disabled="s.busy"
                @click="act(create)"
              >
                <HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />{{ create }}
              </ElButton>
            </div>
          </header>
          <ElCard shadow="never" class="mz-list-surface">
            <NameCorrection v-if="s.manager && (page === 'houses' || page === 'pens')" :kind="page" :rows="records" @saved="refresh" />
            <ChangeRequests v-if="page === 'members' || page === 'sessions' || page === 'farms'" :key="page+verifiedScope" :platform="page === 'farms'" @changed="refresh()" />
            <ReviewCoverage v-if="page === 'members' && s.manager" />
            <div v-if="page === 'sessions'">
              <ReminderSettings />
              <section class="mz-detail-block mz-detail-note">
                <h2 class="mz-section-title"><HugeiconsIcon :icon="WechatIcon" :size="18" aria-hidden="true" />微信绑定</h2>
                <p v-if="!bindings.length">暂未绑定微信，可在牧知小程序中验证账号并绑定。</p>
                <p v-for="item in bindings" :key="item.id" class="mz-action-group">
                  微信绑定于 {{ new Date(item.createdAt).toLocaleString() }}
                  <ElPopconfirm
                    title="解绑会退出关联的小程序设备，确定继续？"
                    width="260"
                    @confirm="unlink(item.id)"
                  >
                    <template #reference
                      ><ElButton :icon="actionIcon.unlink" type="danger" link :disabled="s.busy">解绑微信</ElButton></template
                    >
                    <template #actions="{ confirm, cancel }">
                      <ElButton :icon="actionIcon.cancel" size="small" @click="cancel">取消</ElButton>
                      <ElButton :icon="actionIcon.unlink" size="small" type="danger" @click="confirm">确定</ElButton>
                    </template>
                  </ElPopconfirm>
                </p>
              </section>
              <h2 class="mz-section-title session-devices"><HugeiconsIcon :icon="ComputerPhoneSyncIcon" :size="18" aria-hidden="true" />登录设备记录</h2>
            </div>
            <section v-if="page === 'stock-events'" class="mz-detail-note stock-overview">
              <div v-if="exitTotals.length" class="mz-action-group mb-3">
                <h2 class="mz-section-title"><HugeiconsIcon :icon="DashboardSpeed01Icon" :size="18" aria-hidden="true" />本场累计净出栏 {{ totalOut }} 头</h2>
                <ElTag v-for="item in exitTotals" :key="item.category" type="info">
                  {{ exitLabels[item.category] }} {{ item.heads }} 头
                  {{ totalOut ? '（' + (100 * item.heads / totalOut).toFixed(1) + '%）' : '' }}
                </ElTag>
              </div>
              <p>按全场历次出栏更正后的有效头数统计。未登记的类别保留为未分类。存栏按记账时间生效。</p>
              <ElButton :icon="actionIcon.list" v-if="target" type="primary" link :disabled="s.busy" @click="navigate('stock-events')">
                当前仅显示定位流水 · 查看全部
              </ElButton>
            </section>
            <ElAlert v-if="locatedRecord" type="info" :closable="false">
              <template #title>已定位业务记录：{{ locatedRecord.name || locatedRecord.login || locatedRecord.code || locatedRecord.id }}
                <ElButton :icon="actionIcon.clear" link type="primary" @click="target = ''; rememberTarget()">清除定位</ElButton></template>
            </ElAlert>
            <ElTable class="work-records" :data="records" :key="page + compact" :aria-busy="reading" :row-class-name="sourceRowClass">
              <ElTableColumn
                v-for="column in columns"
                :key="column.label"
                :label="column.label"
                :min-width="column.minWidth"
                :width="column.commands && !compact ? column.minWidth : undefined"
                :fixed="column.commands && !compact ? 'right' : false"
              >
                <template #default="{ row }">
                  <div v-if="column.keys.length" class="record-fields" :class="{ 'record-fields--compact': compact }">
                    <div v-for="col in column.keys" :key="col" class="record-value">
                      <span v-if="column.keys.length > 1" class="record-label">{{ title[col] }}</span>
                      <ElTag v-if="col === 'status' || (col === 'vetStatus' && row[col]) || typeof row[col] === 'boolean'"
                        :type="fieldTone(row[col], col)">{{ display(row[col], col) }}</ElTag>
                      <span v-else :class="{
                        'record-reference': ['id', 'eventId', 'correctsId'].includes(col),
                        'record-key': ['code', 'login', 'type', 'count'].includes(col),
                      }">{{ display(row[col], col) }}</span>
                    </div>
                  </div>
                  <div v-if="column.commands" class="mz-action-group record-actions">
                    <ElButton :icon="actionIcon.byLabel(label)"
                      v-for="label in actions(row as Row)"
                      :key="label"
                      link
                      :type="['停用', '退场', '冻结', '撤销管理权', '全部下线'].includes(label) ? 'danger' : 'primary'"
                      :loading="label === '移除设备' && removing === row.id"
                      :disabled="s.busy"
                      @click="act(label, row as Row)"
                    >{{ label }}</ElButton>
                  </div>
                </template>
              </ElTableColumn>
              <template #empty>
                <ElSkeleton v-if="reading" class="mz-table-skeleton" :count="3" :rows="3" role="status" aria-label="正在加载记录" />
                <ElEmpty v-else :image-size="76" :description="readFailed ? '数据未加载，请刷新' : '暂无记录'" />
              </template>
            </ElTable>
            <ElButton :icon="actionIcon.older" v-if="page === 'stock-events' && ledgerCursor" :loading="s.busy" @click="moreLedger">
              加载更早的流水
            </ElButton>
          </ElCard>
        </section>
      </section>
      <BatchLocations
        v-if="historyBatch && s.manager && page === 'batches'"
        :batch="historyBatch"
        @ledger="navigate('stock-events', $event)"
        @close="historyBatch = undefined"
      />
      <CommandDialog ref="dialog" :key="verifiedScope" :page="page" :directory="directory" :compact="compact"
        @saved="refresh" @locate-member="navigate('members', $event)" />
    </main>
</template>
<style scoped>
.workspace-entry-alert :deep(.el-alert__title) { color:var(--mz-heading); font-weight:600; }
.workspace-entry-guide { color:var(--mz-text); display:flex; flex-wrap:wrap; align-items:center; gap:8px 14px; }
.workspace-entry-guide :deep(.el-button) { max-width:100%; white-space:normal; height:auto; min-height:32px; padding-block:5px; }
:deep(.smart-farm-source-row) { --el-table-tr-bg-color: var(--mz-row-selected); }
:deep(.smart-farm-source-row > td.el-table__cell) { background: var(--mz-row-selected) !important; }
.live {
  min-height: 100dvh;
  background: var(--mz-page);
  color: var(--mz-text);
  font-size: 14px;
  line-height: 21px;
}
.work-header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 16px;
  background: var(--mz-surface);
  padding: 12px max(24px, calc((100vw - 1400px) / 2));
  border-bottom: 1px solid var(--mz-row-line);
}
.work-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--mz-heading);
  font-size: 22px;
  font-weight: 600;
  white-space: nowrap;
}
.work-brand img { border-radius: var(--mz-radius); }
.work-brand small { font-size: 13px; color: var(--mz-primary); }
.work-space { width: 230px; max-width: 100%; min-width: 0; --el-border-color: var(--mz-control-accessible); }
.work-user { margin-left: auto; display: flex; align-items: center; gap: 8px; min-width: 0; color: var(--mz-muted); }
.work-user .el-button + .el-button { margin-left: 0; }
.work-messages img { margin-right: 5px; flex: none; }
.profile-trigger { min-width: 0; min-height: 44px; }
.profile-trigger :deep(> span) { min-width: 0; }
.header-avatar { background: var(--mz-control-primary); color: var(--el-color-white); font-weight: 500; flex: 0 0 auto; }
.profile-name { display: inline-block; max-width: 136px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; margin-left: 8px; color: var(--mz-heading); }
.work-content { width: min(1400px, calc(100% - 48px)); margin: 24px auto; display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; min-width: 0; }
.work-navigation {
  --el-menu-horizontal-height: 48px;
  --el-menu-bg-color: var(--mz-surface);
  --el-menu-text-color: var(--mz-text);
  --el-menu-hover-bg-color: var(--mz-row-hover);
  --el-menu-active-color: var(--mz-primary);
  --el-transition-duration: 0s;
  border-bottom: 1px solid var(--mz-row-line);
  width: 100%;
  max-width: 100%;
  min-width: 0;
  overflow-x: auto;
  overflow-y: hidden;
  flex-wrap: nowrap;
  scrollbar-width: thin;
}
.work-tab { flex: 0 0 auto; padding-inline: 14px; }
.work-tab .mz-option-label { gap: 7px; }
.work-navigation .work-tab:focus-visible { outline: 2px solid var(--mz-primary); outline-offset: -3px; }
@media (forced-colors: none) {
  .work-navigation[data-marker] .work-tab[aria-current] { border-bottom-color: transparent; }
  .work-navigation[data-marker]::after {
    content: '';
    position: absolute;
    inset: auto auto 0 0;
    width: 1px;
    height: 2px;
    background: var(--mz-primary);
    pointer-events: none;
    transform-origin: left center;
    transform: var(--work-marker);
  }
  .work-navigation[data-slide]::after {
    transition: transform var(--mz-shift, 0s) var(--mz-ease-out);
  }
}
.stock-overview { margin-bottom: 16px; }
.work-records { margin-top: var(--mz-block-gap); }
.work-records:first-child, .stock-overview + .work-records { margin-top: 0; }
.record-fields { display: grid; gap: 5px; font-variant-numeric: tabular-nums; }
.record-value { display: flex; align-items: baseline; flex-wrap: wrap; gap: 0 8px; word-break: normal; overflow-wrap: anywhere; }
.record-label, .record-reference { color: var(--mz-muted); font-size: 13px; }
.record-key { color: var(--mz-heading); font-weight: 600; }
.record-reference { user-select: all; }
.record-actions:empty { display: none; }
.record-fields--compact .record-value:has(.record-label) {
  display: grid;
  grid-template-columns: minmax(64px, 30%) minmax(0, 1fr);
  justify-items: start;
}
.record-fields--compact + .record-actions { margin-top: 6px; }
.work-records + .el-button { margin-top: var(--mz-block-gap); }
.session-devices { margin: 20px 0 12px; }
@media (max-width: 760px) {
  .work-header { padding: 12px 16px; gap: 8px; display: grid; grid-template-columns: minmax(0, 1.1fr) minmax(0, 1fr); }
  .work-brand { font-size: 18px; }
  .work-brand img { width: 32px; }
  .work-space { width: 100%; grid-column: 1 / -1; grid-row: 2; }
  .work-messages { width: 100%; grid-column: 1; grid-row: 3; }
  .work-messages .el-button { padding-inline: 8px; width: 100%; }
  .work-messages img { margin-right: 4px; }
  .work-invite { grid-column: 2; grid-row: 3; }
  .work-header .el-button, .workspace-entry-guide :deep(.el-button) { min-height: 44px; }
  .work-space { --el-input-height: 44px; --el-component-size: 44px; }
  .work-brand { grid-column: 1; grid-row: 1; }
  .work-user { grid-column: 2; grid-row: 1; margin-left: 0; justify-content: flex-end; }
  .profile-name { max-width: 76px; margin-left: 4px; }
  .work-navigation .work-tab { padding-inline: 10px; }
  .work-messages :deep(.el-badge__content.is-fixed) { right: 8px; transform: translateY(-50%) translateX(50%); }
  .work-user > .el-button { padding-inline: 0; }
  .work-content { width: calc(100% - 32px); margin: 16px auto; gap: 16px; }
}
@media (max-width: 389px) {
  .work-brand small { display:none; }
  .profile-name { display: none; }
  .work-messages .el-button { padding-inline: 2px; font-size: 13px; }
  .work-messages img { width: 20px; }
}
</style>
