<script setup lang="ts">
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { defineAsyncComponent, computed, onMounted, ref } from 'vue'
import { ElAlert, ElButton, ElCard, ElEmpty, ElForm, ElFormItem, ElInput, ElMessage, ElOption, ElPagination, ElSelect, ElSkeleton, ElTag } from 'element-plus'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { err, time } from '@/shared/utils/format'
const RichTextEditor = defineAsyncComponent(() => import('@/shared/components/rich-text/RichTextEditor.vue'))

type Status = 'DRAFT' | 'PUBLISHED' | 'WITHDRAWN' | 'ARCHIVED'
type Article = { id: string; title: string; category: string; summary: string; source: string; status: Status; updatedAt: string; publishedAt: string | null; rowVersion: number }
type Detail = Article & { body: string }
type Form = Pick<Detail, 'title' | 'category' | 'summary' | 'body' | 'source'>
type Action = 'publish' | 'withdraw' | 'archive' | 'restore'
const s = useSession()
const admin = computed(() => !!s.platform)
const path = computed(() => s.base + '/articles')
const categories = ['疾病防控', '饲养管理', '生物安全', '营养健康', '兽医科普', '其他']
const labels: Record<Status, string> = { DRAFT: '草稿', PUBLISHED: '已发布', WITHDRAWN: '已撤回', ARCHIVED: '已归档' }
const actionLabel: Record<Action, string> = { publish: '发布', withdraw: '撤回', archive: '归档', restore: '恢复草稿' }
const rows = ref<Article[]>([]), total = ref(0), page = ref(1), size = 20
const query = ref(''), category = ref(''), status = ref('')
const applied = ref({ query: '', category: '', status: '' })
const busy = ref(false), problem = ref(''), editorProblem = ref('')
const drawer = ref(false), editor = ref(false), detail = ref<Detail>(), prior = ref<Detail>()
const emptyForm = (): Form => ({ title: '', category: '', summary: '', body: '', source: '' })
const form = ref<Form>(emptyForm())
const valid = computed(() => Object.values(form.value).every(v => v.trim()) && form.value.body.length <= 30000)
let requestSignature = ''
let requestKey: ReturnType<typeof crypto.randomUUID> | undefined
async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  editorProblem.value = ''
  try { await work() } catch (e) {
    const message = err(e)
    if (editor.value) editorProblem.value = message
    else problem.value = message
    ElMessage.error(message)
  } finally { busy.value = false }
}
async function load() {
  const current = applied.value
  const params = new URLSearchParams({ query: current.query, category: current.category, page: String(page.value), size: String(size) })
  if (admin.value) params.set('status', current.status)
  const result = await s.api<{ items: Article[]; total: number }>(path.value + '?' + params)
  rows.value = result.items
  total.value = result.total
  if (!rows.value.length && page.value > 1) {
    page.value = Math.max(1, Math.ceil(total.value / size))
    await load()
  }
}
function search(reset = false) {
  if (busy.value) return
  if (reset) query.value = category.value = status.value = ''
  applied.value = { query: query.value.trim(), category: category.value, status: status.value }
  page.value = 1
  void run(load)
}
function open(row: Article) {
  void run(async () => {
    detail.value = await s.api<Detail>(path.value + '/' + row.id)
    drawer.value = true
  })
}
function begin(article?: Detail) {
  if (busy.value) return
  prior.value = article
  form.value = article ? { title: article.title, category: article.category, summary: article.summary, body: article.body, source: article.source } : emptyForm()
  editorProblem.value = ''
  requestSignature = ''
  requestKey = undefined
  editor.value = true
  drawer.value = false
}
function save() {
  if (!valid.value || busy.value) return
  void run(async () => {
    const signature = JSON.stringify(form.value)
    if (signature !== requestSignature) {
      requestSignature = signature
      requestKey = crypto.randomUUID()
    }
    const id = await s.api<string>(path.value + (prior.value ? '/' + prior.value.id : ''), prior.value ? 'PUT' : 'POST', form.value, prior.value?.rowVersion, requestKey)
    editor.value = false
    prior.value = undefined
    detail.value = await s.api<Detail>(path.value + '/' + id)
    drawer.value = true
    ElMessage.success('文章已保存')
    await load()
  })
}
async function transition(action: Action) {
  if (!detail.value || busy.value) return
  const current = detail.value
  try {
    const { value } = await MzMessageBox.prompt('请填写' + actionLabel[action] + '原因，操作将记录审计日志。', actionLabel[action] + '文章', {
      inputType: 'textarea', inputValidator: (value) => !!value?.trim() && value.length <= 240 || '请输入 1–240 字原因',
      confirmButtonText: '确认' + actionLabel[action], cancelButtonText: '取消', type: action === 'archive' || action === 'withdraw' ? 'warning' : 'info'
    })
    await run(async () => {
      await s.api(path.value + '/' + current.id + '/' + action, 'POST', { reason: value }, current.rowVersion)
      detail.value = await s.api<Detail>(path.value + '/' + current.id)
      ElMessage.success(actionLabel[action] + '成功')
      await load()
    })
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(err(e))
  }
}
onMounted(() => run(load))
</script>

