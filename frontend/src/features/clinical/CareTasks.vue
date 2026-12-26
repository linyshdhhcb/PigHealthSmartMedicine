<script setup lang="ts">
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElDatePicker,
  ElForm,
  ElFormItem,
  ElImage,
  ElInput,
  ElMessage,
  ElOption,
  ElSelect,
  ElSkeleton,
  ElTable,
  ElTableColumn,
  ElTag,
  ElUpload,
  type UploadRawFile,
} from 'element-plus'
import { ExpiredUpload } from '@/api/errors'
import { useSession } from '@/stores/session'
import { useRowFeedback } from '@/shared/utils/row-feedback'
import { err, time } from '@/shared/utils/format'
type Task = {
  id: string
  worker: boolean
  vet: boolean
  manager: boolean
  caseNo: string
  revision: number
  ordinal: number
  rowVersion: number
  pen: string
  batch: string
  house: string
  dueAt: string
  content: string
  feedbackRequired: string
  assignee: string
  workStatus: string
  status: string
  validPosition: boolean
  planStatus: string
  people?: { memberId: string; login: string }[]
  records: {
    id: string
    author: string
    occurredAt: string
    action: string
    completedItems: string
    result: string
    actualTarget: string
    verification: string
    verificationStatus: string
  }[]
  files?: { id: string; recordId: string }[]
}
const props = defineProps<{ target: string }>()
const emit = defineEmits<{ changed: [] }>()
const s = useSession(),
  rows = ref<Task[]>([]),
  detail = ref<Task>(),
  drawer = ref(false),
  visible = ref(false),
  busy = ref(false),
  loading = ref(false),
  error = ref(''),
  failure = ref(''),
  action = ref(''),
  filter = ref('进行中')
const states: Record<string, string> = {
  PENDING: '待执行',
  STARTED: '执行中',
  BLOCKED: '受阻',
  PAUSED: '已暂停',
  DONE: '已完成',
  CANCELLED: '已撤销',
  UNASSIGNED: '待分派',
  ASSIGN: '分派',
  START: '开始执行',
  PARTIAL: '部分完成',
  COMPLETE: '全部完成',
  TERMINATE: '终止任务',
  BLOCK: '报告受阻',
  LATE: '历史补传',
  VERIFY: '核实历史反馈',
}
const state = (t: Task) => states[t.workStatus === 'UNASSIGNED' ? 'UNASSIGNED' : t.status]
const shown = computed(() =>
  rows.value.filter(
    (t) =>
      filter.value === '全部' ||
      (filter.value === '进行中' ? !['CANCELLED', 'DONE'].includes(t.status) : filter.value === state(t)),
  ),
)
const photos = ref<Record<string, string>>({})
function release() {
  Object.values(photos.value).forEach((url) => URL.revokeObjectURL(url))
  photos.value = {}
}
onUnmounted(() => {
  drawer.value = false
  release()
})
async function photo(id: string) {
  try {
    const file = await s.api<Blob>(s.base + '/files/' + id + '/content')
    if (drawer.value && !photos.value[id]) photos.value[id] = URL.createObjectURL(file)
  } catch (e) {
    ElMessage.error(err(e))
  }
}
const rowFeedback = useRowFeedback()
async function load(target = '', updated = false) {
  rowFeedback.clear()
  loading.value = true
  error.value = ''
  drawer.value = false
  release()
  try {
    rows.value = await s.api(s.base + '/care-tasks')
    if (updated && rows.value.some(row => row.id === target)) rowFeedback.mark('updated', [target])
    if (target) {
      detail.value = await s.api(s.base + '/care-tasks/' + target)
      drawer.value = true
    }
  } catch (e) {
    error.value = err(e)
  } finally {
    loading.value = false
  }
}
const compact = ref(false)
const small = window.matchMedia('(max-width:760px)')
function responsive() { compact.value = small.matches }
responsive()
small.addEventListener('change', responsive)
onUnmounted(() => small.removeEventListener('change', responsive))
onMounted(() => load(props.target))
const actions = computed(() => {
  const t = detail.value,
    out: string[] = []
  if (!t) return out
  const open = t.planStatus === 'ACTIVE' && t.validPosition && !['CANCELLED', 'DONE'].includes(t.status)
  if (open && t.worker) {
    if (t.status === 'PENDING') out.push('START')
    if (t.status === 'STARTED') out.push('PARTIAL', 'COMPLETE')
    if (t.status !== 'BLOCKED') out.push('BLOCK')
  }
  if (open && t.manager) out.push('ASSIGN')
  if (t.vet && !['CANCELLED', 'DONE'].includes(t.status)) out.push('TERMINATE')
  if (!open && t.worker) out.push('LATE')
  return out
})
function blank() {
  return {
    memberId: '',
    recordId: undefined as string | undefined,
    reason: '',
    actualTarget: '',
    occurredAt: new Date(),
    result: '',
    completedItems: '',
    attachmentIds: [] as string[],
  }
}
const form = ref(blank()),
  feedback = computed(() => ['PARTIAL', 'COMPLETE', 'BLOCK', 'LATE'].includes(action.value)),
  uploading = ref(false)
