<script setup lang="ts">
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, onMounted, ref } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElSelect,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
export type Release = {
  revisionId: string
  revisionVersion: number
  sourceId: string
  sourceVersion: number
  activeBuildId: string | null
  activeEmbeddingId: string | null
  candidateEmbeddingId: string | null
  candidateId: string | null
  historical: boolean
  status: string
  reviewer: string
  reviewReason: string
  chunks?: unknown[]
}
type Model = {
  id: string
  title: string
  revision: number
  purpose: string
  permittedScope: string
  enabled: boolean
  configured: boolean
}
type Event = { action: string; actor: string; reason: string; revision: number; createdAt: string }
type Match = { ordinal: number; body: string; title?: string; revision?: number }
const props = defineProps<{ job: Release }>(),
  emit = defineEmits<{ changed: [] }>()
const s = useSession(),
  base = s.base,
  rev = base + '/revisions/' + props.job.revisionId,
  source = base + '/sources/' + props.job.sourceId
const people = ref<{ id: string; login: string }[]>([]),
  models = ref<Model[]>([]),
  events = ref<Event[]>([]),
  results = ref<Match[]>([])
const reviewer = ref(''),
  model = ref('keyword'),
  hours = ref(48),
  query = ref(''),
  expected = ref(1),
  reason = ref(''),
  whole = ref(false),
  busy = ref(false),
  error = ref(''),
  summary = ref('')