<template>
  <section class="mz-list-page article-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/document.svg" alt="" />{{ admin ? '文章管理' : '健康科普' }}</h1>
        <p>{{ admin ? '撰写、发布与维护面向猪场的科普文章' : '阅读平台发布的猪场健康与养殖管理科普资料' }}</p>
      </div>
      <div class="mz-action-group">
        <ElButton :disabled="busy" @click="run(load)">刷新</ElButton>
        <ElButton v-if="admin" type="primary" :disabled="busy" @click="begin()">新建文章</ElButton>
      </div>
    </header>
    <ElAlert v-if="problem" type="error" :title="problem" :closable="false" />
    <ElCard shadow="never" class="mz-list-surface">
      <ElForm class="mz-list-toolbar" @submit.prevent>
        <div class="mz-filter-field">
          <label for="article-search">关键词</label>
          <ElInput id="article-search" v-model="query" placeholder="搜索标题或摘要" maxlength="120" clearable @keyup.enter.prevent="search()" />
        </div>
        <div class="mz-filter-field article-select-field">
          <label for="article-category">分类</label>
          <ElSelect id="article-category" v-model="category" placeholder="全部分类" clearable>
            <ElOption v-for="item in categories" :key="item" :label="item" :value="item" />
          </ElSelect>
        </div>
        <div v-if="admin" class="mz-filter-field article-select-field">
          <label for="article-status">状态</label>
          <ElSelect id="article-status" v-model="status" placeholder="全部（未归档）" clearable>
            <ElOption v-for="(label, value) in labels" :key="value" :label="label" :value="value" />
          </ElSelect>
        </div>
        <div class="mz-action-group article-search-actions">
          <ElButton type="primary" :disabled="busy" @click="search()">查询</ElButton>
          <ElButton :disabled="busy" @click="search(true)">重置</ElButton>
        </div>
      </ElForm>
      <div class="article-total">共 {{ total }} 篇文章</div>
      <ElSkeleton v-if="busy && !rows.length" :rows="4" animated />
      <ElEmpty v-else-if="!rows.length" :image-size="80" :description="problem ? '文章未加载，请重试' : applied.query || applied.category || applied.status ? '未找到符合条件的文章' : '暂无文章'">
        <ElButton v-if="problem" @click="run(load)">重新加载</ElButton>
        <ElButton v-else-if="admin && !applied.query && !applied.category && !applied.status" @click="begin()">新建文章</ElButton>
        <ElButton v-else-if="applied.query || applied.category || applied.status" @click="search(true)">清除筛选</ElButton>
      </ElEmpty>
      <article v-for="row in rows" :key="row.id" class="article-row">
        <div class="article-copy">
          <div class="article-labels">
            <ElTag size="small" effect="light">{{ row.category }}</ElTag>
            <ElTag v-if="admin" size="small" :type="row.status === 'PUBLISHED' ? 'success' : row.status === 'WITHDRAWN' ? 'warning' : 'info'">{{ labels[row.status] }}</ElTag>
          </div>
          <h2>{{ row.title }}</h2>
          <p>{{ row.summary }}</p>
          <small>{{ row.publishedAt && !admin ? '发布于 ' + time(row.publishedAt) : '更新于 ' + time(row.updatedAt) }} · {{ row.source }}</small>
        </div>
        <ElButton :disabled="busy" @click="open(row)">{{ admin ? '查看详情' : '阅读全文' }}</ElButton>
      </article>
      <ElPagination v-if="total > size" v-model:current-page="page" :page-size="size" :total="total" layout="prev, pager, next" :pager-count="5" :disabled="busy" @current-change="run(load)" />
    </ElCard>
    <MzDrawer v-model="drawer" :title="admin ? '文章详情' : '阅读文章'" size="min(740px, 100vw)" destroy-on-close>
      <template v-if="detail">
        <div class="article-reading">
          <div class="article-labels">
            <ElTag>{{ detail.category }}</ElTag><ElTag v-if="admin" :type="detail.status === 'PUBLISHED' ? 'success' : 'info'">{{ labels[detail.status] }}</ElTag>
          </div>
          <h2>{{ detail.title }}</h2>
          <p class="article-byline">来源：{{ detail.source }}<br />{{ detail.publishedAt ? '最近发布：' + time(detail.publishedAt) : '未发布' }}</p>
          <p class="article-summary">{{ detail.summary }}</p>
          <RichTextView :value="detail.body" />
          <ElAlert type="info" title="本文仅作科普参考，不能替代兽医专业诊断和处置。" :closable="false" />
        </div>
        <div v-if="admin" class="mz-form-actions article-drawer-actions">
          <template v-if="detail.status === 'DRAFT' || detail.status === 'WITHDRAWN'">
            <ElButton :disabled="busy" @click="begin(detail)">编辑</ElButton>
            <ElButton :disabled="busy" @click="transition('archive')">归档</ElButton>
            <ElButton type="primary" :disabled="busy" @click="transition('publish')">发布</ElButton>
          </template>
          <ElButton v-else-if="detail.status === 'PUBLISHED'" type="warning" plain :disabled="busy" @click="transition('withdraw')">撤回</ElButton>
          <ElButton v-else :disabled="busy" @click="transition('restore')">恢复草稿</ElButton>
        </div>
      </template>
    </MzDrawer>
    <MzDrawer v-model="editor" :title="prior ? '编辑文章' : '新建文章'" size="min(740px, 100vw)" :close-on-click-modal="false" destroy-on-close>
      <ElForm label-position="top" @submit.prevent="save">
        <ElAlert v-if="editorProblem" type="error" :title="editorProblem" :closable="false" />
        <ElFormItem label="标题" required><ElInput v-model="form.title" placeholder="请输入文章标题" maxlength="120" show-word-limit /></ElFormItem>
        <ElFormItem label="分类" required><ElSelect v-model="form.category" placeholder="选择分类"><ElOption v-for="item in categories" :key="item" :value="item" :label="item" /></ElSelect></ElFormItem>
        <ElFormItem label="摘要" required><ElInput v-model="form.summary" type="textarea" :rows="3" maxlength="300" show-word-limit placeholder="概括文章内容" /></ElFormItem>
        <ElFormItem label="正文" required><RichTextEditor v-model="form.body" label="文章正文" :maxlength="30000" :disabled="busy" placeholder="输入科普正文，使用工具栏排版" /></ElFormItem>
        <ElFormItem label="资料来源" required><ElInput v-model="form.source" maxlength="300" show-word-limit placeholder="资料名称、作者或出处" /></ElFormItem>
        <div class="mz-form-actions">
          <ElButton :disabled="busy" @click="editor = false">取消</ElButton>
          <ElButton type="primary" native-type="submit" :disabled="!valid" :loading="busy">保存文章</ElButton>
        </div>
      </ElForm>
    </MzDrawer>
  </section>
