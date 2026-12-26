<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { BookOpen01Icon, CheckListIcon, DashboardSpeed01Icon, InformationCircleIcon, Search01Icon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, ref } from 'vue'
import {
  ElButton,
  ElCheckbox,
  ElInput,
  ElSelect,
  ElOption,
  ElAlert,
  ElCollapse,
  ElCollapseItem,
  ElTag,
  ElDescriptions,
  ElDescriptionsItem,
  ElEmpty,
  ElTable,
  ElTableColumn,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
type Label = {
  id: string
  profileId: string
  model: string
  modelVersion: number
  title: string
  revision: number
  ordinal: number
  excerpt: string
}
type Run = { id: string; createdAt: string; active: boolean }
type Source = { title: string; revision: number; ordinal: number; chunkId: string; ranges: string }
type Metric = {
  matched?: number
  recallAt5?: number
  reciprocalRank?: number
  rank: number
  micros: number
  hits: { body: string; sources: Source[] }[]
}
const allMethods = ['BM25', 'VECTOR', 'RRF', 'RERANK'] as const
type Method = (typeof allMethods)[number]
const names = { BM25: '关键词', VECTOR: '向量', RRF: '混合', RERANK: '混合后重排' }
type Application = { commit: string; dirty: string }
type Question = {
  baseline?: Record<Method, { rank: number; recallAt5: number; reciprocalRank: number }>
  candidateGroups?: string[][]
  query: string
  expected: string
  expectedIds?: string[]
} & Record<Method, Metric>
type Detail = {
  report: {
    profile: { code: string; revision: number; modelRevision: string }
    reranker?: { id?: string; code: string; revision: number; modelRevision: string }
    application?: Application
    baseline?: {
      id?: string
      application?: Application
      reranker?: { id?: string; code: string; revision: number; modelRevision: string }
    }
    settings: string
    questions: Question[]
  }
  samples: { question: number; method: string; rank: number; chunkId: string; supported: boolean }[]
}
const s = useSession(),
  url = s.base + '/retrieval-experiments'
const open = ref(false),
  busy = ref(false),
  error = ref(''),
  options = ref<Label[]>([]),
  runs = ref<Run[]>([]),
  profile = ref(''),
  id = ref(''),
  data = ref<Detail>(),
  synthetic = ref(false)
type Profile = {
  id: string
  title: string
  purpose: string
  revision: number
  modelRevision: string
  permittedScope: string
  enabled: boolean
  configured: boolean
}
function rankLabel(p: Profile) {
  return [p.title + ' v' + p.revision, p.modelRevision, p.id.slice(0, 8)].filter(Boolean).join(' · ')
}
const rerank = ref(''),
  rerankers = ref<Profile[]>([])
const alternative = ref('')
const alternatives = computed(() =>
  rerankers.value.filter((x) => x.id !== data.value?.report.reranker?.id),
)
const comparable = computed(
  () => questions.value.length > 0 && questions.value.every((q) => q.candidateGroups?.length),
)
const methods = computed(() =>
  allMethods.filter((m) => m !== 'RERANK' || data.value?.report.reranker?.id),
)
const blank = () => ({ query: '', chunkIds: [] as string[] })
const labels = ref([blank()])
const profiles = computed(() => Array.from(new Map(options.value.map((o) => [o.profileId, o])).values()))
const choices = computed(() => options.value.filter((o) => o.profileId === profile.value))
const questions = computed(() => data.value?.report.questions ?? [])
function targets(q: Question) {
  return q.expectedIds ?? [q.expected]
}
function matched(q: Question, m: Method) {
  return q[m].matched ?? Number(q[m].rank > 0)
}
function revision(info?: Application) {
  if (!info?.commit || info.commit === 'unknown') return '未记录提交号'
  return (
    info.commit.slice(0, 12) +
    (info.dirty === 'true'
      ? '（构建时含未提交改动）'
      : info.dirty === 'false'
        ? ''
        : '（工作区状态未知）')
  )
}
function difference(m: Method) {
  const q = questions.value
  if (!q.length || !q.every((x) => x.baseline?.[m])) return ''
  const delta = (key: 'recallAt5' | 'reciprocalRank', scale: number, digits: number) => {
    const n = (q.reduce((sum, x) => sum + (x[m][key] ?? 0) - x.baseline![m][key], 0) * scale) / q.length
    return (n > 0 ? '+' : '') + n.toFixed(digits)
  }
  return (
    '较基线 · 召回率 ' + delta('recallAt5', 100, 1) + ' 个百分点 · MRR ' + delta('reciprocalRank', 1, 3)
  )
}
function repeat(compare = false) {
  const target = compare ? alternatives.value.find((x) => x.id === alternative.value) : undefined
  if (compare && (!target || !comparable.value)) return
  guard(async () => {
    const source = id.value
    const note = target
      ? `问题仍发送到原嵌入服务。问题与最多 12 条候选原文将发送到「${rankLabel(target)}」。`
      : data.value?.report.reranker?.id
        ? '问题将发送到嵌入服务，问题与候选原文会发送到重排服务。'
        : '问题将发送到嵌入服务。'
    if (
      !(await MzMessageBox.confirm(
        note + '请确认原题均为合成问题，且允许再次发送。',
        target ? '更换重排模型对照' : '按原配置复跑',
        {
          confirmButtonText: target ? '确认对照' : '确认复跑',
          cancelButtonText: '取消',
        },
      ).then(
        () => true,
        () => false,
      ))
    )
      return
    id.value = await s.api<string>(url + '/' + source + '/repeat', 'POST', {
      synthetic: true,
      compareRerankProfileId: target?.id,
    })
    runs.value = await s.api<Run[]>(url)
    await read()
  })
}
function summary(m: Method) {
  const q = questions.value
  const hits = q.filter((x) => x[m].rank > 0).length
  const ms = q.reduce((sum, x) => sum + x[m].micros, 0) / 1000 / q.length
  const recall = q.reduce((total, x) => total + (x[m].recallAt5 ?? Number(x[m].rank > 0)), 0) / q.length
  const mrr =
    q.reduce((total, x) => total + (x[m].reciprocalRank ?? (x[m].rank ? 1 / x[m].rank : 0)), 0) / q.length
  return {
    method: names[m],
    recall: (100 * recall).toFixed(1) + '%',
    mrr: mrr.toFixed(3),
    hits: hits + '/' + q.length,
    latency: ms.toFixed(2) + ' ms',
    difference: difference(m),
  }
}
const scores = computed(() => questions.value.length ? methods.value.map(summary) : [])
async function guard(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await fn()
  } catch (e) {
    data.value = undefined
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
function start() {
  open.value = true
  rerank.value = ''
  synthetic.value = false
  rerankers.value = []
  data.value = undefined
  id.value = ''
  guard(async () => {
    runs.value = await s.api<Run[]>(url)
    rerankers.value = (await s.api<Profile[]>(s.base + '/model-profiles')).filter(
      (p) =>
        p.purpose === 'RERANK' &&
        (s.platform
          ? p.permittedScope === 'PUBLIC' && p.enabled && p.configured
          : p.permittedScope === 'FARM'),
    )
    options.value = await s.api<Label[]>(url + '/labels')
    if (!profiles.value.some((p) => p.profileId === profile.value)) {
      profile.value = profiles.value[0]?.profileId ?? ''
      labels.value = [blank()]
    }
  })
}
async function read() {
  alternative.value = ''
  data.value = await s.api<Detail>(url + '/' + id.value)
}
function run() {
  guard(async () => {
    id.value = await s.api<string>(url, 'POST', {
      profileId: profile.value,
      rerankProfileId: rerank.value || undefined,
      synthetic: synthetic.value,
      labels: labels.value.map(({ query, chunkIds }) => ({
        query,
        chunkId: chunkIds[0],
        additionalChunkIds: chunkIds.slice(1),
      })),
    })
    synthetic.value = false
    runs.value = await s.api<Run[]>(url)
    await read()
  })
}
function sample(question: number, method: Method, rank: number, chunkId: string) {
  return data.value?.samples.find(
    (x) => x.question === question && x.method === method && x.rank === rank && x.chunkId === chunkId,
  )
}
function record(question: number, method: Method, rank: number, chunkId: string, supported: boolean) {
  guard(async () => {
    await s.api(url + '/' + id.value + '/samples', 'POST', { question, method, rank, chunkId, supported })
    await read()
  })
}
</script>
<template>
  <ElButton :icon="actionIcon.search" @click="start">检索实验</ElButton>
  <MzDrawer v-model="open" title="检索实验" :title-icon="Search01Icon" size="min(860px,100%)" append-to-body destroy-on-close>
    <section class="experiment">
      <ElAlert v-if="error" :title="error" type="error" :closable="false" />
      <ElSelect
        v-model="id"
        clearable
        :disabled="busy"
        placeholder="新实验 · 或选择历史报告"
        aria-label="历史报告"
        @change="
          () => {
            data = undefined
            if (id) guard(read)
          }
        "
      >
        <ElOption
          v-for="r in runs"
          :key="r.id"
          :value="r.id"
          :disabled="!r.active"
          :label="time(r.createdAt) + ' · ' + r.id.slice(0, 8) + (r.active ? '' : ' · 来源已变更')"
        />
      </ElSelect>
      <template v-if="data">
        <ElButton :icon="actionIcon.add"
          @click="
            () => {
              id = ''
              data = undefined
            }
          "
          :disabled="busy"
          >新实验</ElButton
        >
        <ElButton :icon="actionIcon.retry" type="primary" :disabled="busy" @click="repeat()">按原配置复跑</ElButton>
        <template v-if="data.report.reranker?.id">
          <ElAlert
            v-if="!comparable"
            :closable="false"
            type="info"
            title="旧报告未记录重排候选。请先按原配置复跑，再用新报告更换模型对照。"
          />
          <template v-else-if="alternatives.length">
            <ElSelect
              v-model="alternative"
              clearable
              :disabled="busy"
              aria-label="对照重排模型"
              placeholder="选择其他重排版本"
            >
              <ElOption
                v-for="r in alternatives"
                :key="r.id"
                :label="rankLabel(r)"
                :value="r.id"
              />
            </ElSelect>
            <ElButton :icon="actionIcon.compare" :disabled="busy || !alternative" @click="repeat(true)">更换重排模型对照</ElButton>
          </template>
          <p v-else>暂无其他可用的同范围重排版本。</p>
        </template>
        <h3 class="mz-section-title"><HugeiconsIcon :icon="InformationCircleIcon" :size="18" aria-hidden="true" />实验配置</h3>
        <ElDescriptions class="mz-facts" border :column="1" label-width="98px">
          <ElDescriptionsItem label="应用版本">
            <span :title="data.report.application?.commit">{{ revision(data.report.application) }}</span>
          </ElDescriptionsItem>
          <ElDescriptionsItem v-if="data.report.baseline?.id" label="基线报告">
            {{ data.report.baseline.id }}
          </ElDescriptionsItem>
          <ElDescriptionsItem v-if="data.report.baseline?.id" label="基线版本">
            <span :title="data.report.baseline.application?.commit">{{ revision(data.report.baseline.application) }}</span>
          </ElDescriptionsItem>
          <ElDescriptionsItem label="嵌入模型">
            {{ data.report.profile.code }} v{{ data.report.profile.revision }} · {{ data.report.profile.modelRevision }}
          </ElDescriptionsItem>
          <ElDescriptionsItem label="检索配置">{{ data.report.settings }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="data.report.reranker?.id" label="重排">
            {{ data.report.reranker.code }} v{{ data.report.reranker.revision }} ·
            {{ data.report.reranker.modelRevision }}，计时含融合与重排请求。
          </ElDescriptionsItem>
          <ElDescriptionsItem v-if="data.report.baseline?.reranker?.id &&
            data.report.baseline.reranker.id !== data.report.reranker?.id" label="基线重排">
            {{ data.report.baseline.reranker.code }} v{{ data.report.baseline.reranker.revision }}
            · {{ data.report.baseline.reranker.modelRevision }}。已核对每题候选片段及顺序一致。
          </ElDescriptionsItem>
        </ElDescriptions>
        <h3 class="mz-section-title"><HugeiconsIcon :icon="DashboardSpeed01Icon" :size="18" aria-hidden="true" />检索效果对比</h3>
        <ElTable :data="scores" row-key="method" aria-label="检索效果对比" empty-text="暂无实验问题">
          <ElTableColumn prop="method" label="方式" fixed min-width="112" />
          <ElTableColumn prop="recall" label="Recall@5" align="right" min-width="106" />
          <ElTableColumn prop="mrr" label="MRR" align="right" min-width="84" />
          <ElTableColumn prop="hits" label="命中题数" align="right" min-width="100" />
          <ElTableColumn prop="latency" label="平均耗时" align="right" min-width="118" />
          <ElTableColumn v-if="scores.some(row => row.difference)" prop="difference" label="基线对比" min-width="184" />
        </ElTable>
        <p class="mz-detail-note">
          前 5 条命中至少一个标注片段即算该题命中。Recall@5 按题平均标注片段找回比例，MRR
          按题平均首次命中排名的倒数，未命中计零。向量计时含模型请求，混合仅计复用两路结果后的融合与排序。
        </p>
        <h3 class="mz-section-title"><HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />逐题核对</h3>
        <ElCollapse>
          <ElCollapseItem v-for="(q, i) in questions" :key="i" :name="i" :title="i + 1 + ' · ' + q.query">
            <p>标注 {{ targets(q).length }} 个片段 · {{ targets(q).join('、') }}</p>
            <section v-for="m in methods" :key="m">
              <strong
                >{{ names[m] }} · 找回 {{ matched(q, m) }}/{{ targets(q).length }} ·
                {{ q[m].rank ? '第 ' + q[m].rank + ' 位命中' : '未命中' }} ·
                {{ q[m].micros / 1000 }} ms</strong
              >
              <p v-if="q.baseline?.[m]">
                基线 · {{ q.baseline[m].rank ? '第 ' + q.baseline[m].rank + ' 位命中' : '未命中' }} ·
                召回率 {{ (100 * q.baseline[m].recallAt5).toFixed(1) }}%
              </p>
              <article v-for="(hit, j) in q[m].hits" :key="j">
                <p>{{ j + 1 }}. {{ hit.body }}</p>
                <div v-for="src in hit.sources" :key="src.chunkId">
                  <p>
                    {{ src.title }} v{{ src.revision }} · 片段 {{ src.ordinal + 1 }} · {{ src.ranges }}
                    {{ targets(q).includes(src.chunkId) ? '（标注）' : '' }}
                  </p>
                  <ElTag v-if="sample(i, m, j + 1, src.chunkId)" type="info">{{
                    sample(i, m, j + 1, src.chunkId)?.supported ? '支持' : '不支持'
                  }}</ElTag>
                  <template v-else
                    ><ElButton :icon="actionIcon.like" :disabled="busy" @click="record(i, m, j + 1, src.chunkId, true)"
                      >支持问题</ElButton
                    ><ElButton :icon="actionIcon.reject" :disabled="busy" @click="record(i, m, j + 1, src.chunkId, false)"
                      >不支持</ElButton
                    ></template
                  >
                </div>
              </article>
            </section>
          </ElCollapseItem>
        </ElCollapse>
      </template>
      <template v-else-if="profiles.length">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="BookOpen01Icon" :size="18" aria-hidden="true" />{{ s.platform ? '公共知识' : '本场私有知识' }} · 同模型已发布版本</h3>
        <ElSelect
          v-model="profile"
          :disabled="busy"
          aria-label="嵌入模型"
          @change="
            () => {
              labels = [blank()]
              synthetic = false
            }
          "
        >
          <ElOption
            v-for="p in profiles"
            :key="p.profileId"
            :label="p.model + ' v' + p.modelVersion"
            :value="p.profileId"
          />
        </ElSelect>
        <ElSelect
          v-if="rerankers.length"
          v-model="rerank"
          clearable
          :disabled="busy"
          aria-label="重排模型"
          placeholder="可选重排模型，默认不重排"
          @change="synthetic = false"
        >
          <ElOption
            v-for="r in rerankers"
            :key="r.id"
            :value="r.id"
            :label="'重排 · ' + rankLabel(r)"
          />
        </ElSelect>
        <ElAlert
          v-if="rerank"
          type="warning"
          :closable="false"
          title="问题与最多 12 条候选原文将发送到所选重排服务，请确认资料允许发送。"
        />
        <article v-for="(row, i) in labels" :key="i">
          <ElInput
            v-model.trim="row.query"
            maxlength="240"
            :disabled="busy"
            :placeholder="'合成问题 ' + (i + 1)"
            @input="synthetic = false"
          />
          <ElSelect
            v-model="row.chunkIds"
            multiple
            :multiple-limit="20"
            collapse-tags
            collapse-tags-tooltip
            @change="synthetic = false"
            :disabled="busy"
            filterable
            placeholder="选择应命中的片段（可多选）"
          >
            <ElOption
              v-for="o in choices"
              :key="o.id"
              :value="o.id"
              :label="o.title + ' v' + o.revision + ' #' + (o.ordinal + 1) + ' · ' + o.excerpt"
            />
          </ElSelect>
          <ElButton :icon="actionIcon.remove" v-if="labels.length > 1" text :disabled="busy" @click="labels.splice(i, 1)"
            >删除此题</ElButton
          >
        </article>
        <ElButton :icon="actionIcon.question"
          :disabled="busy || labels.length >= 8"
          @click="
            () => {
              labels.push(blank())
              synthetic = false
            }
          "
          >添加问题</ElButton
        >
        <p>仅填写合成问题。问题将发送至所选嵌入服务，实验记录保存在当前空间。</p>
        <ElCheckbox v-model="synthetic" :disabled="busy">已确认全部为合成问题</ElCheckbox>
        <ElButton :icon="actionIcon.compare"
          type="primary"
          :loading="busy"
          :disabled="!synthetic || labels.some((l) => !l.query || !l.chunkIds.length)"
          @click="run"
          >{{ rerank ? '运行四路比较' : '运行三路比较' }}</ElButton
        >
      </template>
      <ElEmpty v-else-if="!busy" description="请先用已启用的嵌入模型构建并发布资料" />
    </section>
  </MzDrawer>
</template>
<style scoped>
.experiment {
  overflow-wrap: anywhere;
  line-height: 1.6;
}
.experiment p {
  font-size: 14px;
  color: var(--el-text-color-regular);
}
.experiment article {
  padding: 14px;
  background: var(--el-fill-color-light);
  border-radius: var(--mz-radius);
  margin: 10px 0;
}
.experiment .el-select {
  margin: 8px 0;
}
.experiment .mz-section-title { margin: var(--mz-card-padding) 0 12px; }
.experiment .mz-detail-note { margin-block: 12px; }
.experiment .el-checkbox {
  margin-right: 16px;
}
</style>
