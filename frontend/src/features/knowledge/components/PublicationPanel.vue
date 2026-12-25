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
  ElStep,
  ElSteps,
  ElTag,
  ElTimeline,
  ElTimelineItem,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
import { stageLabel } from './ingestion-detail'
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
  summary = ref(''),
  summaryType = ref<'success'|'warning'|'info'>('info')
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
const workflowActive = computed(()=>published.value?3:approved.value?(props.job.candidateId?2:1):0)
const releaseActions = computed(()=>approved.value || ['ARCHIVED','PUBLISHED'].includes(props.job.status))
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
      summaryType.value = r.passed ? 'success' : 'warning'
      summary.value =
        '候选构建 ' + r.generation + (r.passed ? ' · 抽检通过' : ' · 未命中指定分块，不能发布')
      emit('changed')
    } else {
      results.value = await s.api(path, 'POST', { query: query.value })
      summaryType.value = 'info'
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
  <div class="publication-workspace">
    <div class="publication-heading">
      <div><h3>复核与发布流程</h3><p>质量核验、候选抽检与正式发布各自独立。</p></div>
      <ElTag :type="published?'success':job.status==='RETURNED'?'danger':'warning'" effect="light">{{stageLabel(job.status)}}</ElTag>
    </div>
    <ElSteps :active="workflowActive" finish-status="success" align-center class="publication-steps">
      <ElStep title="专业复核"/>
      <ElStep title="候选抽检"/>
      <ElStep title="发布与变更"/>
    </ElSteps>
    <ElAlert v-if="error" type="error" :title="error" :closable="false" show-icon/>

    <section class="publication-section">
      <header class="section-header"><div><h3>专业复核</h3><p>由符合条件的独立兽医核对原件、质量报告和分块。</p></div>
        <ElTag v-if="job.status==='IN_REVIEW'" type="warning" effect="plain">复核中</ElTag>
      </header>
      <div v-if="job.reviewer" class="review-record">
        <div><span>复核人</span><strong>{{job.reviewer}}</strong></div>
        <div><span>复核意见</span><p>{{job.reviewReason||'等待意见'}}</p></div>
      </div>
      <ElForm v-if="assignable" label-position="top" class="publication-form">
        <div class="form-grid">
          <ElFormItem label="专业复核人">
            <ElSelect v-model="reviewer" filterable :loading="busy" placeholder="请选择独立复核人" no-data-text="暂无符合条件的其他兽医">
              <ElOption v-for="p in people" :key="p.id" :label="p.login" :value="p.id"/>
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="有效期（小时）">
            <ElInputNumber v-model="hours" :min="1" :max="720" :precision="0"/>
          </ElFormItem>
        </div>
        <p v-if="!busy&&!people.length" class="section-note">暂无符合条件的其他兽医，请在权限及人员配置中核对。提交人和指派人不能作为同一资料的独立复核人。</p>
        <div class="action-row"><ElButton type="primary" :disabled="busy||!reviewer" @click="assign">{{job.status==='IN_REVIEW'?'重新指派':'指派复核'}}</ElButton></div>
      </ElForm>
      <p v-else-if="!job.reviewer" class="section-note">当前状态不提供重新指派操作。</p>
    </section>

    <section class="publication-section">
      <header class="section-header"><div><h3>检索抽检</h3><p>通过指定分块核验检索结果，避免错误内容上线。</p></div>
        <ElTag v-if="job.candidateId" type="success" effect="plain">候选已通过抽检</ElTag>
      </header>
      <ElAlert v-if="!approved&&!published" type="info" :closable="false"
        title="专业复核通过后方可抽检候选版本" description="当前仍可以查询本空间已发布版本。"/>
      <ElAlert v-if="published" type="info" :closable="false" :title="'线上索引 · '+profile(job.activeEmbeddingId)"
        description="抽检期间沿用线上索引。切换后仅匹配新模型版本的查询可使用向量检索，其他查询仍可使用关键词。"/>
      <ElForm label-position="top" class="publication-form">
        <ElFormItem label="检索词"><ElInput v-model.trim="query" maxlength="240" placeholder="输入用于核验的检索关键词"/></ElFormItem>
        <div v-if="approved||published" class="form-grid">
          <ElFormItem label="候选构建方式">
            <ElSelect v-model="model"><ElOption label="仅关键词" value="keyword"/>
              <ElOption v-for="m in models" :key="m.id" :value="m.id" :label="'关键词 + '+profile(m.id)"/>
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="应命中的分块序号（从 1 开始）">
            <ElInputNumber v-model="expected" :precision="0" :min="1" :max="job.chunks?.length||1"/>
          </ElFormItem>
        </div>
        <div class="action-row">
          <ElButton v-if="approved||published" type="primary" :disabled="busy||!query" @click="test(true)">抽检候选版本</ElButton>
          <ElButton :disabled="busy||!query" @click="test(false)">查询线上版本</ElButton>
        </div>
      </ElForm>
      <ElAlert v-if="summary" :title="summary" :type="summaryType" :closable="false" show-icon class="result-summary"/>
      <div v-if="results.length" class="retrieval-results">
        <article v-for="(r,i) in results" :key="i" class="retrieval-row">
          <div><strong>{{r.title||'检索结果'}}</strong><ElTag effect="plain">分块 {{r.ordinal+1}}</ElTag><span v-if="r.revision">V{{r.revision}}</span></div>
          <p>{{r.body}}</p>
        </article>
      </div>
    </section>

    <section class="publication-section">
      <header class="section-header"><div><h3>发布与变更</h3><p>发布、撤回和索引切换均影响线上检索，需明确变更原因。</p></div></header>
      <ElAlert v-if="!releaseActions" type="info" :closable="false" title="当前尚未到达发布或变更阶段"/>
      <template v-else>
        <div v-if="job.candidateId" class="candidate-record"><ElTag type="success" effect="plain">已通过抽检</ElTag><span>{{profile(job.candidateEmbeddingId)}}</span></div>
        <ElForm label-position="top" class="publication-form">
          <ElFormItem label="变更原因"><ElInput v-model.trim="reason" maxlength="240" placeholder="记录发布、切换或撤回的依据"/></ElFormItem>
          <div class="action-row">
            <ElButton v-if="approved" type="primary" :disabled="busy||!reason||!job.candidateId" @click="change(job.historical?'rollback':'publish')">{{job.historical?'回退至此版本':'发布此版本'}}</ElButton>
            <ElButton v-if="published" type="primary" :disabled="busy||!reason||!job.candidateId||whole" @click="change('reindex')">切换索引</ElButton>
          </div>
          <div v-if="!approved" class="withdraw">
            <ElCheckbox v-model="whole">包含该来源所有版本</ElCheckbox>
            <ElButton type="danger" plain :disabled="busy||!reason" @click="change('withdraw')">撤回</ElButton>
          </div>
        </ElForm>
      </template>
    </section>

    <section class="publication-section">
      <header class="section-header"><div><h3>来源变更记录</h3><p>追踪该资料的发布、切换、回退及撤回。</p></div><span class="section-note">{{events.length}} 条</span></header>
      <p v-if="!events.length" class="empty-record">暂无变更记录</p>
      <ElTimeline v-else class="event-timeline">
        <ElTimelineItem v-for="(e,i) in events" :key="i" :timestamp="time(e.createdAt)" :type="e.action.includes('WITHDRAW')?'warning':'primary'" hollow>
          <div class="event-title"><strong>{{labels[e.action]||e.action}} V{{e.revision}}</strong><span>{{e.actor}}</span></div>
          <p>{{e.reason||'未填写原因'}}</p>
        </ElTimelineItem>
      </ElTimeline>
    </section>
  </div>
</template>
<style scoped>
.publication-workspace{color:var(--mz-text);font-size:14px;line-height:1.55;min-width:0}
.publication-workspace h3,.publication-workspace strong{color:var(--mz-heading);font-weight:600;margin:0}
.publication-workspace h3{font-size:16px;line-height:24px}
.publication-workspace p{margin:0;overflow-wrap:anywhere}
.publication-heading,.section-header{display:flex;justify-content:space-between;align-items:flex-start;gap:12px;flex-wrap:wrap}
.publication-heading p,.section-header p{margin-top:4px;color:var(--mz-muted);font-size:13px}
.publication-steps{padding:16px 10px 13px;margin:14px 0 20px;background:var(--mz-page);border:1px solid var(--mz-row-line);border-radius:10px}
.publication-steps :deep(.el-step__title){font-size:13px;font-weight:500}
.publication-steps :deep(.el-step__title.is-wait){color:var(--mz-muted)}
.publication-workspace :deep(.el-tag--warning){--el-tag-text-color:var(--mz-attention)}
.publication-section{margin-top:22px;padding-top:16px;border-top:1px solid var(--mz-row-line)}
.section-header{margin-bottom:12px}
.publication-form{margin-top:14px}
.publication-form :deep(.el-form-item){margin-bottom:14px}
.publication-form :deep(.el-form-item__label){font-weight:500;color:var(--mz-heading)}
.publication-form :deep(.el-select),.publication-form :deep(.el-input-number){width:100%}
.form-grid{display:grid;grid-template-columns:minmax(0,1fr) minmax(140px,.55fr);gap:14px}
.action-row{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
.action-row .el-button,.withdraw .el-button{margin:0;min-height:36px}
.section-note{font-size:13px;color:var(--mz-muted)}
.publication-form>.section-note{margin:0 0 10px}
.review-record{display:grid;grid-template-columns:minmax(110px,.4fr) minmax(0,1fr);gap:12px;padding:12px 14px;background:var(--mz-page);border-radius:8px}
.review-record span{display:block;color:var(--mz-muted);font-size:13px;margin-bottom:4px}
.review-record strong,.review-record p{overflow-wrap:anywhere}
.result-summary{margin-top:12px}
.retrieval-results{margin-top:12px;border-top:1px solid var(--mz-row-line)}
.retrieval-row{padding:12px 0;border-bottom:1px solid var(--mz-row-line)}
.retrieval-row>div,.event-title,.candidate-record{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
.retrieval-row p{margin-top:7px;white-space:pre-wrap}
.retrieval-row span,.event-title span{color:var(--mz-muted);font-size:13px}
.candidate-record{margin-bottom:10px}
.withdraw{display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:10px;margin-top:16px;padding:13px 0;border-top:1px solid var(--mz-row-line)}
.empty-record{padding:14px;background:var(--mz-page);border-radius:8px;color:var(--mz-muted);font-size:13px;text-align:center}
.event-timeline{margin-top:14px;padding-left:5px}
.event-timeline p{margin-top:4px}
@media(max-width:600px){
 .form-grid{grid-template-columns:minmax(0,1fr);gap:0}
 .action-row .el-button,.withdraw .el-button{min-height:44px}
 .publication-steps{padding-inline:3px}
 .review-record{grid-template-columns:minmax(0,1fr)}
}
</style>
