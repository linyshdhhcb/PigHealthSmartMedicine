<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ClipboardListIcon, HistoryIcon, UserIcon } from '@hugeicons/core-free-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElDatePicker,
  ElDescriptions,
  ElDescriptionsItem,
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
const compact = useCompactTable()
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
        <ElButton :icon="actionIcon.refresh" :loading="loading" @click="load()">刷新</ElButton>
      </div>
      <ElAlert v-if="error" type="error" :title="error" />
      <ElTable :key="String(compact)" :data="shown" row-key="id" :row-class-name="rowFeedback.rowClass" :aria-busy="loading">
        <template #empty>
          <ElSkeleton v-if="loading" class="mz-table-skeleton" :count="3" :rows="3" role="status" aria-label="正在加载处置任务" />
          <template v-else>{{ error ? '请刷新重试' : '暂无符合条件的处置任务' }}</template>
        </template>
        <ElTableColumn label="病例与对象" min-width="164"
          ><template #default="{ row }"
            ><strong>{{ row.caseNo }} · V{{ row.revision }} · 任务 {{ row.ordinal }}</strong>
            <p>{{ row.house }} / {{ row.pen }} · <span class="batch">{{ row.batch }}</span></p>
            <div v-if="compact" class="compact">
              <ElTag :type="row.status === 'BLOCKED' ? 'danger' : 'primary'">{{ state(row as Task) }}</ElTag>
              <span>{{ row.assignee || '待分派' }}</span>
              <time>截止 {{ time(row.dueAt) }}</time>
            </div></template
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
        <ElTableColumn label="操作" width="84" fixed="right"
          ><template #default="{ row }"
            ><ElButton :icon="actionIcon.view" link type="primary" :disabled="loading" @click="load(row.id)"
              >查看</ElButton
            ></template
          ></ElTableColumn
        >
      </ElTable></ElCard
    >
  </section>
  <MzDrawer v-model="drawer" title="处置任务详情" size="min(540px,94vw)" destroy-on-close>
    <div v-if="detail" class="mz-detail-stack">
      <section class="mz-detail-block">
        <h2 class="mz-section-title">
          <HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />
          {{ detail.caseNo }} · V{{ detail.revision }} · 任务 {{ detail.ordinal }}
          <ElTag :type="detail.status === 'BLOCKED' ? 'danger' : 'primary'">{{ state(detail) }}</ElTag>
        </h2>
        <ElAlert
          v-if="!detail.validPosition"
          type="warning"
          title="原位置存栏已变化，请联系兽医核对，勿按旧版继续执行。"
          :closable="false"
        />
        <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
          <ElDescriptionsItem label="处置位置">{{ detail.house }} / {{ detail.pen }}</ElDescriptionsItem>
          <ElDescriptionsItem label="批次">{{ detail.batch }}</ElDescriptionsItem>
          <ElDescriptionsItem label="执行人">{{ detail.assignee || '待分派' }}</ElDescriptionsItem>
          <ElDescriptionsItem label="截止时间">{{ time(detail.dueAt) }}</ElDescriptionsItem>
        </ElDescriptions>
        <div v-if="detail.content || detail.feedbackRequired" class="instructions">
          <p v-if="detail.content"><strong>工作内容</strong>{{ detail.content }}</p>
          <p v-if="detail.feedbackRequired"><strong>反馈项</strong>{{ detail.feedbackRequired }}</p>
        </div>
        <div v-if="actions.length" class="mz-action-group">
          <ElButton :icon="actionIcon.byLabel(states[k])"
            v-for="(k, index) in actions"
            :key="k"
            :type="['BLOCK', 'TERMINATE'].includes(k) ? 'warning' : index === 0 ? 'primary' : 'default'"
            :plain="['BLOCK', 'TERMINATE'].includes(k)"
            @click="show(k)"
          >{{ states[k] }}</ElButton>
        </div>
      </section>
      <section class="mz-detail-block">
        <h2 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />执行记录</h2>
        <p v-if="!detail.records?.length" class="muted">暂无执行记录</p>
        <div v-else class="mz-record-stack">
          <article v-for="r in detail.records" :key="r.id" class="mz-detail-block">
            <div class="mz-action-group">
              <ElTag>{{ states[r.action] }}</ElTag>
              <span class="author"><HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />{{ r.author }}</span>
              <time class="muted">{{ time(r.occurredAt) }}</time>
              <ElTag v-if="r.verificationStatus === 'PENDING'" type="warning">待核实</ElTag>
              <ElButton :icon="actionIcon.verify"
                v-if="detail.vet && r.verificationStatus === 'PENDING'"
                link type="primary" @click="show('VERIFY', r.id)"
              >核实反馈</ElButton>
            </div>
            <div v-if="r.actualTarget || r.completedItems || r.result || r.verification" class="instructions">
              <p v-if="r.actualTarget"><strong>实际对象</strong>{{ r.actualTarget }}</p>
              <p v-if="r.completedItems"><strong>完成项</strong>{{ r.completedItems }}</p>
              <p v-if="r.result"><strong>结果</strong>{{ r.result }}</p>
              <p v-if="r.verification"><strong>已核实</strong>{{ r.verification }}</p>
            </div>
            <div v-if="detail.files?.some(f => f.recordId === r.id)" class="mz-action-group">
              <template v-for="f in detail.files?.filter(f => f.recordId === r.id)" :key="f.id">
                <ElImage
                  v-if="photos[f.id]"
                  style="width: 96px; height: 96px"
                  :src="photos[f.id]"
                  :preview-src-list="[photos[f.id]!]"
                  preview-teleported
                />
                <ElButton :icon="actionIcon.image" v-else link type="primary" @click="photo(f.id)">查看图片</ElButton>
              </template>
            </div>
          </article>
        </div>
      </section>
    </div>
  </MzDrawer>
  <MzDialog
    v-model="visible"
    :title="states[action]"
    width="min(480px,94vw)"
    append-to-body
    :close-on-click-modal="false"
    :show-close="!busy && !uploading"
    :close-on-press-escape="!busy && !uploading"
  >
    <ElDescriptions v-if="detail" class="mz-facts mb-4" border :column="1" label-width="96px">
      <ElDescriptionsItem label="病例编号">{{ detail.caseNo }}</ElDescriptionsItem>
      <ElDescriptionsItem label="栏位">{{ detail.pen }}</ElDescriptionsItem>
      <ElDescriptionsItem label="批次">{{ detail.batch }}</ElDescriptionsItem>
    </ElDescriptions>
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
          ><ElButton :icon="actionIcon.uploadImage" :loading="uploading"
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
        <ElButton :icon="actionIcon.cancel" size="large" :disabled="busy || uploading" @click="visible = false">取消</ElButton>
        <ElButton :icon="actionIcon.check" size="large" type="primary" :loading="busy" :disabled="uploading" @click="submit">确认提交</ElButton>
      </div>
    </template>
  </MzDialog>
</template>
<style scoped>
.tasks { min-width: 0; }
.tasks .el-table p { margin: 4px 0 0; }
.instructions { display: grid; gap: var(--mz-action-gap); }
.instructions p { display: grid; grid-template-columns: 72px minmax(0, 1fr); white-space: pre-wrap; overflow-wrap: anywhere; }
strong { font-weight: 600; color: var(--mz-heading); }
.author { display: inline-flex; align-items: center; gap: 4px; overflow-wrap: anywhere; }
.muted, .author svg { color: var(--mz-muted); }
.batch { display: inline-block; max-width: 100%; overflow-wrap: anywhere; }
.compact { display: flex; align-items: center; flex-wrap: wrap; gap: 6px var(--mz-action-gap); margin-top: 8px; color: var(--mz-muted); }
.compact time { flex-basis: 100%; }
</style>
