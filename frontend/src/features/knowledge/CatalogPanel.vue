<script setup lang="ts">
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { defineAsyncComponent, computed, onMounted, ref } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPagination,
  ElSelect,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { err, time } from '@/shared/utils/format'
const RichTextEditor = defineAsyncComponent(() => import('@/shared/components/rich-text/RichTextEditor.vue'))
type Kind = 'DISEASE' | 'MEDICINE'
type Evidence = {
  buildId: string
  chunkId: string
  sourceKey: string
  title: string
  revision: number
  ordinal: number
  body: string
  ranges: string | { pdfPage?: number; markdownStart: number; markdownEnd: number }[]
}
type Row = {
  id: string
  entryId: string
  kind: Kind
  code: string
  title: string
  aliases: string
  category: string
  summary: string
  cautions: string
  revision: number
  status: string
  valid: boolean
  rowVersion: number
  reviewReason: string
  reviewer: string
  expiresAt: string
  changeReason: string
  evidence: string
  editorSummary: string
  editorAliases: string
  editorCautions: string
}
const props = defineProps<{ target: string; review: boolean }>(),
  emit = defineEmits<{ changed: [] }>()
const s = useSession(),
  admin = s.platform && !props.review,
  base = s.base,
  entries = '/platform/catalog-entries'
const labels = { DISEASE: '疾病', MEDICINE: '兽药' }
const statuses: Record<string, string> = {
  IN_REVIEW: '待复核',
  APPROVED: '待发布',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
  RETURNED: '已退回',
  WITHDRAWN: '已撤回',
}
const kind = ref<Kind>('DISEASE'),
  query = ref(''),
  category = ref(''),
  page = ref(1),
  busy = ref(false),
  error = ref('')
const rows = ref<Row[]>([]),
  detail = ref<Row>(),
  visible = ref(false),
  reason = ref(''),
  editing = ref(false),
  prior = ref<Row>()
const reviewers = ref<{ id: string; login: string }[]>([]),
  search = ref(''),
  results = ref<Evidence[]>([]),
  selected = ref<Evidence[]>([])
