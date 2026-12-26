<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import { CheckListIcon, CheckmarkCircle01Icon, AlertCircleIcon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { computed, reactive, ref, watch } from 'vue'
import {
  ElForm,
  ElFormItem,
  ElInput,
  ElSelect,
  ElOption,
  ElInputNumber,
  ElDatePicker,
  ElButton,
  ElDescriptions,
  ElDescriptionsItem,
  ElAlert,
  ElMessage,
  ElRadioGroup,
  ElRadioButton,
  ElDivider,
} from 'element-plus'
import { matchesHealthReceipt } from '../../../../../shared/health-receipt'
import { ApiFailure, ExpiredUpload } from '@/api/errors'
import { useSession } from '@/stores/session'
import { type FieldRow, type Candidate, type Position, reportDraft } from '@/features/health/model'
import { err } from '@/shared/utils/format'
import ReportFields from './ReportFields.vue'
const s = useSession()
const props = defineProps<{ positions: Position[]; candidates: Candidate[] }>()
const emit = defineEmits<{ saved: [id?: string, change?: 'added' | 'updated'] }>()
const open = ref(false),
  busy = ref(false),
  uploads = ref(0),
  error = ref(''),
  mode = ref(''),
  row = ref<FieldRow>()
const uploading = computed(() => uploads.value > 0)
const initial = () => ({
  key: crypto.randomUUID(),
  pendingBody: '',
  name: '',
  checklist: '精神状态\n采食饮水\n栏舍环境',
  location: '',
  memberId: '',
  firstAt: '',
  days: 1,
  minutes: 120,
  observedAt: new Date().toISOString(),
  count: 1,
  answers: [] as string[],
  notes: '',
  reports: [reportDraft()],
  reason: '',
  changes: '',
  startsAt: new Date().toISOString(),
  endsAt: '',
  version: 0,
})
const form = reactive(initial())
const pos = computed(() => props.positions.find((x) => x.batchId + '/' + x.penId === form.location))
const people = computed(() => {
  const vet = ['安排值班', '分派兽医'].includes(mode.value)
  const pen = pos.value?.penId ?? row.value?.penId
  const subset = props.candidates.filter(
    (c) => c.role === (vet ? 'VET' : 'WORKER') && (mode.value === '安排值班' || c.penId === pen),
  )
  return [...new Map(subset.map((c) => [c.memberId, c])).values()]
})
const checks = computed<string[]>(() => JSON.parse(row.value?.checklist || '[]'))
const abnormal = computed(() => form.answers.includes('ABNORMAL'))
const reporting = computed(
  () => ['临时上报', '补充材料'].includes(mode.value) || (mode.value === '填写巡检' && abnormal.value),
)
const draftKey = ref('')
const restored = ref(false)
const retry = ref(false)
const pending = computed(() => !!form.pendingBody)
type Result = { id?: string; incidentIds?: string[]; status?: string }
watch(
  form,
  () => {
    if (open.value && draftKey.value) s.saveDraft(draftKey.value, JSON.stringify(form))
  },
  { deep: true, flush: 'sync' },
)
function show(action: string, record?: FieldRow) {
  mode.value = action
  row.value = record
  error.value = ''
  restored.value = false
  retry.value = false
  draftKey.value = ['填写巡检', '临时上报', '补充材料'].includes(action)
    ? [s.base, action, record?.id].join(':')
    : ''
  const stored = s.draft(draftKey.value)
  const data = initial()
  if (action === '调整计划' && record) {
    data.name = record.name
    data.days = record.cadenceDays
    data.minutes = record.deadlineMinutes
    data.location = record.batchId + '/' + record.penId
    data.checklist = checks.value.join('\n')
    data.memberId = props.candidates.some(
      (c) => c.memberId === record.memberId && c.role === 'WORKER' && c.penId === record.penId,
    )
      ? (record.memberId ?? '')
      : ''
  }
  data.version = record?.rowVersion ?? 0
  data.answers = checks.value.map(() => '')
  if (record?.stock) data.count = record.stock
  if (record?.attachmentPending) data.reports[0]!.attachmentPending = true
  if (stored) {
    const draft = JSON.parse(stored)
    if (
      draft.version === data.version &&
      (!draft.location || props.positions.some((p) => p.batchId + '/' + p.penId === draft.location))
    ) {
      Object.assign(data, draft)
      restored.value = true
    }
  }
  Object.assign(form, data)
  open.value = true
}
defineExpose({ show })
function restart() {
  s.discard(draftKey.value)
  open.value = false
  show(mode.value, row.value)
}
function payload() {
  const a = mode.value,
    r = row.value
  const where = pos.value ?? r
  const location = { batchId: where?.batchId, penId: where?.penId, houseId: where?.houseId }
  const report = (x: ReturnType<typeof reportDraft>) => ({
    ...x,
    ...location,
    affectedCount: x.countUnknown ? null : x.affectedCount,
    occurredAt: form.observedAt,
  })
  const change = { reason: form.reason, memberId: form.memberId || null }
  let path = '',
    body: unknown = change
  switch (a) {
    case '调整计划':
    case '新建计划':
      path = 'inspection-plans'
      body = {
        ...location,
        name: form.name,
        checklist: form.checklist
          .split('\n')
          .map((x) => x.trim())
          .filter(Boolean),
        firstAt: form.firstAt || null,
        cadenceDays: form.days,
        deadlineMinutes: form.minutes,
        memberId: form.memberId || null,
      }
      if (a === '调整计划') {
        path += '/' + r!.id + '/revisions'
        body = { plan: body, reason: form.reason }
      }
      break
    case '安排值班':
      path = 'vet-shifts'
      body = { memberId: form.memberId || null, startsAt: form.startsAt, endsAt: form.endsAt || null }
      break
    case '取消值班':
      path = 'vet-shifts/' + r!.id + '/cancel'
      break
    case '暂停计划':
    case '恢复计划':
      path = 'inspection-plans/' + r!.id + (a === '暂停计划' ? '/pause' : '/resume')
      break
    case '开始巡检':
    case '撤销任务':
    case '重新分派':
      path =
        'inspection-tasks/' +
        r!.id +
        '/' +
        (a === '开始巡检' ? 'start' : a === '撤销任务' ? 'cancel' : 'reassign')
      break
    case '填写巡检':
      if (form.answers.some((x) => !x)) throw new Error('请逐项确认检查结果')
      path = 'inspection-tasks/' + r!.id + '/submit'
      body = {
        clientEventId: form.key,
        observedAt: form.observedAt,
        observedCount: form.count,
        answers: form.answers,
        notes: form.notes,
        outcome: abnormal.value ? 'ABNORMAL' : 'NORMAL',
        incidents: abnormal.value ? form.reports.map(report) : [],
      }
      break
    case '追加更正':
      path = 'inspection-records/' + r!.id + '/corrections'
      body = { reason: form.reason, changes: form.changes }
      break
    case '临时上报':
      path = 'incidents'
      body = { ...report(form.reports[0]!), clientEventId: form.key }
      break
    case '分派兽医':
      path = 'incidents/' + r!.id + '/assign'
      break
    case '补充材料':
      path = 'incidents/' + r!.id + '/supplements'
      body = form.reports[0]
      break
    default:
      throw new Error('不支持该操作')
  }
  return { path, body }
}
async function save() {
  if (busy.value || uploading.value) return
  busy.value = true
  error.value = ''
  try {
    if (!pending.value) {
      if (mode.value === '调整计划' && (!form.reason || !form.memberId))
        throw new Error('请确认执行人并填写调整原因')
      if (['调整计划', '新建计划', '临时上报'].includes(mode.value) && !pos.value)
        throw new Error('请选择有存栏的批次和栏位')
      if (reporting.value && form.reports.some((x) => !x.description.trim()))
        throw new Error('请填写现场描述')
    }
    const inspection = mode.value === '填写巡检'
    const health = inspection || mode.value === '临时上报'
    const taskId = inspection ? row.value!.id : undefined
    const base = s.base
    const identity = s.me?.user
    const valid = () =>
      s.base === base &&
      s.me?.user.sessionId === identity?.sessionId &&
      s.me?.user.contextVersion === identity?.contextVersion
    const check = pending.value && !retry.value
    const { path, body } = pending.value ? JSON.parse(form.pendingBody) : payload()
    const expected = inspection ? body.incidents.length : 0
    let result: Result
    if (check) {
      try {
        result = await s.api<Result>(base + '/submissions/' + form.key)
      } catch (e) {
        if (valid() && e instanceof ApiFailure && e.status === 404 && e.code === 'NOT_FOUND') {
          retry.value = true
          error.value = '暂未查到回执，可使用原编号和原文重试。'
          return
        }
        throw e
      }
    } else {
      retry.value = false
      if (health && !pending.value) form.pendingBody = JSON.stringify({ path, body })
      try {
        result = await s.api<Result>(base + '/' + path, 'POST', body, row.value?.rowVersion, form.key)
      } catch (e) {
        if (
          valid() &&
          health &&
          (e instanceof ExpiredUpload ||
            (e instanceof ApiFailure &&
              [400, 403, 404, 409, 412, 422, 428].includes(e.status) &&
              e.code !== 'FAILED'))
        )
          form.pendingBody = ''
        throw e
      }
    }
    if (!valid()) return
    if (health && !matchesHealthReceipt(result, form.key, taskId, expected))
      throw new Error('回执与原提交不符，请核对后再继续')
    open.value = false
    s.discard(draftKey.value)
    ElMessage.success(
      result?.status === 'UNASSIGNED'
        ? '上报成功，已通知管理者分派'
        : result?.status === 'WAITING'
          ? '上报成功，已通知值班兽医'
          : result?.incidentIds?.length
            ? '巡检与异常已一并提交'
            : mode.value + '成功',
    )
    const id = row.value?.id ?? (typeof result === 'string' ? result : result?.id)
    emit('saved', id, row.value ? 'updated' : 'added')
  } catch (e) {
    if (e instanceof ExpiredUpload && !pending.value) form.key = crypto.randomUUID()
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <MzDialog
    v-model="open"
    :title="mode"
    width="min(94vw,590px)"
    top="5vh"
    :close-on-click-modal="false"
    :show-close="!busy && !uploading"
    :close-on-press-escape="!busy && !uploading"
    destroy-on-close
  >
    <ElForm class="field-editor" label-position="top" @submit.prevent="save" :disabled="busy || pending">
      <ElAlert
        v-if="pending"
        type="warning"
        :closable="false"
        title="提交结果待确认，原文已锁定。请先核对回执，避免重复上报。"
      />
      <ElAlert
        v-else-if="restored"
        title="已恢复本次登录下的草稿，请核对后提交"
        type="info"
        :closable="false"
      />
      <ElDescriptions v-if="row && (row.name || row.house || row.pen || row.batch || row.login)"
        class="mz-facts" border :column="1" label-width="96px">
        <ElDescriptionsItem v-if="row.name" label="计划">{{ row.name }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="row.house || row.pen" label="舍栏">{{ [row.house, row.pen].filter(Boolean).join(' / ') }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="row.batch" label="批次">{{ row.batch }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="row.login" label="人员">{{ row.login }}</ElDescriptionsItem>
      </ElDescriptions>
      <ElFormItem v-if="['新建计划', '调整计划'].includes(mode)" label="计划名称"
        ><ElInput v-model.trim="form.name" maxlength="60"
      /></ElFormItem>
      <ElFormItem v-if="['临时上报', '新建计划'].includes(mode)" label="场舍 / 栏位 / 批次">
        <ElSelect
          v-model="form.location"
          filterable
          no-data-text="暂无可用存栏，请先核对责任区和入栏记录"
          @change="form.memberId = ''"
        >
          <ElOption
            v-for="p in positions"
            :key="p.batchId + p.penId"
            :label="p.label"
            :value="p.batchId + '/' + p.penId"
        /></ElSelect>
      </ElFormItem>
      <ElFormItem
        v-if="['新建计划', '调整计划', '重新分派', '分派兽医', '安排值班'].includes(mode)"
        :label="['分派兽医', '安排值班'].includes(mode) ? '兽医' : '执行人'"
        ><ElSelect v-model="form.memberId" no-data-text="暂无合资格成员，请检查责任区">
          <ElOption
            v-for="c in people"
            :key="c.memberId"
            :label="c.login"
            :value="c.memberId" /></ElSelect
      ></ElFormItem>
      <template v-if="['新建计划', '调整计划'].includes(mode)">
        <ElAlert
          v-if="mode === '调整计划'"
          :closable="false"
          type="info"
          :title="
            '已派任务沿用旧版。' +
            (row?.status === 'PAUSED' ? '新版仍暂停，恢复后派发。' : '新版将接替当前计划。')
          "
        />
        <ElFormItem label="首次派单时间"
          ><ElDatePicker
            type="datetime"
            v-model="form.firstAt"
            :placeholder="mode === '调整计划' ? '留空沿用下次派单时间' : '留空立即派发'"
        /></ElFormItem>
        <div class="field-pair">
          <ElFormItem label="间隔天数（0 表示仅一次）">
            <ElInputNumber v-model="form.days" :min="0" :max="365" :precision="0" />
          </ElFormItem>
          <ElFormItem label="办结时限（分钟）">
            <ElInputNumber v-model="form.minutes" :min="1" :max="10080" :precision="0" />
          </ElFormItem>
        </div>
        <ElFormItem label="检查项（每行一项）"
          ><ElInput v-model="form.checklist" type="textarea" :rows="4"
        /></ElFormItem>
      </template>
      <div v-if="mode === '安排值班'" class="field-pair">
        <ElFormItem label="开始时间"><ElDatePicker v-model="form.startsAt" type="datetime" /></ElFormItem>
        <ElFormItem label="结束时间"><ElDatePicker v-model="form.endsAt" type="datetime" /></ElFormItem>
      </div>
      <div v-if="['填写巡检', '临时上报'].includes(mode)" :class="{ 'field-pair': mode === '填写巡检' }">
        <ElFormItem label="现场观察时间">
          <ElDatePicker type="datetime" v-model="form.observedAt" />
        </ElFormItem>
        <ElFormItem v-if="mode === '填写巡检'" label="观察数量（头）">
          <ElInputNumber v-model="form.count" :min="1" :precision="0" />
        </ElFormItem>
      </div>
      <template v-if="mode === '填写巡检'">
        <section v-if="checks.length" class="field-checks">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />检查项
          </h3>
          <div class="field-pair">
            <ElFormItem v-for="(check, i) in checks" :key="check" :label="check">
              <ElRadioGroup v-model="form.answers[i]" size="large">
                <ElRadioButton value="NORMAL"><span class="mz-option-label"><HugeiconsIcon :icon="CheckmarkCircle01Icon" :size="16" aria-hidden="true" />正常</span></ElRadioButton>
                <ElRadioButton value="ABNORMAL"><span class="mz-option-label"><HugeiconsIcon :icon="AlertCircleIcon" :size="16" aria-hidden="true" />异常</span></ElRadioButton>
              </ElRadioGroup>
            </ElFormItem>
          </div>
        </section>
        <ElFormItem label="巡检备注"
          ><ElInput type="textarea" v-model="form.notes" maxlength="1000"
        /></ElFormItem>
      </template>
      <template v-if="reporting">
        <template v-for="(x, i) in form.reports" :key="i">
          <ElDivider v-if="mode === '填写巡检'">异常 {{ i + 1 }}</ElDivider>
          <ReportFields
            :busy="busy || pending"
            :model-value="x"
            @update:model-value="(v) => (form.reports[i] = v)"
            :supplement="mode === '补充材料'"
            :stock="pos?.count ?? row?.stock"
            @busy="(v) => (uploads += v ? 1 : -1)"
          />
          <ElButton :icon="actionIcon.remove" v-if="i > 0" :disabled="uploading" @click="form.reports.splice(i, 1)"
            >移除此条</ElButton
          >
        </template>
        <ElButton :icon="actionIcon.add"
          v-if="mode === '填写巡检' && form.reports.length < 10"
          type="primary"
          plain
          @click="form.reports.push(reportDraft())"
          >再登记一条异常</ElButton
        >
      </template>
      <ElFormItem v-if="mode === '追加更正'" label="更正内容（保留原记录）"
        ><ElInput v-model="form.changes" type="textarea" maxlength="1000"
      /></ElFormItem>
      <ElFormItem
        v-if="
          [
            '调整计划',
            '撤销任务',
            '暂停计划',
            '恢复计划',
            '重新分派',
            '追加更正',
            '取消值班',
            '分派兽医',
          ].includes(mode)
        "
        label="操作原因"
        ><ElInput type="textarea" v-model.trim="form.reason" maxlength="240"
      /></ElFormItem>
      <ElAlert v-if="error" :title="error" type="error" :closable="false" />
    </ElForm>
    <template #footer>
      <ElButton :icon="actionIcon.clear" v-if="draftKey && !pending" :disabled="busy || uploading" link @click="restart"
        >清空草稿</ElButton
      >
      <ElButton :icon="draftKey ? actionIcon.save : actionIcon.cancel" :disabled="busy || uploading" @click="open = false">{{
        draftKey ? '保存草稿并关闭' : '取消'
      }}</ElButton>
      <ElButton :icon="pending ? retry ? actionIcon.retry : actionIcon.verify : actionIcon.send" type="primary" :disabled="uploading" :loading="busy" @click="save">{{
        pending
          ? retry
            ? '按原文重试'
            : '核对回执'
          : mode === '填写巡检' && abnormal
            ? '提交巡检和异常'
            : '确认'
      }}</ElButton>
    </template>
  </MzDialog>
</template>
<style scoped>
.field-editor > :is(.el-alert, .mz-facts, .field-checks) { margin-bottom: 16px; }
.field-pair {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 224px), 1fr));
  column-gap: 16px;
}
.field-pair > * { min-width: 0; overflow-wrap: anywhere; }
.field-editor :deep(.el-date-editor),
.field-pair .el-input-number { width: 100%; }
.field-checks {
  padding: 14px 16px 0;
  border-radius: var(--mz-radius);
  background: var(--mz-row-hover);
}
.field-checks h3 { margin-bottom: 12px; }
</style>
