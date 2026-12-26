<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import { ref, computed, reactive, watch } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  ArrowDownLeft01Icon, ArrowUpRight01Icon, Clock01Icon,
  FileValidationIcon, PackageMovingIcon, UserShield01Icon,
} from '@hugeicons/core-free-icons'
import {
  ElCollapse,
  ElCollapseItem,
  ElDescriptions,
  ElDescriptionsItem,
  ElTable,
  ElTableColumn,
  ElCheckbox,
  ElForm,
  ElFormItem,
  ElInput,
  ElSelect,
  ElOption,
  ElButton,
  ElAlert,
  ElInputNumber,
  ElDatePicker,
  ElMessage,
} from 'element-plus'
import { useSession } from '@/stores/session'
import type { RowChange } from '@/shared/utils/row-feedback'
import { options as workStatus } from '@/shared/constants/work-status'
import { type Row } from '@/types/session'
import { affectedWork, type MemberImpact } from './member-impact'
const props = defineProps<{ page: string; directory: Record<string, Row[]>; compact?: boolean }>()
const emit = defineEmits<{ saved: [id?: string, change?: RowChange]; locateMember: [id: string] }>()
const s = useSession()
const movementNames: Record<string, string> = {
  IN: '入栏',
  OUT: '出栏',
  TRANSFER: '转栏',
  REGROUP: '拆并批次',
}
const visible = ref(false),
  label = ref(''),
  secret = ref(''),
  row = ref<Row>()