</template>
<style scoped>
.article-total { color: var(--mz-muted); padding: 10px 0; border-bottom: 1px solid var(--mz-row-line); }
.article-search-actions { align-self: end; }
.article-select-field { flex: 0 1 180px; width: min(180px, 100%); }
.article-select-field :deep(.el-select) { width: 100%; }
.article-row { display: flex; align-items: center; gap: 16px; justify-content: space-between; padding: 18px 4px; border-bottom: 1px solid var(--mz-row-line); }
.article-copy { min-width: 0; }
.article-labels { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 6px; }
.article-row h2 { font-size: 18px; line-height: 24px; font-weight: 500; color: var(--mz-heading); overflow-wrap: anywhere; margin: 0; }
.article-row p { margin: 6px 0; overflow-wrap: anywhere; }
.article-row small, .article-byline { color: var(--mz-muted); overflow-wrap: anywhere; }
.article-reading { display: grid; gap: 16px; min-width: 0; color: var(--mz-text); }
.article-reading h2 { font-size: 24px; line-height: 1.4; font-weight: 500; overflow-wrap: anywhere; color: var(--mz-heading); }
.article-summary { padding: 16px; background: var(--mz-page); border-left: 3px solid var(--mz-primary); overflow-wrap: anywhere; }
.article-body { white-space: pre-wrap; overflow-wrap: anywhere; line-height: 1.8; }
.article-drawer-actions { margin-top: 24px; flex-wrap: wrap; }
.article-page :deep(.el-pagination) { justify-content: end; margin-top: 16px; }
@media(max-width:760px) {
  .article-row { align-items: flex-start; flex-direction: column; gap: 8px; padding: 16px 0; }
  .article-row .el-button { min-height: 44px; }
  .article-page :deep(.el-form-item) { margin-bottom: 16px; }
}
</style>
