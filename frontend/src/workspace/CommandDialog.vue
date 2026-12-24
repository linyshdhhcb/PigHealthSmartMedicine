<script setup lang="ts">
import { ref, computed, reactive, watch } from 'vue'
import {
  ElDialog,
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
import { useSession, type Row } from './session'
const props = defineProps<{ page: string; directory: Record<string, Row[]> }>()
const emit = defineEmits<{ saved: [] }>()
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
const fresh = () => ({
  login: '',
  targetIdentity: '',
  code: '',
  name: '',
  timezone: 'Asia/Shanghai',
  houseId: '',
  reason: '',
  invitationToken: '',
  correctionChecked: false,
  vetVerified: false,
  validTo: null as Date | null,
  bindings: [{ role: 'WORKER', area: '' }],
  type: '入栏',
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
  PLAN: '巡检计划',
  TASK: '巡检任务',
  INCIDENT: '异常上报',
  CASE: '病例',
  RX: '处方',
  PREVENTION: '防疫计划',
}
const queues: Record<string, string> = { MANAGER: '场长', VET: '兽医队列' }
const blockers = ref<Blocker[]>()
const checking = ref(false)
let checkNo = 0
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
function save(decline = false) {
  if (archiveBlocked.value) return
  s.run(async () => {
    if (needsVerification.value && !data.vetVerified) throw new Error('请先核验兽医任职信息')
    const action = label.value
    const suffix: Record<string, string> = {
      重发邀请: 'invitation',
      重发验证码: 'challenge',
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
          houseId: b.area.startsWith('h') ? b.area.slice(1) : null,
          penId: b.area.startsWith('p') ? b.area.slice(1) : null,
        })),
      }
    } else if (action === '盘点更正') {
      if (
        !Number.isInteger(data.count) ||
        data.count === row.value?.effectiveCount ||
        !data.reason ||
        !data.correctionChecked
      )
        throw Error('请修改头数、说明原因并确认本次更正')
      path = s.base + '/stock-events/' + row.value!.id + '/corrections'
      body = { count: data.count, reason: data.reason }
    } else if (action === '存栏变动') {
      path = s.base + '/stock-events'
      body = {
        source: position('source'),
        animalIds: data.animalIds,
        target: position('target'),
        count: data.count,
        reason: data.reason,
      }
    }
    const result = await s.api<{ challenge?: string }>(path, method, body, row.value?.rowVersion, key)
    secret.value = result?.challenge ?? ''
    if (!secret.value) visible.value = false
    ElMessage.success('操作成功')
    setTimeout(() => emit('saved'), 0)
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
  <ElDialog
    v-model="visible"
    :title="label"
    width="min(92vw,540px)"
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
      <p>仅展示一次。请核对目标身份，通过安全渠道交给本人。</p>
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
      <ElAlert
        v-if="label.endsWith('管理权')"
        type="warning"
        :closable="false"
        :title="'将变更 ' + row?.login + ' 的平台管理权限，该账号所有设备将立即退出。'"
      />
      <template v-if="granting">
        <ElAlert
          type="info"
          :closable="false"
          title="本次提交将完整设置角色与责任区。未分区的角色无区域访问权。"
        />
        <div class="pair" v-for="(b, i) in data.bindings" :key="i">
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
          ><ElButton :disabled="data.bindings.length === 1" @click="data.bindings.splice(i, 1)"
            >移除</ElButton
          >
        </div>
        <ElButton link type="primary" @click="data.bindings.push({ role: 'WORKER', area: '' })"
          >添加授权</ElButton
        >
        <ElFormItem label="授权截止时间（可选）"
          ><ElDatePicker type="datetime" v-model="data.validTo"
        /></ElFormItem>
        <ElFormItem v-if="needsVerification" label="兽医任职核验">
          <ElCheckbox v-model="data.vetVerified"
            >已核实 {{ row?.login || data.targetIdentity || '受邀人' }} 在本场的兽医任职信息</ElCheckbox
          >
          <p>请核对责任区与有效期。系统将记录核验人和核验时间。</p>
        </ElFormItem>
      </template>
      <template v-if="label === '盘点更正'">
        <p>{{ movementNames[row?.type ?? ''] }} · {{ row?.movement }}</p>
        <p>当前有效变动 {{ row?.effectiveCount }} 头</p>
        <p v-if="row?.earTags">原流水耳标 · {{ row.earTags }}</p>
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
          title="填写实际变动量，不能填写盘点后的总存栏。填 0 将整笔冲销，涉及的耳标会回到原位置。"
        />
        <ElCheckbox v-model="data.correctionChecked" :disabled="data.count === row?.effectiveCount">
          {{ data.count === 0 ? '确认整笔冲销' : '确认调整为 ' + data.count + ' 头' }}，保留原始记录
        </ElCheckbox>
      </template>
      <template v-if="label === '存栏变动'">
        <ElFormItem label="变动类型"
          ><ElSelect v-model="data.type"
            ><ElOption v-for="v in ['入栏', '出栏', '转栏 / 拆并批次']" :key="v" :value="v" /></ElSelect
        ></ElFormItem>
        <template v-for="p in parts" :key="p"
          ><p>{{ p === 'source' ? '来源' : '目标' }}</p>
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
        <ElButton link type="primary" :loading="checking" :disabled="s.busy" @click="checkBatch"
          >刷新归档清单</ElButton
        >
      </template>
      <ElFormItem v-if="reasonOnly || label === '存栏变动'" label="操作原因"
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
      <ElButton :disabled="s.busy" @click="visible = false">{{
        secret ? '已保存并关闭' : '取消'
      }}</ElButton>
      <ElButton v-if="label === '处理邀请'" :disabled="s.busy" @click="save(true)">拒绝</ElButton>
      <ElButton
        v-if="!secret"
        :disabled="
          archiveBlocked ||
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
  </ElDialog>
</template>
<style scoped>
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
p {
  margin: 12px 0;
}
</style>