let bindingKey = 0
const newBinding = () => ({ key: ++bindingKey, role: 'WORKER', area: '' })
const fresh = () => ({
  login: '',
  targetIdentity: '',
  code: '',
  name: '',
  timezone: 'Asia/Shanghai',
  houseId: '',
  reason: '',
  invitationToken: '',
  review: false,
  decision: '',
  correctionChecked: false,
  vetVerified: false,
  validTo: null as Date | null,
  bindings: [newBinding()],
  type: '入栏',
  occurredAt: null as Date | null,
  exitCategory: '',
  animalIds: [] as string[],
  count: 1,
  source: { batchId: '', penId: '' },
  target: { batchId: '', penId: '' },
})
const data = reactive(fresh())
const animals = computed(
  () =>
    props.directory.animals?.filter(
      (x) => x.status === 'ACTIVE' && x.penId === data.source.penId && x.batchId === data.source.batchId,
    ) ?? [],
)
watch(
  () => [data.type, data.source.batchId, data.source.penId],
  () => (data.animalIds = []),
)
const granting = computed(() => ['邀请成员', '调整授权', '重新授权'].includes(label.value))
const needsVerification = computed(() => granting.value && data.bindings.some((b) => b.role === 'VET'))
watch(
  () => [data.targetIdentity, data.validTo, JSON.stringify(data.bindings)],
  () => {
    data.vetVerified = false
  },
  { flush: 'sync' },
)
const site = computed(() => ['登记猪场', '新建场舍', '新建栏位', '新建批次'].includes(label.value))
const reasonOnly = computed(
  () =>
    !granting.value &&
    !site.value &&
    ![
      '创建账号',
      '重发邀请',
      '处理邀请',
      '撤销',
      '存栏变动',
      '确认交接',
      '接受交接',
      '取消交接',
    ].includes(label.value),
)
const parts = computed(() =>
  (['source', 'target'] as const).filter((p) =>
    p === 'source' ? data.type !== '入栏' : data.type !== '出栏',
  ),
)
let key = crypto.randomUUID()
type Blocker = { id: string; kind: string; login?: string; queue?: string }
const kinds: Record<string, string> = {
  STOCK: '栏位存栏',
  DUTY:'日常事务',INSPECTION:'巡检',EXECUTION:'处置',INFO:'补充材料',CONSULT:'会诊',DOCUMENT_REVIEW:'资料复核',RX_EXECUTION:'处方执行',RX_REVIEW:'处方复核',
  PLAN: '巡检计划',
  TASK: '巡检任务',
  INCIDENT: '异常上报',
  CASE: '病例',
  RX: '处方',
  STOCK_REVIEW: '历史更正核查',
  HEALTH_SIGNAL: '健康预警',
  PREVENTION: '防疫计划',
}
const queues: Record<string, string> = { MANAGER: '场长', VET: '兽医队列' }
const blockers = ref<Blocker[]>()
const checking = ref(false)
let checkNo = 0
const impacts=ref<MemberImpact[]>([])
const affected=computed(()=>affectedWork(impacts.value,label.value,data.bindings,data.validTo,row.value?.validTo))
const impactError=ref('')
const members=ref<Row[]>([])
const existing=computed(()=> members.value.find(r=>r.login===data.targetIdentity.trim().toLowerCase() && r.status!=='REMOVED'))
function locateMember() {
  const member = existing.value
  if (!member || s.busy || label.value !== '邀请成员') return
  visible.value = false
  emit('locateMember', member.id)
}
async function checkMembers(action:string,record?:Row) {
  const active=checkNo
  impacts.value=[]
  members.value=[]
  impactError.value=''
  try{
    if(action==='邀请成员'){
      const items=await s.api<Row[]>(s.base+'/members')
      if(active===checkNo)members.value=items
    }else if(record && ['调整授权','暂停','退场'].includes(action)){
      const items=await s.api<MemberImpact[]>(s.base+'/members/'+record.id+'/impact')
      if(active===checkNo)impacts.value=items
    }
  }catch{
    if(active===checkNo)impactError.value='未能核对成员或未结工作。请刷新核对，紧急撤权仍可办理。'
  }
}
async function checkBatch() {
  const request = ++checkNo
  blockers.value = undefined
  checking.value = true
  s.error = ''
  try {
    const result = await s.api<Blocker[]>(s.base + '/batches/' + row.value?.id + '/blockers')
    if (request === checkNo) blockers.value = result
  } catch (error) {
    if (request === checkNo) s.error = error instanceof Error ? error.message : '归档清单加载失败'
  } finally {
    if (request === checkNo) checking.value = false
  }
}
const archiveBlocked = computed(
  () => label.value === '归档' && (blockers.value?.length !== 0 || !data.reason),
)
function open(action: string, record?: Row) {
  Object.assign(data, fresh())
  key = crypto.randomUUID()
  if (action === '盘点更正') data.count = record?.effectiveCount ?? 0
  if (action === '调整授权' && record?.grantDetails) {
    const current: { role: string; houseId?: string; penId?: string }[] = JSON.parse(record.grantDetails)
    data.bindings = current.map((b) => ({
      key: ++bindingKey,
      role: b.role,
      area: b.houseId ? 'h' + b.houseId : b.penId ? 'p' + b.penId : '',
    }))
    data.validTo = record.validTo ? new Date(record.validTo) : null
  }
  row.value = record
  label.value = action
  secret.value = ''
  visible.value = true
  s.error = ''
  checkNo++
  if (action === '归档') void checkBatch()
  if(props.page==='members'||props.page==='invitations')void checkMembers(action,record)
}
defineExpose({ open })
function position(p: 'source' | 'target') {
  if (!parts.value.includes(p)) return null
  const loc = data[p]
  if (!loc.batchId || !loc.penId) throw new Error('请选择批次和栏位')
  const current = props.directory.balances?.find(
    (b) => b.batchId === loc.batchId && b.penId === loc.penId,
  )
  return { ...loc, version: current?.version ?? 0 }
}
type LocationSnapshot = {
  batch: string
  pen: string
  count: number
  version: number
  direction: number
  tasks: { id: string; kind: string; status: string }[]
}
const taskKinds: Record<string, string> = {
  ...kinds,
  INSPECTION: '巡检',
  EXECUTION: '执行',
  MOVEMENT: '存栏流水',
}
const snapshots = computed(() => {
  const r = row.value
  if (!r?.initial || !r.snapshot) return []
  return [
    { label: '提交申请时', items: JSON.parse(r.initial) as LocationSnapshot[] },
    {
      label: r.status === 'OPEN' ? '当前' : '结案时',
      items: JSON.parse(r.snapshot) as LocationSnapshot[],
    },
  ]
})
function save(decline = false) {
  if (archiveBlocked.value || (label.value === '邀请成员' && existing.value)) return
  s.run(async () => {
    if (needsVerification.value && !data.vetVerified) throw new Error('请先核验兽医任职信息')
    const action = label.value
    const suffix: Record<string, string> = {
      重发邀请: 'invitation',
      重发验证码: 'challenge',
      全部下线: 'sign-out-all',
      停用: 'disable',
      启用: 'enable',
      冻结: 'freeze',
      恢复: 'restore',
      归档: 'archive',
      撤销: 'revoke',
      暂停: 'suspend',
      退场: 'remove',
      调整授权: 'grants',
      重新授权: 'grants',
    }
    let path = s.base + '/' + props.page + (row.value ? '/' + row.value.id + '/' + suffix[action] : '')
    let method = 'POST'
    let body: unknown = { reason: data.reason }
    if (action === '授予管理权' || action === '撤销管理权') {
      path =
        '/platform/admin-grants' + (action === '撤销管理权' ? '/' + row.value?.grantId + '/revoke' : '')
      body = { reason: data.reason, targetAccountId: row.value?.id }
    } else if (action === '发起交接' || action === '紧急接任') {
      path = s.base + (row.value ? '/farms/' + row.value.id : '') + '/handovers'
      body = { targetIdentity: data.targetIdentity, reason: data.reason }
    } else if (props.page === 'handovers') {
      const step = action === '确认交接' ? 'confirm' : action === '接受交接' ? 'accept' : 'cancel'
      path =
        (s.platform && step !== 'accept' ? '/platform' : '/me') +
        '/handovers/' +
        row.value?.id +
        '/' +
        step
    } else if (action === '处理邀请') {
      path = '/invitations/' + (decline ? 'decline' : 'accept')
      body = { invitationToken: data.invitationToken }
    } else if (action === '创建账号') body = { login: data.login }
    else if (action === '重发邀请') body = { targetIdentity: data.targetIdentity }
    else if (site.value)
      body = {
        code: data.code,
        name: data.name,
        houseId: data.houseId || null,
        timezone: data.timezone,
        targetIdentity: data.targetIdentity,
      }
    else if (granting.value) {
      if (row.value) method = 'PUT'
      else path = s.base + '/invitations'
      body = {
        targetIdentity: data.targetIdentity,
        validTo: data.validTo,
        vetVerified: needsVerification.value && data.vetVerified,
        bindings: data.bindings.map((b) => ({
          role: b.role,
          houseId: b.area?.startsWith('h') ? b.area.slice(1) : null,
          penId: b.area?.startsWith('p') ? b.area.slice(1) : null,
        })),
      }
    } else if (action === '核查差异') {
      path = s.base + '/stock-reviews/' + row.value!.id + '/resolve'
      body = { status: data.decision, snapshot: row.value?.snapshot, reason: data.reason }
    } else if (action === '盘点更正') {
      if (
        !Number.isInteger(data.count) ||
        data.count === row.value?.effectiveCount ||
        !data.reason ||
        !data.correctionChecked
      )
        throw Error('请修改头数、说明原因并确认本次更正')
      path = s.base + '/stock-events/' + row.value!.id + (data.review ? '/reviews' : '/corrections')
      body = { count: data.count, reason: data.reason }
    } else if (action === '存栏变动') {
      path = s.base + '/stock-events'
      if (data.occurredAt && data.occurredAt.getTime() > Date.now()) throw Error('现场发生时间不能晚于当前时间')
      body = {
        occurredAt: data.occurredAt?.toISOString(),
        exitCategory: data.type === '出栏' && data.exitCategory ? data.exitCategory : undefined,
        source: position('source'),
        animalIds: data.animalIds,
        target: position('target'),
        count: data.count,
        reason: data.reason,
      }
    }
    const result = await s.api<string | { id?: string; challenge?: string }>(path, method, body, row.value?.rowVersion, key)
    secret.value = typeof result === 'string' ? '' : result?.challenge ?? ''
    const savedId = row.value?.id ?? (typeof result === 'string' ? result : result?.id)
    const change = row.value ? 'updated' : 'added'
    if (!secret.value) visible.value = false
    ElMessage.success(action === '处理邀请' ? (decline ? '已拒绝邀请' : '已接受邀请') : action + '成功')
    setTimeout(() => emit('saved', savedId, change), 0)
  })
}
function closed() {
  checkNo++
  blockers.value = undefined
  secret.value = ''
  data.invitationToken = ''
}
</script>
<template>
  <MzDialog
    v-model="visible"
    :title="label"
    :width="['核查差异', '查看核查'].includes(label) || impacts.length ? 'min(92vw,760px)' : 'min(92vw,540px)'"
    :close-on-click-modal="false"
    :show-close="!s.busy"
    :close-on-press-escape="!s.busy"
    @closed="closed"
  >
    <template v-if="secret">
      <ElAlert
        type="success"
        :closable="false"
        :title="
          ['创建账号', '重发验证码'].includes(label)
            ? '一次性验证码 · 30 分钟内有效'
            : '入场邀请码 · 48 小时内有效'
        "
      />
      <p class="mz-detail-note">仅展示一次。请核对目标身份，通过安全渠道交给本人。</p>
      <ElInput
        readonly
        aria-label="一次性凭据"
        :model-value="secret"
        @focus="($event.target as HTMLInputElement).select()"
      />
    </template>
    <ElForm v-else label-position="top" @submit.prevent="save()">
      <ElFormItem v-if="label === '创建账号'" label="登录账号"
        ><ElInput v-model.trim="data.login" placeholder="英文、数字或 . _ @ + -"
      /></ElFormItem>
      <ElFormItem v-if="label === '处理邀请'" label="入场邀请码"
        ><ElInput v-model.trim="data.invitationToken" type="password" autocomplete="off"
      /></ElFormItem>
      <template v-if="site">
        <ElFormItem label="编码"
          ><ElInput v-model.trim="data.code" maxlength="32" placeholder="英文、数字、下划线或短横线"
        /></ElFormItem>
        <ElFormItem v-if="label !== '新建批次'" label="名称"
          ><ElInput v-model.trim="data.name" maxlength="80"
        /></ElFormItem>
        <ElFormItem v-if="label === '登记猪场'" label="时区"
          ><ElInput v-model.trim="data.timezone"
        /></ElFormItem>
        <ElFormItem v-if="label === '新建栏位'" label="所属舍"
          ><ElSelect v-model="data.houseId"
            ><ElOption
              v-for="h in directory.houses?.filter((x) => x.enabled)"
              :key="h.id"
              :label="h.code + ' · ' + h.name"
              :value="h.id" /></ElSelect
        ></ElFormItem>
      </template>
      <ElFormItem
        v-if="['登记猪场', '重发邀请', '邀请成员', '紧急接任', '发起交接'].includes(label)"
        :label="
          label === '邀请成员'
            ? '受邀人账号'
            : ['紧急接任', '发起交接'].includes(label)
              ? '接任人账号'
              : '首任管理者账号'
        "
        ><ElInput v-model.trim="data.targetIdentity" placeholder="请输入已登记账号"
      /></ElFormItem>
      <ElAlert
        v-if="['确认交接', '接受交接', '取消交接'].includes(label)"
        :closable="false"
        type="warning"
        :title="row?.name + ' · 接任人 ' + row?.login + '。平台确认后原管理者将失去管理权限。'"
      />
      <ElAlert v-if="label==='全部下线'" type="warning" :closable="false" :title="'将注销 '+row?.login+' 的所有登录设备，保留账号、密码和微信绑定。'"/>
      <ElAlert v-if="impactError" type="warning" :closable="false" :title="impactError"/>
      <ElAlert v-if="label==='邀请成员' && existing" type="info" :closable="false" :title="'已有成员 · '+existing.login+' · '+(existing.roles||existing.status)" >
        已有授权需在成员与分工中单独调整。
        <ElButton :icon="actionIcon.locate" link type="primary" :disabled="s.busy" @click="locateMember">定位已有成员</ElButton>
      </ElAlert>
      <section v-if="impacts.length" class="mz-detail-block impact">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="FileValidationIcon" :size="18" aria-hidden="true" />未结工作核对</h3>
        <ElAlert :type="affected.length?'warning':'info'" :title="'预计影响 '+affected.length+' 项未结工作'"
          description="随岗位、舍栏和授权期限调整实时预览。普通交接在消息中心办理，紧急撤权立即生效。" :closable="false"/>
        <ElTable v-if="affected.length && !compact" :data="affected" max-height="220">
          <ElTableColumn label="事项" min-width="155"><template #default="{row}">{{kinds[row.kind]||row.kind}} · {{row.id.slice(0,8)}}</template></ElTableColumn>
          <ElTableColumn label="受影响舍栏" prop="location" min-width="115"/>
          <ElTableColumn label="影响" prop="reason" min-width="135"/>
          <ElTableColumn label="截止" min-width="150"><template #default="{row}">{{row.dueAt?new Date(row.dueAt).toLocaleString():'未设置'}}</template></ElTableColumn>
          <ElTableColumn label="同区域候选" min-width="140"><template #default="{row}">{{row.candidates||'需另行核对授权'}}</template></ElTableColumn>
        </ElTable>
        <div v-else-if="affected.length" class="mz-record-stack impact-items">
          <ElDescriptions v-for="item in affected" :key="item.id" class="mz-facts" border :column="1" label-width="100px">
            <ElDescriptionsItem label="事项">{{ kinds[item.kind] || item.kind }} · {{ item.id.slice(0,8) }}</ElDescriptionsItem>
            <ElDescriptionsItem label="受影响舍栏">{{ item.location }}</ElDescriptionsItem>
            <ElDescriptionsItem label="影响">{{ item.reason }}</ElDescriptionsItem>
            <ElDescriptionsItem label="截止">{{ item.dueAt ? new Date(item.dueAt).toLocaleString() : '未设置' }}</ElDescriptionsItem>
            <ElDescriptionsItem label="同区域候选">{{ item.candidates || '需另行核对授权' }}</ElDescriptionsItem>
          </ElDescriptions>
        </div>
      </section>
      <ElAlert
        v-if="label.endsWith('管理权')"
        type="warning"
        :closable="false"
        :title="'将变更 ' + row?.login + ' 的平台管理权限，该账号所有设备将立即退出。'"
      />
      <ElAlert
        v-if="
          page === 'members' &&
          row?.roles?.includes('VET') &&
          ['调整授权', '暂停', '退场'].includes(label)
        "
        type="warning"
        :closable="false"
        title="保存后，该成员原有的会诊邀请将失效，即使重新授予相同范围也需重新邀请。已提交的意见会保留。"
      />
      <template v-if="granting">
        <h3 class="mz-section-title grant-title"><HugeiconsIcon :icon="UserShield01Icon" :size="18" aria-hidden="true" />角色与责任区</h3>
        <ElAlert
          type="info"
          :closable="false"
          title="本次提交将完整设置角色与责任区。未分区的角色无区域访问权。"
        />
        <TransitionGroup name="mz-entry">
        <div class="pair" v-for="(b, i) in data.bindings" :key="b.key">
          <ElSelect v-model="b.role" aria-label="角色"
            ><ElOption label="养殖人员" value="WORKER" /><ElOption label="兽医" value="VET"
          /></ElSelect>
          <ElSelect v-model="b.area" aria-label="责任区" placeholder="未分区" clearable>
            <ElOption
              v-for="h in directory.houses?.filter((x) => x.enabled)"
              :key="h.id"
              :label="'舍 · ' + h.name + ' ' + h.code"
              :value="'h' + h.id"
            />
            <ElOption
              v-for="p in directory.pens?.filter((x) => x.enabled)"
              :key="p.id"
              :label="'栏 · ' + p.name + ' ' + p.code"
              :value="'p' + p.id"
            /> </ElSelect
          ><ElButton :icon="actionIcon.remove" :disabled="data.bindings.length === 1" @click="data.bindings.splice(i, 1)"
            >移除</ElButton
          >
        </div>
        <ElButton :icon="actionIcon.authorize" key="add" link type="primary" @click="data.bindings.push(newBinding())"
          >添加授权</ElButton
        >
        </TransitionGroup>
        <ElFormItem class="grant-expiry" label="授权截止时间（可选）"
          ><ElDatePicker type="datetime" v-model="data.validTo"
        /></ElFormItem>
        <ElFormItem v-if="needsVerification" label="兽医任职核验">
          <ElCheckbox v-model="data.vetVerified"
            >已核实 {{ row?.login || data.targetIdentity || '受邀人' }} 在本场的兽医任职信息</ElCheckbox
          >
          <p class="mz-detail-note">请核对责任区与有效期。系统将记录核验人和核验时间。</p>
        </ElFormItem>
      </template>
      <div v-if="label === '核查差异' || label === '查看核查'" class="mz-detail-stack">
        <section class="mz-detail-block">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="FileValidationIcon" :size="18" aria-hidden="true" />更正申请</h3>
          <ElDescriptions border :column="1" label-width="96px" class="mz-facts">
            <ElDescriptionsItem label="原流水"><span class="reference">{{ row?.eventId }}</span></ElDescriptionsItem>
            <ElDescriptionsItem label="有效变动">{{ row?.effectiveCount }} 头</ElDescriptionsItem>
            <ElDescriptionsItem label="申请改为">{{ row?.proposedCount }} 头</ElDescriptionsItem>
          </ElDescriptions>
          <div class="mz-detail-note"><strong>申请原因</strong>{{ row?.reason }}</div>
        </section>
        <ElAlert
          type="info"
          :closable="false"
          title="核查仅记录结论，不修改历史或现有存栏。如需调整，请另行登记实际变动。"
        />
        <div v-if="snapshots.length" class="snapshots">
          <section v-for="part in snapshots" :key="part.label" class="mz-detail-block">
            <h4 class="mz-section-title"><HugeiconsIcon :icon="Clock01Icon" :size="18" aria-hidden="true" />{{ part.label }}</h4>
            <div class="mz-record-stack">
              <article v-for="p in part.items" :key="p.batch + p.pen + p.direction">
                <ElDescriptions border :column="1" label-width="72px" class="mz-facts">
                  <ElDescriptionsItem :label="p.direction > 0 ? '转入' : '转出'">{{ p.batch }} / {{ p.pen }}</ElDescriptionsItem>
                  <ElDescriptionsItem label="存栏">{{ p.count }} 头</ElDescriptionsItem>
                  <ElDescriptionsItem label="版本">{{ p.version }}</ElDescriptionsItem>
                </ElDescriptions>
                <ElCollapse v-if="p.tasks.length">
                  <ElCollapseItem :title="'关联记录 ' + p.tasks.length + ' 项'">
                    <ElTable :data="p.tasks" aria-label="关联记录">
                      <ElTableColumn label="事项及编号" min-width="155">
                        <template #default="{ row: t }">
                          {{ taskKinds[t.kind] }}
                          <small class="reference">{{ t.id }}</small>
                        </template>
                      </ElTableColumn>
                      <ElTableColumn label="状态" min-width="92">
                        <template #default="{ row: t }">{{ movementNames[t.status] || workStatus[t.status] || t.status }}</template>
                      </ElTableColumn>
                    </ElTable>
                  </ElCollapseItem>
                </ElCollapse>
              </article>
            </div>
          </section>
        </div>
        <ElFormItem v-if="label === '核查差异'" label="核查结论">
          <ElSelect v-model="data.decision" placeholder="请核对现场及关联事项">
            <ElOption label="核实差异并留档" value="VERIFIED" /><ElOption
              label="驳回申请"
              value="DISMISSED"
            /> </ElSelect
        ></ElFormItem>
        <div v-else class="mz-detail-note"><strong>核查意见</strong>{{ row?.resolution }}</div>
      </div>
      <template v-if="label === '盘点更正'">
        <section class="mz-detail-block movement">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="PackageMovingIcon" :size="18" aria-hidden="true" />原流水信息</h3>
          <ElDescriptions class="mz-facts" border :column="1" label-width="112px">
            <ElDescriptionsItem label="变动类型">{{ movementNames[row?.type ?? ''] }} · {{ row?.movement }}</ElDescriptionsItem>
            <ElDescriptionsItem label="当前有效变动">{{ row?.effectiveCount }} 头</ElDescriptionsItem>
            <ElDescriptionsItem v-if="row?.earTags" label="原流水耳标">{{ row.earTags }}</ElDescriptionsItem>
          </ElDescriptions>
        </section>
        <ElFormItem label="正确的变动总头数">
          <ElInputNumber
            v-model="data.count"
            :precision="0"
            :min="0"
            :max="2147483647"
            @change="data.correctionChecked = false"
          />
        </ElFormItem>
        <ElAlert
          type="warning"
          :closable="false"
          v-if="!data.review"
          title="填写实际变动量，不能填写盘点后的总存栏。填 0 将整笔冲销，涉及的耳标会回到原位置。"
        />
        <ElAlert
          v-else
          type="info"
          :closable="false"
          title="提交至历史更正核查，不修改存栏或耳标归属。"
        />
        <ElCheckbox v-model="data.review" @change="data.correctionChecked = false"
          >已有后续记录，申请历史核查</ElCheckbox
        >
        <ElCheckbox v-model="data.correctionChecked" :disabled="data.count === row?.effectiveCount">
          {{
            data.review
              ? '确认申请核查 ' + data.count + ' 头'
              : data.count === 0
                ? '确认整笔冲销'
                : '确认调整为 ' + data.count + ' 头'
          }}，保留原始记录
        </ElCheckbox>
      </template>
      <template v-if="label === '存栏变动'">
        <ElFormItem label="变动类型"
          ><ElSelect v-model="data.type"
            ><ElOption v-for="v in ['入栏', '出栏', '转栏 / 拆并批次']" :key="v" :value="v" /></ElSelect
        ></ElFormItem>
        <ElFormItem label="现场发生时间（本地时间，可留空）">
          <ElDatePicker v-model="data.occurredAt" type="datetime" placeholder="未知时可留空"/>
        </ElFormItem>
        <p class="mz-detail-note">现场时间仅供追溯，存栏从本次登记成功时生效。</p>
        <ElFormItem v-if="data.type === '出栏'" label="出栏分类">
          <ElSelect v-model="data.exitCategory" clearable placeholder="未分类">
            <ElOption label="死亡" value="DEATH"/>
            <ElOption label="淘汰" value="CULL"/>
            <ElOption label="销售" value="SALE"/>
            <ElOption label="其他" value="OTHER"/>
          </ElSelect>
        </ElFormItem>
        <template v-for="p in parts" :key="p">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="p === 'source' ? ArrowUpRight01Icon : ArrowDownLeft01Icon" :size="18" aria-hidden="true" />
            {{ p === 'source' ? '来源' : '目标' }}
          </h3>
          <div class="pair">
            <ElSelect v-model="data[p].batchId" aria-label="批次" placeholder="选择批次"
              ><ElOption
                v-for="b in directory.batches?.filter((x) => !x.archived)"
                :key="b.id"
                :value="b.id"
                :label="b.code"
            /></ElSelect>
            <ElSelect v-model="data[p].penId" aria-label="栏位" placeholder="选择栏位"
              ><ElOption
                v-for="b in directory.pens?.filter((x) => x.enabled)"
                :key="b.id"
                :value="b.id"
                :label="b.name + ' · ' + b.code"
            /></ElSelect>
          </div>
        </template>
        <ElFormItem v-if="data.type !== '入栏' && animals.length" label="本次移动的耳标（计入下方总头数）"
          ><ElSelect
            v-model="data.animalIds"
            multiple
            filterable
            clearable
            placeholder="仅选择随本次流水移动的个体"
            ><ElOption v-for="a in animals" :key="a.id" :value="a.id" :label="a.earTag" /></ElSelect
        ></ElFormItem>
        <ElFormItem label="头数"
          ><ElInputNumber v-model="data.count" :min="1" :precision="0"
        /></ElFormItem>
      </template>
      <ElAlert
        v-if="label === '冻结'"
        type="warning"
        :closable="false"
        title="冻结将撤销待接受的邀请，中止未完成的问答、外部提醒和资料解析。恢复后不会自动重发，资料解析可手动重试。"
      />
      <template v-if="label === '归档'">
        <ElAlert
          :closable="false"
          :type="blockers?.length === 0 ? 'info' : 'warning'"
          :title="
            checking
              ? '正在核对存栏和在办事项'
              : !blockers
                ? '暂时无法确认归档条件'
                : blockers.length
                  ? row?.code + ' · 请先清空存栏、暂停计划或结清以下事项'
                  : row?.code + ' · 归档后，已暂停的巡检计划将结束，历史记录仍可查询。'
          "
        />
        <ElTable v-if="blockers?.length" :data="blockers" max-height="300">
          <ElTableColumn label="事项及编号" min-width="136"
            ><template #default="{ row: item }"
              >{{ kinds[item.kind] }}<br /><small class="reference">{{ item.id }}</small></template
            ></ElTableColumn
          >
          <ElTableColumn label="负责人" min-width="100"
            ><template #default="{ row: item }">{{
              item.login || queues[item.queue] || '待分配'
            }}</template></ElTableColumn
          >
        </ElTable>
        <ElButton :icon="actionIcon.refresh" link type="primary" :loading="checking" :disabled="s.busy" @click="checkBatch"
          >刷新归档清单</ElButton
        >
      </template>
      <ElFormItem
        v-if="label !== '查看核查' && (reasonOnly || label === '存栏变动')"
        :label="label === '核查差异' ? '核查意见' : '操作原因'"
        ><ElInput v-model.trim="data.reason" maxlength="240" type="textarea"
      /></ElFormItem>
      <ElAlert
        v-if="label === '撤销'"
        type="warning"
        title="撤销后，原邀请码将立即失效。"
        :closable="false"
      />
      <ElAlert v-if="s.error" type="error" :title="s.error" :closable="false" />
    </ElForm>
    <template #footer>
      <ElButton :icon="secret ? actionIcon.check : actionIcon.cancel" :disabled="s.busy" @click="visible = false">{{
        secret ? '已保存并关闭' : '取消'
      }}</ElButton>
      <ElButton :icon="actionIcon.reject" v-if="label === '处理邀请'" :disabled="s.busy" @click="save(true)">拒绝</ElButton>
      <ElButton :icon="label === '处理邀请' ? actionIcon.invite : actionIcon.check"
        v-if="!secret && label !== '查看核查'"
        :disabled="
          (label === '核查差异' && (!data.decision || !data.reason)) ||
          archiveBlocked || (label === '邀请成员' && !!existing) ||
          (needsVerification && !data.vetVerified) ||
          (label === '盘点更正' &&
            (!data.correctionChecked || !data.reason || data.count === row?.effectiveCount))
        "
        type="primary"
        :loading="s.busy"
        @click="save()"
        >{{ label === '处理邀请' ? '接受邀请' : '确认' }}</ElButton
      >
    </template>
  </MzDialog>
</template>
<style scoped>
.snapshots {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(280px,100%), 1fr));
  gap: 16px;
}
.movement, .impact { margin-bottom:18px; }
.impact-items { max-height: 42dvh; overflow: auto; }
.grant-title { margin:16px 0 12px; }
.grant-expiry { margin-top:16px; }
.mz-detail-note strong { display:block; font-weight:500; color:var(--mz-heading); margin-bottom:4px; }
small.reference { display:block; color:var(--mz-muted); }

.reference {
  overflow-wrap: anywhere;
  user-select: all;
}
.el-checkbox {
  max-width: 100%;
  height: auto;
  white-space: normal;
  overflow-wrap: anywhere;
}
.pair {
  display: flex;
  gap: 8px;
  margin: 12px 0;
}
.pair .el-select { min-width:0; }
p.mz-detail-note { margin:12px 0; }
@media (max-width: 520px) {
  .pair { display:grid; grid-template-columns:minmax(0,1fr); gap:10px; }
  .pair .el-button { justify-self:end; min-height:44px; }
  .pair .el-select { --el-component-size:44px; }
}
</style>