const assignable = computed(() =>
  ['PENDING_REVIEW', 'IN_REVIEW', 'RETURNED', 'ARCHIVED'].includes(props.job.status),
)
const published = computed(() => props.job.status === 'PUBLISHED')
function profile(id: string | null) {
  if (!id) return '仅关键词'
  const found = models.value.find((m) => m.id === id)
  return found
    ? found.title +
        ' V' +
        found.revision +
        ' · ' +
        (found.permittedScope === 'CLINICAL'
          ? '病例'
          : found.permittedScope === 'PUBLIC'
            ? '公共'
            : '猪场')
    : '不可用的模型版本'
}
const approved = computed(() => props.job.status === 'APPROVED')
const labels: Record<string, string> = {
  REINDEX: '切换索引',
  PUBLISH: '发布',
  ROLLBACK: '回退',
  WITHDRAW: '撤回',
  WITHDRAW_SOURCE: '撤回整个来源',
}
async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (e) {
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
async function history() {
  events.value = await s.api(source + '/history')
}
onMounted(() =>
  run(async () => {
    await history()
    if (assignable.value) people.value = await s.api(rev + '/reviewers')
    if (approved.value || published.value) {
      models.value = (await s.api<Model[]>(base + '/model-profiles')).filter(
        (m) =>
          m.purpose === 'EMBEDDING' &&
          (s.platform
            ? m.permittedScope === 'PUBLIC'
            : ['FARM', 'CLINICAL'].includes(m.permittedScope)) &&
          (!s.platform || (m.enabled && m.configured)),
      )
      const selected = props.job.candidateId
        ? props.job.candidateEmbeddingId
        : props.job.activeEmbeddingId
      if (selected && models.value.some((m) => m.id === selected)) model.value = selected
    }
  }),
)
function assign() {
  run(async () => {
    await s.api(
      rev + '/review-assignments',
      'POST',
      {
        reviewerId: reviewer.value,
        expiresAt: new Date(Date.now() + hours.value * 3600000).toISOString(),
      },
      props.job.revisionVersion,
    )
    ElMessage.success('已指派复核任务')
    emit('changed')
  })
}
function test(candidate: boolean) {
  run(async () => {
    results.value = []
    summary.value = ''
    const path = base + '/retrieval-tests'
    if (candidate) {
      const r = await s.api<{ generation: number; passed: boolean; matches: string }>(
        path,
        'POST',
        {
          revisionId: props.job.revisionId,
          query: query.value,
          expectedOrdinal: expected.value - 1,
          embeddingProfileId: model.value === 'keyword' ? null : model.value,
        },
        props.job.revisionVersion,
      )
      results.value = JSON.parse(r.matches)
      summary.value =
        '候选构建 ' + r.generation + (r.passed ? ' · 抽检通过' : ' · 未命中指定分块，不能发布')
      emit('changed')
    } else {
      results.value = await s.api(path, 'POST', { query: query.value })
      summary.value = '当前空间已发布版本 · 命中 ' + results.value.length + ' 条'
    }
  })
}
function change(action: string) {
  run(async () => {
    const j = props.job
    if (
      !(await MzMessageBox.confirm(
        (action === 'reindex'
          ? '切换至' + profile(j.candidateEmbeddingId) + '，'
          : whole.value
            ? '撤回此来源所有版本'
            : labels[action.toUpperCase()] + '此版本') + '将影响线上检索，确认继续？',
        '确认变更',
        { type: 'warning' },
      ).then(
        () => true,
        () => false,
      ))
    )
      return
    await s.api(
      source + '/' + action,
      'POST',
      {
        revisionId: j.revisionId,
        buildId: j.candidateId,
        expectedActiveBuildId: j.activeBuildId,
        wholeSource: action === 'withdraw' && whole.value,
        reason: reason.value,
      },
      j.sourceVersion,
    )
    reason.value = summary.value = ''
    results.value = []
    await history()
    ElMessage.success('已更新发布状态')
    emit('changed')
  })
}
</script>
<template>
  <ElAlert v-if="error" type="error" :title="error" />
  <p v-if="job.reviewer">复核人 {{ job.reviewer }} · {{ job.reviewReason || '等待意见' }}</p>
  <ElForm label-position="top">
    <template v-if="assignable">
      <ElFormItem label="专业复核人"
        ><ElSelect v-model="reviewer" filterable no-data-text="暂无符合条件的其他兽医"
          ><ElOption v-for="p in people" :key="p.id" :label="p.login" :value="p.id" /></ElSelect
      ></ElFormItem>
      <ElFormItem label="有效期（小时）"
        ><ElInputNumber v-model="hours" :min="1" :max="720" :precision="0"
      /></ElFormItem>
      <ElButton type="primary" :disabled="busy || !reviewer" @click="assign">{{
        job.status === 'IN_REVIEW' ? '重新指派' : '指派复核'
      }}</ElButton>
    </template>
    <h3>检索抽检</h3>
    <ElFormItem label="检索词"><ElInput v-model.trim="query" maxlength="240" /></ElFormItem>
    <template v-if="approved || published">
      <ElAlert
        v-if="published"
        type="info"
        :closable="false"
        :title="'线上索引 · ' + profile(job.activeEmbeddingId)"
        description="抽检期间沿用线上索引。切换后仅匹配新模型版本的查询可使用向量检索，其他查询仍可使用关键词。"
      />
      <ElFormItem label="候选构建方式"
        ><ElSelect v-model="model"
          ><ElOption label="仅关键词" value="keyword" /><ElOption
            v-for="m in models"
            :key="m.id"
            :value="m.id"
            :label="'关键词 + ' + profile(m.id)" /></ElSelect
      ></ElFormItem>
      <ElFormItem label="应命中的分块序号（从 1 开始）"
        ><ElInputNumber v-model="expected" :precision="0" :min="1" :max="job.chunks?.length || 1"
      /></ElFormItem>
      <ElButton type="primary" :disabled="busy || !query" @click="test(true)">抽检候选版本</ElButton>
    </template>
    <ElButton :disabled="busy || !query" @click="test(false)">查询线上版本</ElButton>
    <p>{{ summary }}</p>
    <p v-for="(r, i) in results" :key="i">
      {{ r.title }} {{ r.revision ? 'V' + r.revision : '' }} · 分块 {{ r.ordinal + 1 }} · {{ r.body }}
    </p>
    <template v-if="approved || ['ARCHIVED', 'PUBLISHED'].includes(job.status)">
      <p v-if="job.candidateId">已通过抽检 · {{ profile(job.candidateEmbeddingId) }}</p>
      <ElFormItem label="变更原因"><ElInput v-model.trim="reason" maxlength="240" /></ElFormItem>
      <ElButton
        v-if="approved"
        type="primary"
        :disabled="busy || !reason || !job.candidateId"
        @click="change(job.historical ? 'rollback' : 'publish')"
        >{{ job.historical ? '回退至此版本' : '发布此版本' }}</ElButton
      >
      <template v-else>
        <ElButton
          v-if="published"
          type="primary"
          :disabled="busy || !reason || !job.candidateId || whole"
          @click="change('reindex')"
          >切换索引</ElButton
        >
        <div class="withdraw">
          <ElCheckbox v-model="whole">包含该来源所有版本</ElCheckbox
          ><ElButton type="danger" :disabled="busy || !reason" @click="change('withdraw')">撤回</ElButton>
        </div></template
      >
    </template>
  </ElForm>
  <h3>来源变更记录</h3>
  <p v-if="!events.length">暂无变更</p>
  <p v-for="(e, i) in events" :key="i">
    {{ time(e.createdAt) }} · {{ e.actor }} · {{ labels[e.action] }} V{{ e.revision }} · {{ e.reason }}
  </p>
</template>
<style scoped>
h3 {
  margin: 18px 0 10px;
}
.el-alert,
p:not(:empty) {
  margin: 10px 0;
}
.withdraw {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  border-top: 1px solid var(--el-border-color-lighter);
  padding-top: 14px;
  margin-top: 16px;
}

p {
  font-size: 14px;
  color: #48635c;
  overflow-wrap: anywhere;
  line-height: 1.7;
}
</style>