function blank() {
  return {
    title: '',
    code: '',
    category: '',
    aliases: '',
    summary: '',
    cautions: '',
    reviewerId: '',
    hours: 48,
  }
}
const form = ref(blank())
const filtered = computed(() => rows.value.filter((r) => props.review || r.kind === kind.value))
const categories = computed(() => [...new Set(filtered.value.map((r) => r.category))])
const matches = computed(() =>
  filtered.value.filter(
    (r) =>
      (!category.value || r.category === category.value) &&
      [r.title, r.code, r.aliases, r.category]
        .join(' ')
        .toLowerCase()
        .includes(query.value.toLowerCase()),
  ),
)
const citations = computed<Evidence[]>(() => JSON.parse(detail.value?.evidence || '[]'))
function positions(item: Evidence) {
  const ranges: Exclude<Evidence['ranges'], string> =
    typeof item.ranges === 'string' ? JSON.parse(item.ranges) : item.ranges
  return ranges
    .map((x) => (x.pdfPage ? '第 ' + x.pdfPage + ' 页' : '正文 ' + x.markdownStart + '–' + x.markdownEnd))
    .join('、')
}
async function run(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await fn()
  } catch (e) {
    error.value = err(e)
    ElMessage.error(error.value)
  } finally {
    busy.value = false
  }
}
function path(k: Kind) {
  return base + (k === 'DISEASE' ? '/diseases' : '/medicines')
}
async function load() {
  page.value = 1
  if (props.review) rows.value = await s.api('/catalog-reviews')
  else if (admin) rows.value = await s.api(entries)
  else
    rows.value = (
      await Promise.all([s.api<Row[]>(path('DISEASE')), s.api<Row[]>(path('MEDICINE'))])
    ).flat()
}
async function open(r: Row) {
  detail.value = admin || props.review ? r : await s.api<Row>(path(r.kind) + '/' + r.id)
  visible.value = true
  reason.value = ''
}
onMounted(() =>
  run(async () => {
    await load()
    if (props.target) {
      const r = rows.value.find((x) => x.id === props.target)
      if (r) await open(r)
      else error.value = '任务已完成、过期或依据已失效。'
    }
  }),
)
function edit(row?: Row) {
  run(async () => {
    reviewers.value = await s.api('/platform/catalog-reviewers')
    prior.value = row
    form.value = row
      ? {
          ...blank(),
          title: row.title,
          code: row.code,
          category: row.category,
          aliases: row.editorAliases,
          summary: row.editorSummary,
          cautions: row.editorCautions,
        }
      : blank()
    selected.value = JSON.parse(row?.evidence || '[]')
    results.value = []
    search.value = ''
    visible.value = false
    editing.value = true
  })
}
function find() {
  run(async () => {
    results.value = await s.api('/platform/catalog-evidence?query=' + encodeURIComponent(search.value))
    if (!results.value.length) ElMessage.info('未找到面向全员的已发布依据')
  })
}
function submit() {
  const f = form.value
  if (f.summary.length > 2000 || f.cautions.length > 1000) return ElMessage.warning('资料概述或注意事项超过内容长度限制')
  if (
    ![f.title, f.category, f.code, f.summary, f.cautions, f.reviewerId].every((x) => x?.trim()) ||
    !f.hours ||
    !selected.value.length
  )
    return ElMessage.warning('请填写必填内容，选择依据与复核兽医')
  run(async () => {
    const old = prior.value
    if (
      old &&
      ['IN_REVIEW', 'APPROVED'].includes(old.status) &&
      !(await MzMessageBox.confirm('新版本将替代当前待复核或待发布版本。确认继续？', '提交新版').then(
        () => true,
        () => false,
      ))
    )
      return
    const { hours, ...data } = f
    await s.api(
      entries + (old ? '/' + old.entryId + '/revisions' : ''),
      'POST',
      {
        ...data,
        kind: kind.value,
        expiresAt: new Date(Date.now() + hours * 3600000).toISOString(),
        evidence: selected.value.map(({ buildId, chunkId }) => ({ buildId, chunkId })),
      },
      old?.revision,
    )
    editing.value = false
    ElMessage.success('已提交专业复核')
    category.value = ''
    query.value = ''
    await load()
  })
}
function change(r: Row, action: string) {
  run(async () => {
    if (
      action === 'withdraw' &&
      !(await MzMessageBox.confirm('撤回后猪场成员将无法查看该版本，确认撤回？', '撤回目录').then(
        () => true,
        () => false,
      ))
    )
      return
    await s.api(
      props.review
        ? '/catalog-reviews/' + r.id + '/decisions'
        : '/platform/catalog-revisions/' + r.id + '/' + action,
      'POST',
      { decision: action, reason: reason.value },
      r.rowVersion,
    )
    visible.value = false
    ElMessage.success('已更新目录状态')
    emit('changed')
    await load()
  })
}
</script>
<template>
  <ElCard shadow="never" class="mz-list-page mz-list-surface">
    <div class="line mz-page-heading">
      <h1>{{ review ? '我的目录复核' : admin ? '公共目录管理' : '疾病与兽药查询' }}</h1>
      <div class="mz-action-group catalog-actions">
        <ElButton :loading="busy" @click="run(load)">刷新</ElButton>
        <ElButton v-if="admin" type="primary" :disabled="busy" @click="edit()"
          >新增{{ labels[kind] }}</ElButton
        >
      </div>
    </div>
    <ElAlert v-if="error" :title="error" type="error" />
    <ElTabs
      v-if="!review"
      v-model="kind"
      @tab-change="
        () => {
          page = 1
          category = ''
          query = ''
        }
      "
    >
      <ElTabPane v-for="(name, key) in labels" :key="key" :name="key" :label="name + '目录'" />
    </ElTabs>
    <div class="line">
      <ElInput
        v-model.trim="query"
        placeholder="名称、别名或编码"
        clearable
        style="width: min(100%, 300px)"
        @input="page = 1"
      />
      <ElSelect
        v-model="category"
        clearable
        placeholder="全部分类"
        style="width: 180px"
        @change="page = 1"
        ><ElOption v-for="c in categories" :key="c" :label="c" :value="c"
      /></ElSelect>
    </div>
    <ElEmpty v-if="!busy && !matches.length" description="暂无匹配条目" />
    <article v-for="r in matches.slice((page - 1) * 10, page * 10)" :key="r.id">
      <img
        :src="r.kind === 'DISEASE' ? '/icons/disease.svg' : '/icons/medicine.svg'"
        width="40"
        height="40"
        alt=""
      />
      <div class="main">
        <strong>{{ r.title }} · V{{ r.revision }}</strong>
        <p>
          {{ r.category }} · {{ r.code }} {{ r.aliases }}
          {{ review ? ' · ' + time(r.expiresAt) + ' 截止' : '' }}
        </p>
      </div>
      <ElTag v-if="admin">{{ statuses[r.status] }}</ElTag>
      <ElTag v-if="!r.valid" type="warning">依据需重新核对</ElTag>
      <ElButton :disabled="busy" link type="primary" @click="run(() => open(r))">{{
        review ? '核对材料' : '查看详情'
      }}</ElButton>
    </article>
    <ElPagination
      v-model:current-page="page"
      hide-on-single-page
      :total="matches.length"
      layout="prev,pager,next"
      :pager-count="5"
    />
  </ElCard>
  <MzDrawer v-model="visible" :title="detail?.title" size="min(660px,98vw)" destroy-on-close>
    <template v-if="detail">
      <p>{{ detail.category }} · {{ detail.code }} · V{{ detail.revision }} {{ detail.aliases }}</p>
      <ElAlert
        v-if="!detail.valid"
        title="依据已变更或撤回，需重新核对。请勿沿用旧版资料。"
        type="warning"
        :closable="false"
      />
      <template v-else>
        <h3>资料概述</h3>
        <RichTextView :value="detail.summary" />
        <h3>注意事项</h3>
        <RichTextView :value="detail.cautions" />
        <h3>已发布依据</h3>
        <ElCard v-for="e in citations" :key="e.chunkId" shadow="never"
          ><strong>{{ e.title }} · V{{ e.revision }}</strong>
          <p>{{ e.sourceKey }} · 分块 {{ e.ordinal + 1 }} · {{ positions(e) }}</p>
          <p>{{ e.body }}</p></ElCard
        >
      </template>
      <template v-if="admin">
        <p>
          复核人 {{ detail.reviewer }} · {{ statuses[detail.status] }}
          {{ detail.reviewReason || time(detail.expiresAt) + ' 截止' }}
        </p>
        <p v-if="detail.changeReason">变更说明 · {{ detail.changeReason }}</p>
        <ElButton
          v-if="!rows.some((r) => r.entryId === detail?.entryId && r.revision > (detail?.revision ?? 0))"
          :disabled="busy"
          @click="edit(detail)"
          >创建新版</ElButton
        >
      </template>
      <template
        v-if="
          review ||
          (admin && (detail.status === 'PUBLISHED' || (detail.status === 'APPROVED' && detail.valid)))
        "
      >
        <ElInput
          v-model.trim="reason"
          type="textarea"
          :rows="3"
          :maxlength="review ? 1000 : 240"
          :placeholder="review ? '复核意见' : '变更原因'"
        />
        <div class="line">
          <template v-if="review">
            <ElButton :disabled="!reason || busy" @click="change(detail, 'RETURN')">退回修改</ElButton
            ><ElButton type="primary" :disabled="!reason || busy" @click="change(detail, 'APPROVE')"
              >通过复核</ElButton
            > </template
          ><ElButton
            v-else-if="detail.status === 'APPROVED'"
            type="primary"
            :disabled="!reason || busy"
            @click="change(detail, 'publish')"
            >发布目录</ElButton
          >
          <ElButton v-else type="danger" :disabled="!reason || busy" @click="change(detail, 'withdraw')"
            >撤回目录</ElButton
          >
        </div>
      </template></template
    >
  </MzDrawer>
  <MzDrawer
    v-model="editing"
    :title="labels[kind] + ' · 提交专业复核'"
    size="min(680px,98vw)"
    destroy-on-close
  >
    <ElForm label-position="top" @submit.prevent>
      <ElFormItem label="编码" required
        ><ElInput
          v-model.trim="form.code"
          :disabled="!!prior"
          maxlength="32"
          placeholder="英文字母、数字、下划线或短横线"
      /></ElFormItem>
      <ElFormItem label="名称" required><ElInput v-model.trim="form.title" maxlength="120" /></ElFormItem>
      <ElFormItem label="分类" required
        ><ElSelect
          v-model="form.category"
          allow-create
          filterable
          default-first-option
          placeholder="选择或输入分类后确认"
          ><ElOption v-for="c in categories" :key="c" :label="c" :value="c" /></ElSelect
      ></ElFormItem>
      <ElFormItem label="别名"><ElInput v-model.trim="form.aliases" maxlength="240" /></ElFormItem>
      <ElFormItem label="资料概述" required
        ><RichTextEditor v-model="form.summary" label="资料概述" :maxlength="2000" compact :disabled="busy" /></ElFormItem>
      <ElFormItem label="注意事项" required
        ><RichTextEditor v-model="form.cautions" label="注意事项" :maxlength="1000" compact :disabled="busy" /></ElFormItem>
      <ElFormItem label="公开依据 · 最多 10 个分块" required>
        <ElInput
          v-model.trim="search"
          placeholder="按资料名称、来源标识或正文检索"
          maxlength="240"
          @keyup.enter="find"
          ><template #append
            ><ElButton :disabled="busy || !search" @click="find">检索依据</ElButton></template
          ></ElInput
        ></ElFormItem
      >
      <ElTag v-for="(e, i) in selected" :key="e.chunkId" closable @close="selected.splice(i, 1)"
        >{{ e.title }} V{{ e.revision }} · {{ e.ordinal + 1 }}</ElTag
      >
      <article v-for="e in results" :key="e.chunkId">
        <div class="main">
          <strong>{{ e.title }} · V{{ e.revision }} · {{ e.ordinal + 1 }}</strong>
          <p>{{ e.body }}</p>
        </div>
        <ElButton
          :disabled="selected.length >= 10 || selected.some((x) => x.chunkId === e.chunkId)"
          @click="selected.push(e)"
          >引用</ElButton
        >
      </article>
      <ElFormItem label="复核兽医" required
        ><ElSelect v-model="form.reviewerId" filterable
          ><ElOption v-for="p in reviewers" :key="p.id" :value="p.id" :label="p.login" /></ElSelect
      ></ElFormItem>
      <ElFormItem label="有效期（小时）"
        ><ElInputNumber v-model="form.hours" :min="1" :max="720" :precision="0"
      /></ElFormItem>
      <ElButton type="primary" :loading="busy" @click="submit">提交复核</ElButton>
    </ElForm>
  </MzDrawer>
</template>
<style scoped>
.catalog-actions { margin-inline-start: auto; }
.line,
article {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin: 12px 0;
}
article {
  padding: 24px 0;
  border-top: 1px solid var(--el-border-color-lighter);
}
.main {
  flex: 1;
  min-width: min(180px, 100%);
  overflow-wrap: anywhere;
}
h2,
h3,
strong {
  color: #134737;
  margin: 0;
}
h2 {
  font-size: 21px;
  margin-right: auto;
}
h3 {
  margin-top: 18px;
  font-size: 16px;
}
p {
  white-space: pre-wrap;
  line-height: 1.7;
  font-size: 14px;
  color: #48635c;
  overflow-wrap: anywhere;
  margin: 6px 0;
}
.el-card,
.el-textarea {
  margin: 12px 0;
}
</style>
