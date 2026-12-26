<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { defineAsyncComponent, computed, onMounted, ref } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElDescriptions,
  ElDescriptionsItem,
  ElEmpty,
  ElSkeleton,
  ElTable,
  ElTableColumn,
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
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  Add01Icon, Alert02Icon, BookEditIcon, BookOpen01Icon, CheckListIcon, ClipboardCheckIcon,
  FileAttachmentIcon, FileValidationIcon, LinkSquare01Icon, NoteEditIcon, RefreshIcon,
  Search01Icon, StethoscopeIcon, Medicine01Icon, UserIcon,
} from '@hugeicons/core-free-icons'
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
function statusTone(status: string) {
  if (status === 'PUBLISHED') return 'success'
  if (status === 'IN_REVIEW' || status === 'APPROVED') return 'primary'
  if (status === 'RETURNED') return 'warning'
  return 'info'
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
const compact = useCompactTable()
const pageRows = computed(() => matches.value.slice((page.value - 1) * 10, page.value * 10))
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
  <section class="mz-list-page catalog-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1>
          <img :src="review ? '/icons/review.svg' : '/icons/knowledge.svg'" alt="" />
          {{ review ? '我的目录复核' : admin ? '公共目录管理' : '疾病与兽药查询' }}
        </h1>
      </div>
      <div class="mz-action-group">
        <ElButton :loading="busy" @click="run(load)">
          <HugeiconsIcon v-if="!busy" :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新
        </ElButton>
        <ElButton v-if="admin" type="primary" :disabled="busy" @click="edit()">
          <HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />新增{{ labels[kind] }}
        </ElButton>
      </div>
    </header>
    <ElAlert v-if="error" :title="error" type="error" :closable="false" />
    <ElCard shadow="never" class="mz-list-surface catalog-list">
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
        <ElTabPane v-for="(name, key) in labels" :key="key" :name="key" :label="name + '目录'">
          <template #label>
            <span class="mz-option-label">
              <HugeiconsIcon :icon="key === 'DISEASE' ? StethoscopeIcon : Medicine01Icon" :size="16" aria-hidden="true" />
              {{ name }}目录
            </span>
          </template>
        </ElTabPane>
      </ElTabs>
      <div class="mz-list-toolbar">
        <div class="mz-control-group">
          <ElInput v-model.trim="query" aria-label="检索目录" placeholder="名称、别名或编码" clearable @input="page = 1">
            <template #prefix><HugeiconsIcon :icon="Search01Icon" :size="17" aria-hidden="true" /></template>
          </ElInput>
          <ElSelect v-model="category" clearable placeholder="全部分类" aria-label="分类" @change="page = 1">
            <ElOption v-for="c in categories" :key="c" :label="c" :value="c" />
          </ElSelect>
        </div>
        <span class="catalog-count">共 {{ matches.length }} 条</span>
      </div>
      <ElSkeleton v-if="busy && !rows.length" :rows="4" animated />
      <ElEmpty v-else-if="!matches.length" :image-size="84" :description="error ? '目录未加载，请重试' : '暂无匹配条目'" />
      <div v-else-if="compact" class="mz-record-stack">
        <article v-for="r in pageRows" :key="r.id" class="catalog-row">
          <img :src="r.kind === 'DISEASE' ? '/icons/disease.svg' : '/icons/medicine.svg'" width="36" height="36" alt="" />
          <div>
            <strong>{{ r.title }}</strong>
            <p v-if="r.aliases">别名　{{ r.aliases }}</p>
          </div>
          <div class="mz-action-group row-tags">
            <ElTag effect="plain">{{ r.category }}</ElTag>
            <span>{{ r.code }}</span><span>V{{ r.revision }}</span>
            <ElTag v-if="admin" :type="statusTone(r.status)">{{ statuses[r.status] }}</ElTag>
            <ElTag v-if="!r.valid" type="warning">依据需重新核对</ElTag>
          </div>
          <span v-if="review">{{ time(r.expiresAt) }} 截止</span>
          <ElButton :icon="review ? actionIcon.review : actionIcon.view" link type="primary" :disabled="busy" @click="run(() => open(r))">
            {{ review ? '核对材料' : '查看详情' }}
          </ElButton>
        </article>
      </div>
      <ElTable v-else :data="pageRows" row-key="id" aria-label="目录条目">
        <ElTableColumn label="名称与别名" min-width="220">
          <template #default="{ row }">
            <div class="catalog-name">
              <img :src="row.kind === 'DISEASE' ? '/icons/disease.svg' : '/icons/medicine.svg'" width="36" height="36" alt="" />
              <div>
                <strong>{{ row.title }}</strong>
                <p v-if="row.aliases">{{ row.aliases }}</p>
                <ElTag v-if="!row.valid" type="warning">依据需重新核对</ElTag>
              </div>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn label="分类" prop="category" min-width="110" />
        <ElTableColumn label="编码" prop="code" min-width="130" />
        <ElTableColumn label="版本" width="80">
          <template #default="{ row }">V{{ row.revision }}</template>
        </ElTableColumn>
        <ElTableColumn v-if="admin" label="状态" width="104">
          <template #default="{ row }"><ElTag :type="statusTone(row.status)">{{ statuses[row.status] }}</ElTag></template>
        </ElTableColumn>
        <ElTableColumn v-if="review" label="复核截止" min-width="174">
          <template #default="{ row }">{{ time(row.expiresAt) }}</template>
        </ElTableColumn>
        <ElTableColumn label="操作" width="116" fixed="right">
          <template #default="{ row }">
            <ElButton :icon="review ? actionIcon.review : actionIcon.view" :disabled="busy" link type="primary" @click="run(() => open(row as Row))">
              {{ review ? '核对材料' : '查看详情' }}
            </ElButton>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElPagination
        v-model:current-page="page"
        hide-on-single-page
        :total="matches.length"
        layout="prev,pager,next"
        :pager-count="5"
      />
    </ElCard>
  </section>
  <MzDrawer v-model="visible" :title="detail?.title" :title-icon="BookOpen01Icon" size="min(700px,100vw)" destroy-on-close>
    <div v-if="detail" class="mz-detail-stack catalog-detail">
      <ElDescriptions class="mz-facts" border :column="compact ? 1 : 2" label-width="78px">
        <ElDescriptionsItem label="分类">{{ detail.category }}</ElDescriptionsItem>
        <ElDescriptionsItem label="版本"><ElTag>V{{ detail.revision }}</ElTag></ElDescriptionsItem>
        <ElDescriptionsItem label="编码">{{ detail.code }}</ElDescriptionsItem>
        <ElDescriptionsItem label="别名">{{ detail.aliases || '—' }}</ElDescriptionsItem>
      </ElDescriptions>
      <ElAlert v-if="!detail.valid" type="warning" show-icon :closable="false"
        title="依据已变更或撤回，需重新核对。请勿沿用旧版资料。" />
      <template v-else>
        <section class="mz-detail-block">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />资料概述</h3>
          <RichTextView :value="detail.summary" />
        </section>
        <section class="mz-detail-block catalog-cautions">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="Alert02Icon" :size="18" aria-hidden="true" />注意事项</h3>
          <RichTextView :value="detail.cautions" />
        </section>
        <section class="mz-detail-block">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="FileValidationIcon" :size="18" aria-hidden="true" />已发布依据
            <small>{{ citations.length }} 条</small>
          </h3>
          <article v-for="e in citations" :key="e.chunkId" class="catalog-evidence">
            <header>
              <h4><HugeiconsIcon :icon="FileAttachmentIcon" :size="17" aria-hidden="true" />{{ e.title }}</h4>
              <ElTag effect="plain" size="small">V{{ e.revision }}</ElTag>
            </header>
            <div class="evidence-location">
              <span>{{ e.sourceKey }}</span><span>分块 {{ e.ordinal + 1 }}</span><span>{{ positions(e) }}</span>
            </div>
            <blockquote>{{ e.body }}</blockquote>
          </article>
        </section>
      </template>
      <section v-if="admin" class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="ClipboardCheckIcon" :size="18" aria-hidden="true" />复核记录</h3>
        <ElDescriptions class="mz-facts" border :column="compact ? 1 : 2" label-width="104px">
          <ElDescriptionsItem>
            <template #label><span class="mz-fact-label"><HugeiconsIcon :icon="UserIcon" :size="16" aria-hidden="true" />复核人</span></template>
            {{ detail.reviewer || '—' }}
          </ElDescriptionsItem>
          <ElDescriptionsItem label="目录状态"><ElTag :type="statusTone(detail.status)">{{ statuses[detail.status] }}</ElTag></ElDescriptionsItem>
          <ElDescriptionsItem :label="detail.reviewReason ? '复核意见' : '复核截止'" :span="compact ? 1 : 2">
            {{ detail.reviewReason || time(detail.expiresAt) }}
          </ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.changeReason" label="变更说明" :span="compact ? 1 : 2">{{ detail.changeReason }}</ElDescriptionsItem>
        </ElDescriptions>
        <div v-if="!rows.some((r) => r.entryId === detail?.entryId && r.revision > (detail?.revision ?? 0))" class="mz-action-group">
          <ElButton :icon="actionIcon.add" :disabled="busy" @click="edit(detail)">创建新版</ElButton>
        </div>
      </section>
      <section class="mz-detail-block"
        v-if="
          review ||
          (admin && (detail.status === 'PUBLISHED' || (detail.status === 'APPROVED' && detail.valid)))
        "
      >
        <h3 class="mz-section-title">
          <HugeiconsIcon :icon="NoteEditIcon" :size="18" aria-hidden="true" />{{ review ? '复核意见' : '变更原因' }}
        </h3>
        <ElInput
          :aria-label="review ? '复核意见' : '变更原因'"
          v-model.trim="reason"
          type="textarea"
          :rows="3"
          :maxlength="review ? 1000 : 240"
          :placeholder="review ? '复核意见' : '变更原因'"
        />
        <div class="mz-action-group">
          <template v-if="review">
            <ElButton :icon="actionIcon.returnEdit" :disabled="!reason || busy" @click="change(detail, 'RETURN')">退回修改</ElButton
            ><ElButton :icon="actionIcon.check" type="primary" :disabled="!reason || busy" @click="change(detail, 'APPROVE')"
              >通过复核</ElButton
            > </template
          ><ElButton :icon="actionIcon.publish"
            v-else-if="detail.status === 'APPROVED'"
            type="primary"
            :disabled="!reason || busy"
            @click="change(detail, 'publish')"
            >发布目录</ElButton
          >
          <ElButton :icon="actionIcon.undo" v-else type="danger" :disabled="!reason || busy" @click="change(detail, 'withdraw')"
            >撤回目录</ElButton
          >
        </div>
      </section>
    </div>
  </MzDrawer>
  <MzDrawer
    v-model="editing"
    :title-icon="BookEditIcon"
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
      <h3 class="mz-section-title edit-heading"><HugeiconsIcon :icon="LinkSquare01Icon" :size="18" aria-hidden="true" />选择依据</h3>
      <ElFormItem label="公开依据 · 最多 10 个分块" required>
        <ElInput
          v-model.trim="search"
          placeholder="按资料名称、来源标识或正文检索"
          maxlength="240"
          @keyup.enter="find"
          ><template #append
            ><ElButton :icon="actionIcon.book" :disabled="busy || !search" @click="find">检索依据</ElButton></template
          ></ElInput
        ></ElFormItem
      >
      <ElTag v-for="(e, i) in selected" :key="e.chunkId" closable @close="selected.splice(i, 1)"
        >{{ e.title }} V{{ e.revision }} · {{ e.ordinal + 1 }}</ElTag
      >
      <article class="result" v-for="e in results" :key="e.chunkId">
        <div class="main">
          <strong>{{ e.title }} · V{{ e.revision }} · {{ e.ordinal + 1 }}</strong>
          <p>{{ e.body }}</p>
        </div>
        <ElButton :icon="actionIcon.link"
          :disabled="selected.length >= 10 || selected.some((x) => x.chunkId === e.chunkId)"
          @click="selected.push(e)"
          >引用</ElButton
        >
      </article>
      <h3 class="mz-section-title edit-heading"><HugeiconsIcon :icon="ClipboardCheckIcon" :size="18" aria-hidden="true" />复核安排</h3>
      <ElFormItem label="复核兽医" required
        ><ElSelect v-model="form.reviewerId" filterable
          ><ElOption v-for="p in reviewers" :key="p.id" :value="p.id" :label="p.login" /></ElSelect
      ></ElFormItem>
      <ElFormItem label="有效期（小时）"
        ><ElInputNumber v-model="form.hours" :min="1" :max="720" :precision="0"
      /></ElFormItem>
      <ElButton :icon="actionIcon.send" type="primary" :loading="busy" @click="submit">提交复核</ElButton>
    </ElForm>
  </MzDrawer>
</template>
<style scoped>
.mz-list-toolbar { align-items: center; }
.mz-control-group .el-input { width: 300px; }
.mz-control-group .el-select { width: 190px; }
.catalog-count, .catalog-name p, .catalog-row p { color: var(--mz-muted); }
.catalog-name, .catalog-row {
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr);
  gap: 8px var(--mz-action-gap);
  align-items: center;
  overflow-wrap: anywhere;
}
.catalog-row { grid-template-columns: 36px minmax(0, 1fr) auto; align-items: start; }
.catalog-row > div:first-of-type { grid-column: 2; }
.catalog-row > span { grid-column: 1 / -1; color: var(--mz-muted); }
.catalog-row > .el-button { grid-area: 1 / 3; min-height: 44px; }
.row-tags { grid-column: 1 / -1; }
.row-tags .el-tag { max-width: 100%; height: auto; min-height: 24px; line-height: 1.5; white-space: normal; }
.catalog-list strong, .result strong { color: var(--mz-heading); font-weight: 600; font-size: 16px; }
.catalog-list .el-pagination { margin-top: var(--mz-block-gap); justify-content: end; }
.catalog-detail { max-width: 860px; margin-inline: auto; }
.catalog-cautions {
  padding: 14px 16px;
  gap: 6px;
  background: color-mix(in srgb, var(--mz-attention) 7%, var(--mz-surface));
  border-radius: var(--mz-radius);
}
.catalog-cautions h3, .catalog-cautions h3 svg { color: var(--mz-attention); }
.mz-section-title small { color: var(--mz-muted); font-size: 14px; font-weight: 400; }
.catalog-evidence {
  min-width: 0;
  border: 1px solid var(--mz-control-line);
  border-radius: var(--mz-radius);
  overflow: hidden;
}
.catalog-evidence header, .evidence-location {
  display: flex;
  align-items: center;
  gap: 6px var(--mz-action-gap);
  background: var(--mz-row-selected);
  padding: 12px 16px 0;
}
.catalog-evidence h4 {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  font-weight: 600;
  color: var(--mz-heading);
  font-size: 16px;
}
.catalog-evidence h4 svg { color: var(--mz-primary); flex: none; margin-top: 3px; }
.evidence-location { flex-wrap: wrap; color: var(--mz-text); padding-block: 6px 12px; }
.evidence-location span + span { padding-left: 12px; border-left: 1px solid var(--mz-control-line); }
.catalog-evidence blockquote { border-inline-start: 3px solid var(--mz-primary); padding: 14px 16px; line-height: 1.8; white-space: pre-wrap; }
.edit-heading { margin: 24px 0 16px; }
.result { display: flex; align-items: center; gap: 12px; padding-block: 16px; border-bottom: 1px solid var(--mz-row-line); }
.result .main { min-width: 0; flex: 1; overflow-wrap: anywhere; }
.result p { white-space: pre-wrap; line-height: 1.7; margin-top: 6px; color: var(--mz-text); }
@media (max-width: 760px) {
  .mz-control-group, .mz-control-group .el-select, .mz-control-group .el-input { width: 100%; }
}
</style>