function show(code: string, recordId?: string) {
  action.value = code
  form.value = blank()
  form.value.recordId = recordId
  visible.value = true
  failure.value = ''
}
async function upload(file: UploadRawFile) {
  if (uploading.value) return false
  uploading.value = true
  try {
    if (file.size > 8388608) throw new Error('单张图片不能超过 8 MB')
    const data = new FormData()
    data.append('file', file)
    const result = await s.api<{ id: string }>(s.base + '/files', 'POST', data)
    form.value.attachmentIds.push(result.id)
  } catch (e) {
    failure.value = err(e)
  } finally {
    uploading.value = false
  }
  return false
}
async function submit() {
  const t = detail.value,
    f = form.value,
    k = action.value
  if (!t || busy.value || uploading.value) return
  if (
    (k === 'ASSIGN' && !f.memberId) ||
    (['TERMINATE', 'ASSIGN', 'BLOCK', 'VERIFY'].includes(k) && !f.reason.trim()) ||
    (feedback.value &&
      (!f.actualTarget.trim() ||
        !f.occurredAt ||
        !f.completedItems.trim() ||
        (k !== 'BLOCK' && !f.result.trim())))
  ) {
    failure.value = '请完整填写执行记录'
    return
  }
  busy.value = true
  try {
    const routes: Record<string, string> = {
      START: 'start',
      ASSIGN: 'assign',
      PARTIAL: 'executions',
      COMPLETE: 'executions',
      TERMINATE: 'terminate',
      BLOCK: 'block',
      LATE: 'late-feedback',
      VERIFY: 'verify',
    }
    await s.api(
      s.base + '/care-tasks/' + t.id + '/' + routes[k],
      'POST',
      { ...f, memberId: f.memberId || undefined, complete: k === 'COMPLETE' },
      t.rowVersion,
    )
    visible.value = false
    ElMessage.success('已保存')
    emit('changed')
    await load(t.id, true)
  } catch (e) {
    failure.value = e instanceof ExpiredUpload ? e.message : err(e) + '，请刷新并核对任务版本'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <section class="tasks mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/assignment.svg" alt="" />处置任务</h1>
        <p>{{ s.farm?.name }} · {{ rows.filter((t) => t.status === 'BLOCKED').length }} 项受阻</p>
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <div class="mz-list-toolbar">
        <div class="mz-filter-field">
          <label for="task-state">任务状态</label>
          <ElSelect id="task-state" v-model="filter" aria-label="任务状态" style="width: 150px"
          ><ElOption
            v-for="k in [
              '进行中',
              '待分派',
              '待执行',
              '执行中',
              '受阻',
              '已暂停',
              '已完成',
              '已撤销',
              '全部',
            ]"
            :key="k"
            :value="k"
            :label="k" /></ElSelect>
        </div>
        <ElButton :loading="loading" @click="load()">刷新</ElButton>
      </div>
      <ElAlert v-if="error" type="error" :title="error" />
      <ElTable :key="String(compact)" :data="shown" row-key="id" :row-class-name="rowFeedback.rowClass" :aria-busy="loading">
        <template #empty>
          <ElSkeleton v-if="loading" class="mz-table-skeleton" :count="3" :rows="3" role="status" aria-label="正在加载处置任务" />
          <template v-else>{{ error ? '请刷新重试' : '暂无符合条件的处置任务' }}</template>
        </template>
        <ElTableColumn label="病例与对象" min-width="190"
          ><template #default="{ row }"
            ><strong>{{ row.caseNo }} · V{{ row.revision }} · 任务 {{ row.ordinal }}</strong>
            <p>{{ row.house }} / {{ row.pen }} · {{ row.batch }}</p>
            <p class="compact">
              {{ state(row as Task) }} · {{ row.assignee || '待分派' }}<br />截止 {{ time(row.dueAt) }}
            </p></template
          ></ElTableColumn
        >
        <ElTableColumn v-if="!compact" label="执行人" min-width="116"
          ><template #default="{ row }">{{ row.assignee || '待分派' }}</template></ElTableColumn
        >
        <ElTableColumn v-if="!compact" label="截止时间" min-width="180"
          ><template #default="{ row }">{{ time(row.dueAt) }}</template></ElTableColumn
        >
        <ElTableColumn v-if="!compact" label="状态" width="100"
          ><template #default="{ row }"
            ><ElTag :type="row.status === 'BLOCKED' ? 'danger' : 'primary'">{{
              state(row as Task)
            }}</ElTag></template
          ></ElTableColumn
        >
        <ElTableColumn label="操作" width="70" fixed="right"
          ><template #default="{ row }"
            ><ElButton link type="primary" :disabled="loading" @click="load(row.id)"
              >查看</ElButton
            ></template
          ></ElTableColumn
        >
      </ElTable></ElCard
    >
  </section>
  <MzDrawer v-model="drawer" title="处置任务详情" size="min(540px,94vw)" destroy-on-close>
    <template v-if="detail"
      ><h2>
        {{ detail.caseNo }} · V{{ detail.revision }} · 任务 {{ detail.ordinal }}
        <ElTag>{{ state(detail) }}</ElTag>
      </h2>
      <p>
        {{ detail.house }} / {{ detail.pen }} · {{ detail.batch }} · {{ detail.assignee || '待分派' }}
      </p>
      <p>截止 {{ time(detail.dueAt) }}</p>
      <ElAlert
        v-if="!detail.validPosition"
        type="warning"
        title="原位置存栏已变化，请联系兽医核对，勿按旧版继续执行。"
        :closable="false"
      />
      <p v-if="detail.content">{{ detail.content }}</p>
      <p v-if="detail.feedbackRequired">反馈项 · {{ detail.feedbackRequired }}</p>
      <div class="line">
        <ElButton
          v-for="(k, index) in actions"
          :key="k"
          :type="['BLOCK', 'TERMINATE'].includes(k) ? 'warning' : index === 0 ? 'primary' : 'default'"
          :plain="['BLOCK', 'TERMINATE'].includes(k)"
          @click="show(k)"
          >{{ states[k] }}</ElButton
        >
      </div>
      <h2>执行记录</h2>
      <article v-for="r in detail.records" :key="r.id">
        <strong>{{ states[r.action] }} · {{ r.author }}</strong>
        <ElTag v-if="r.verificationStatus === 'PENDING'" type="warning">待核实</ElTag>
        <ElButton
          v-if="detail.vet && r.verificationStatus === 'PENDING'"
          link
          type="primary"
          @click="show('VERIFY', r.id)"
          >核实反馈</ElButton
        >
        <p v-if="r.verification">已核实 · {{ r.verification }}</p>
        <p>{{ time(r.occurredAt) }} {{ r.actualTarget }}</p>
        <p v-if="r.completedItems">完成项 · {{ r.completedItems }}</p>
        <p v-if="r.result">{{ r.result }}</p>
        <template v-for="f in detail.files?.filter((f) => f.recordId === r.id)" :key="f.id"
          ><ElImage
            v-if="photos[f.id]"
            style="width: 96px; height: 96px"
            :src="photos[f.id]"
            :preview-src-list="[photos[f.id]!]"
            preview-teleported
          /><ElButton v-else link type="primary" @click="photo(f.id)">查看图片</ElButton></template
        >
      </article></template
    ></MzDrawer
  >
  <MzDialog
    v-model="visible"
    :title="states[action]"
    width="min(480px,94vw)"
    append-to-body
    :close-on-click-modal="false"
    :show-close="!busy && !uploading"
    :close-on-press-escape="!busy && !uploading"
  >
    <p>{{ detail?.caseNo }} · {{ detail?.pen }} · {{ detail?.batch }}</p>
    <ElAlert v-if="action === 'LATE'" title="历史记录仅供核实，不计入当前进度。" :closable="false" />
    <ElAlert v-if="failure" type="error" :title="failure" :closable="false" />
    <ElForm label-position="top" @submit.prevent="submit">
      <ElFormItem v-if="action === 'ASSIGN'" label="执行人" required
        ><ElSelect v-model="form.memberId" filterable
          ><ElOption
            v-for="p in detail?.people"
            :key="p.memberId"
            :label="p.login"
            :value="p.memberId" /></ElSelect
      ></ElFormItem>
      <template v-if="feedback">
        <ElFormItem label="实际对象" required
          ><ElInput v-model="form.actualTarget" maxlength="240" placeholder="核对后填写栏位与批次"
        /></ElFormItem>
        <ElFormItem label="执行时间" required
          ><ElDatePicker type="datetime" v-model="form.occurredAt"
        /></ElFormItem>
        <ElFormItem label="已完成事项" required
          ><ElInput v-model="form.completedItems" maxlength="1000"
        /></ElFormItem>
        <ElFormItem v-if="action !== 'BLOCK'" label="结果" required
          ><ElInput type="textarea" v-model="form.result" maxlength="1000"
        /></ElFormItem>
        <ElUpload
          accept="image/jpeg,image/png"
          :before-upload="upload"
          :show-file-list="false"
          :disabled="busy || uploading || form.attachmentIds.length >= 6"
          ><ElButton :loading="uploading"
            >上传图片（{{ form.attachmentIds.length }}/6）</ElButton
          ></ElUpload
        >
        <ElTag
          v-for="(id, i) in form.attachmentIds"
          :key="id"
          :closable="!busy && !uploading"
          :disable-transitions="true"
          @close="form.attachmentIds.splice(i, 1)"
          >图片 {{ i + 1 }} · {{ id.slice(0, 8) }}</ElTag
        >
      </template>
      <ElFormItem v-if="['BLOCK', 'ASSIGN', 'TERMINATE', 'VERIFY'].includes(action)" label="原因" required
        ><ElInput type="textarea" v-model="form.reason" maxlength="240"
      /></ElFormItem>
    </ElForm>
    <template #footer>
      <div class="mz-form-actions">
        <ElButton size="large" :disabled="busy || uploading" @click="visible = false">取消</ElButton>
        <ElButton size="large" type="primary" :loading="busy" :disabled="uploading" @click="submit">确认提交</ElButton>
      </div>
    </template>
  </MzDialog>
</template>
<style scoped>
.tasks { min-width: 0; }
h2 { font-size: 16px; line-height: 22px; font-weight: 500; color: var(--mz-heading); margin: 16px 0 8px; }
.line { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 16px; }
.line .el-button + .el-button { margin-left: 0; }
p { margin: 4px 0; line-height: 21px; font-size: 14px; color: var(--mz-text); overflow-wrap: anywhere; }
strong { font-weight: 500; }
article { padding: 16px 0; border-top: 1px solid var(--mz-row-line); }
.compact { display: none; }
@media (max-width: 760px) { .compact { display: block; color: var(--mz-muted); } .line .el-button { min-height: 44px; } }
</style>
