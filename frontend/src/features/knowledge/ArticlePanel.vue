<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Add01Icon, BookEditIcon, BookOpen01Icon, Clock01Icon, FileAttachmentIcon, RefreshIcon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { defineAsyncComponent, computed, onMounted, ref, watch } from 'vue'
import { ElAlert, ElButton, ElCard, ElEmpty, ElForm, ElFormItem, ElInput, ElMessage, ElOption, ElPagination, ElSelect, ElSkeleton, ElTag, ElUpload, type UploadRawFile } from 'element-plus'
import { useSession } from '@/stores/session'
import ArticlePicture from './components/ArticlePicture.vue'
import { useArticleImages } from './components/useArticleImages'
import { trustedImageHtml, imageIdPattern, imageAlt } from '@/shared/components/rich-text/trustedImages'
import { err, time } from '@/shared/utils/format'
const RichTextEditor = defineAsyncComponent(() => import('@/shared/components/rich-text/RichTextEditor.vue'))

type Status = 'DRAFT' | 'PUBLISHED' | 'WITHDRAWN' | 'ARCHIVED'
type Article = { id: string; title: string; category: string; summary: string; source: string; status: Status; updatedAt: string; publishedAt: string | null; rowVersion: number; coverImageId?: string | null }
type Detail = Article & { body: string; imageIds?: string[] }
type Form = Pick<Detail, 'title' | 'category' | 'summary' | 'body' | 'source' | 'coverImageId'>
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
const emptyForm = (): Form => ({ title: '', category: '', summary: '', body: '', source: '', coverImageId: null })
const form = ref<Form>(emptyForm())
const valid = computed(() => [form.value.title,form.value.category,form.value.summary,form.value.body,form.value.source].every(v => v.trim()) && imageCount.value <= 20 && !imageBusy.value && form.value.body.length <= 30000)
const readingImages = useArticleImages(), editingImages = useArticleImages()
const viewerHtml = computed(() => trustedImageHtml(detail.value?.body, readingImages.trusted))
const imageBusy = ref(false), imageProblem = ref(''), imageDescription = ref('')
const richEditor = ref<{insertTrustedImage:(id:string,alt:string)=>boolean}>()
const imageCount = computed(() => new Set([form.value.coverImageId, ...Array.from(form.value.body.matchAll(/article-image:([0-9a-f-]{36})/gi), m => m[1])].filter(Boolean)).size)
let pendingUpload: {file: UploadRawFile; key: ReturnType<typeof crypto.randomUUID>; kind:'cover'|'body'} | undefined
let editorEpoch = 0
function articleIds(article?: Detail) { const refs = new Set(Array.from((article?.body ?? '').matchAll(/article-image:([0-9a-f-]{36})/gi), m => m[1]!.toLowerCase())); return [...new Set((article?.imageIds ?? []).filter(id => imageIdPattern.test(id) && refs.has(id.toLowerCase())))] }
watch([drawer,detail], ([open,value]) => { if (!open) readingImages.clear(); else if (value) void readingImages.load(articleIds(value), value.id) })
watch(editor, value => { if (!value) { editorEpoch++; editingImages.clear(); pendingUpload=undefined; imageProblem.value=''; imageDescription.value=''; imageBusy.value=false } })
async function upload(file: UploadRawFile, kind: 'cover'|'body', key = crypto.randomUUID()) {
  if (!admin.value || !editor.value || imageBusy.value || busy.value) return
  if (!['image/png','image/jpeg'].includes(file.type) || !file.size || file.size>4*1024*1024) { imageProblem.value='请选择不超过4 MiB的 PNG 或 JPEG 图片'; return }
  if (imageCount.value >= 20 && !(kind==='cover' && form.value.coverImageId)) { imageProblem.value='封面与正文合计最多20张不同图片'; return }
  const epoch=editorEpoch
  imageBusy.value=true; imageProblem.value=''; pendingUpload={file,key,kind}
  try {
    const body=new FormData(); body.append('file',file)
    const response=await s.api<{imageId:string}>('/platform/articles/images','POST',body,undefined,key)
    if (!editor.value || epoch!==editorEpoch) return
    if (!imageIdPattern.test(response.imageId)) throw Error('未取得有效图片标识')
    if(kind==='body') await editingImages.add(response.imageId)
    if (!editor.value || epoch!==editorEpoch) return
    if (kind==='cover') form.value.coverImageId=response.imageId
    else if (!richEditor.value?.insertTrustedImage(response.imageId,imageAlt(imageDescription.value) || '文章配图')) throw Error('正文编辑器尚未就绪，请原编号重试')
    imageDescription.value=''; pendingUpload=undefined; ElMessage.success(kind==='cover'?'封面已更新':'配图已插入')
  } catch(e) { if (epoch===editorEpoch) imageProblem.value=err(e) }
  finally { if (epoch===editorEpoch) imageBusy.value=false }
}
function chooseCover(file:UploadRawFile){void upload(file,'cover');return false}
function chooseBody(file:UploadRawFile){void upload(file,'body');return false}
function retryImage(){const p=pendingUpload;if(p)void upload(p.file,p.kind,p.key)}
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
  form.value = article ? { title: article.title, category: article.category, summary: article.summary, body: article.body, source: article.source, coverImageId: article.coverImageId ?? null } : emptyForm()
  editorProblem.value = ''
  requestSignature = ''
  requestKey = undefined
  editor.value = true
  void editingImages.load(articleIds(article))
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
        <ElButton :disabled="busy" @click="run(load)"><HugeiconsIcon :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新</ElButton>
        <ElButton v-if="admin" type="primary" :disabled="busy" @click="begin()"><HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />新建文章</ElButton>
      </div>
    </header>
    <ElAlert v-if="problem" type="error" :title="problem" :closable="false" />
    <ElCard shadow="never" class="mz-list-surface">
      <ElForm class="mz-list-toolbar article-filters" :class="{ 'with-status': admin }" @submit.prevent>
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
          <ElButton :icon="actionIcon.search" type="primary" :disabled="busy" @click="search()">查询</ElButton>
          <ElButton :icon="actionIcon.reset" :disabled="busy" @click="search(true)">重置</ElButton>
        </div>
      </ElForm>
      <div class="article-total">共 {{ total }} 篇文章</div>
      <ElSkeleton v-if="busy && !rows.length" :rows="4" animated />
      <ElEmpty v-else-if="!rows.length" :image-size="80" :description="problem ? '文章未加载，请重试' : applied.query || applied.category || applied.status ? '未找到符合条件的文章' : '暂无文章'">
        <ElButton :icon="actionIcon.refresh" v-if="problem" @click="run(load)">重新加载</ElButton>
        <ElButton :icon="actionIcon.add" v-else-if="admin && !applied.query && !applied.category && !applied.status" @click="begin()">新建文章</ElButton>
        <ElButton :icon="actionIcon.clear" v-else-if="applied.query || applied.category || applied.status" @click="search(true)">清除筛选</ElButton>
      </ElEmpty>
      <article v-for="row in rows" :key="row.id" class="article-row">
        <ArticlePicture v-if="row.coverImageId" class="article-row-cover" :id="row.coverImageId" :article-id="row.id" :alt="row.title + '封面'" />
        <img v-else class="article-row-icon" src="/icons/document.svg" alt="" width="40" height="40" />
        <div class="article-copy">
          <div class="article-labels">
            <ElTag size="small" effect="light">{{ row.category }}</ElTag>
            <ElTag v-if="admin" size="small" :type="row.status === 'PUBLISHED' ? 'success' : row.status === 'WITHDRAWN' ? 'warning' : 'info'">{{ labels[row.status] }}</ElTag>
          </div>
          <h2>{{ row.title }}</h2>
          <p>{{ row.summary }}</p>
          <div class="article-byline">
            <span class="mz-fact-label"><HugeiconsIcon :icon="Clock01Icon" :size="15" aria-hidden="true" />{{ row.publishedAt && !admin ? '发布于 ' + time(row.publishedAt) : '更新于 ' + time(row.updatedAt) }}</span>
            <span class="mz-fact-label"><HugeiconsIcon :icon="FileAttachmentIcon" :size="15" aria-hidden="true" />{{ row.source }}</span>
          </div>
        </div>
        <ElButton :disabled="busy" @click="open(row)"><HugeiconsIcon :icon="BookOpen01Icon" :size="16" aria-hidden="true" />{{ admin ? '查看详情' : '阅读全文' }}</ElButton>
      </article>
      <ElPagination v-if="total > size" v-model:current-page="page" :page-size="size" :total="total" layout="prev, pager, next" :pager-count="5" :disabled="busy" @current-change="run(load)" />
    </ElCard>
    <MzDrawer v-model="drawer" :title-icon="BookOpen01Icon" :title="admin ? '文章详情' : '阅读文章'" size="min(740px, 100vw)" destroy-on-close>
      <template v-if="detail">
        <div class="article-reading">
          <div class="article-labels">
            <ElTag>{{ detail.category }}</ElTag><ElTag v-if="admin" :type="detail.status === 'PUBLISHED' ? 'success' : 'info'">{{ labels[detail.status] }}</ElTag>
          </div>
          <h2>{{ detail.title }}</h2>
          <div class="article-byline">
            <span class="mz-fact-label"><HugeiconsIcon :icon="FileAttachmentIcon" :size="16" aria-hidden="true" />来源：{{ detail.source }}</span>
            <span class="mz-fact-label"><HugeiconsIcon :icon="Clock01Icon" :size="16" aria-hidden="true" />{{ detail.publishedAt ? '最近发布：' + time(detail.publishedAt) : '未发布' }}</span>
          </div>
          <ArticlePicture v-if="detail.coverImageId" class="article-reading-cover" :id="detail.coverImageId" :article-id="detail.id" :alt="detail.title + '封面'" eager contain />
          <p class="article-summary">{{ detail.summary }}</p>
          <div v-if="readingImages.loading.value" class="article-image-status" aria-live="polite">正在加载正文图片…</div>
          <ElAlert v-if="readingImages.failed.size" title="部分配图暂不可用，正文仍可阅读" type="warning" :closable="false"><ElButton :icon="actionIcon.image" text @click="readingImages.retry(detail.id)">重新加载图片</ElButton></ElAlert>
          <!-- Restricted Markdown renderer; only authorized UUIDs resolve to local Blob URLs. -->
          <div class="mz-rich-content article-body" v-html="viewerHtml"></div>
          <ElAlert type="info" title="本文仅作科普参考，不能替代兽医专业诊断和处置。" :closable="false" />
        </div>
        <div v-if="admin" class="mz-form-actions article-drawer-actions">
          <template v-if="detail.status === 'DRAFT' || detail.status === 'WITHDRAWN'">
            <ElButton :icon="actionIcon.edit" :disabled="busy" @click="begin(detail)">编辑</ElButton>
            <ElButton :icon="actionIcon.archive" :disabled="busy" @click="transition('archive')">归档</ElButton>
            <ElButton :icon="actionIcon.publish" type="primary" :disabled="busy" @click="transition('publish')">发布</ElButton>
          </template>
          <ElButton :icon="actionIcon.undo" v-else-if="detail.status === 'PUBLISHED'" type="warning" plain :disabled="busy" @click="transition('withdraw')">撤回</ElButton>
          <ElButton :icon="actionIcon.reset" v-else :disabled="busy" @click="transition('restore')">恢复草稿</ElButton>
        </div>
      </template>
    </MzDrawer>
    <MzDrawer v-model="editor" :title-icon="BookEditIcon" :title="prior ? '编辑文章' : '新建文章'" size="min(820px, 100vw)" :close-on-click-modal="false" :before-close="(done:()=>void)=>{if(!imageBusy && !busy)done()}" destroy-on-close>
      <ElForm label-position="top" @submit.prevent="save">
        <ElAlert v-if="editorProblem" type="error" :title="editorProblem" :closable="false" />
        <ElFormItem label="文章封面">
          <div class="article-cover-editor">
            <ArticlePicture :id="form.coverImageId" alt="封面预览" eager contain />
            <div class="article-cover-controls"><ElUpload accept="image/png,image/jpeg" :show-file-list="false" :before-upload="chooseCover" :disabled="busy || imageBusy"><ElButton :icon="actionIcon.uploadImage" :loading="imageBusy" :disabled="busy">{{form.coverImageId?'替换封面':'上传封面'}}</ElButton></ElUpload><ElButton :icon="actionIcon.remove" v-if="form.coverImageId" text :disabled="busy || imageBusy" @click="form.coverImageId=null">移除封面</ElButton><p>推荐横向 16:9，PNG/JPEG ≤4 MiB，封面可选。</p></div>
          </div>
        </ElFormItem>
        <ElFormItem label="标题" required><ElInput v-model="form.title" placeholder="请输入文章标题" maxlength="120" show-word-limit /></ElFormItem>
        <ElFormItem label="分类" required><ElSelect v-model="form.category" placeholder="选择分类"><ElOption v-for="item in categories" :key="item" :value="item" :label="item" /></ElSelect></ElFormItem>
        <ElFormItem label="摘要" required><ElInput v-model="form.summary" type="textarea" :rows="3" maxlength="300" show-word-limit placeholder="概括文章内容" /></ElFormItem>
        <ElFormItem label="正文" required><div class="article-editor-image-tools"><ElInput v-model="imageDescription" placeholder="配图说明（建议填写，便于阅读）" maxlength="240" :disabled="busy || imageBusy" /><ElUpload accept="image/png,image/jpeg" :show-file-list="false" :before-upload="chooseBody" :disabled="busy || imageBusy || !richEditor"><ElButton :icon="actionIcon.uploadImage" :loading="imageBusy" :disabled="busy || !richEditor">插入正文图片</ElButton></ElUpload></div>
          <p class="article-image-status">图片将插入当前正文光标，封面与正文最多20张不同图片（已使用 {{imageCount}} 张）。</p>
          <ElAlert v-if="imageProblem" type="warning" :title="imageProblem" :closable="false"><ElButton :icon="actionIcon.retry" v-if="pendingUpload" text :disabled="imageBusy" @click="retryImage">原编号重试上传</ElButton></ElAlert>
          <RichTextEditor ref="richEditor" :trusted-images="editingImages.trusted" v-model="form.body" label="文章正文" :maxlength="30000" :disabled="busy" placeholder="输入科普正文，使用工具栏排版" /></ElFormItem>
        <ElFormItem label="资料来源" required><ElInput v-model="form.source" type="textarea" :autosize="{ minRows: 2, maxRows: 5 }" maxlength="300" show-word-limit placeholder="资料名称、作者或出处" /></ElFormItem>
        <div class="mz-form-actions">
          <ElButton :icon="actionIcon.cancel" :disabled="busy || imageBusy" @click="editor = false">取消</ElButton>
          <ElButton :icon="actionIcon.save" type="primary" native-type="submit" :disabled="!valid" :loading="busy">保存文章</ElButton>
        </div>
      </ElForm>
    </MzDrawer>
  </section>
</template>
<style scoped>
.article-total { color: var(--mz-muted); padding-bottom: 12px; border-bottom: 1px solid var(--mz-row-line); }
.article-filters { display:grid; grid-template-columns:minmax(0, 2fr) minmax(0, 1fr) auto; gap:var(--mz-block-gap); }
.article-filters.with-status { grid-template-columns:minmax(0, 1.6fr) repeat(2, minmax(0, 1fr)) auto; }
.article-filters .mz-filter-field { gap:8px; }
.article-search-actions { align-self: end; }
.article-select-field :deep(.el-select) { width: 100%; }
.article-row { display: flex; align-items: center; gap: 16px; justify-content: space-between; padding: 18px 4px; border-bottom: 1px solid var(--mz-row-line); }
.article-copy { min-width: 0; flex:1; }
.article-row-cover{flex:0 0 150px;width:150px}.article-reading-cover{max-height:340px;width:100%;aspect-ratio: 16/9}.article-cover-editor{display:grid;grid-template-columns:minmax(140px,220px) 1fr;gap:16px;width:100%;align-items:center}.article-cover-controls{display:flex;flex-wrap:wrap;gap:8px;align-items:center}.article-cover-controls p,.article-image-status{color:var(--mz-muted);font-size:12px;line-height:18px;margin:4px 0;overflow-wrap:anywhere}.article-editor-image-tools{display:flex;gap:8px;width:100%;margin-bottom:6px;align-items:center}.article-editor-image-tools .el-input{flex:1;min-width:0}.article-body :deep(.mz-article-image){display:block;margin:18px auto;text-align:center}.article-body :deep(.mz-article-image img){display:block;max-width:100%;max-height:520px;object-fit:contain;margin:0 auto;border-radius:8px}.article-body :deep(.mz-article-image span){display:block;color:var(--mz-muted);font-size:12px;margin-top:6px}.article-body :deep(.mz-article-image-missing){display:block;color:var(--mz-muted);background:var(--mz-page);padding:16px;text-align:center;overflow-wrap:anywhere}.article-reading{max-width:780px;margin:auto}.article-reading :deep(.mz-rich-content){font-size:16px;line-height:1.9}.article-reading h2{margin:0}.article-byline{display:flex;flex-wrap:wrap;gap:8px 20px;line-height:1.6}.article-summary{margin:0}.article-editor-image-tools+.article-image-status{width:100%}
.article-labels { display: flex; flex-wrap: wrap; gap: var(--mz-action-gap); margin-bottom: 6px; }
.article-row h2 { font-size: 18px; line-height: 24px; font-weight: 600; color: var(--mz-heading); overflow-wrap: anywhere; margin: 0; }
.article-row p { margin: 6px 0; overflow-wrap: anywhere; }
.article-row-icon { flex:none; align-self:flex-start; }
.article-row .el-button svg { margin-right:6px; color:var(--mz-primary); }
.article-byline { color: var(--mz-muted); overflow-wrap: anywhere; font-size:14px; }
.article-byline .mz-fact-label { min-width:0; align-items:flex-start; }
.article-byline svg { margin-top:3px; }
.article-reading { display: grid; gap: 16px; min-width: 0; color: var(--mz-text); }
.article-reading h2 { font-size: var(--mz-title-size); line-height: 1.4; font-weight: 600; overflow-wrap: anywhere; color: var(--mz-heading); }
.article-summary { padding: 16px; border-radius: var(--mz-radius); background: var(--mz-row-selected); border-left: 3px solid var(--mz-primary); overflow-wrap: anywhere; }
.article-body { overflow-wrap: anywhere; }
.article-drawer-actions { margin-top: 24px; flex-wrap: wrap; }
.article-page :deep(.el-pagination) { justify-content: end; margin-top: 16px; }
@media(max-width:900px) {
  .article-filters, .article-filters.with-status { grid-template-columns:repeat(2,minmax(0,1fr)); }
  .article-filters.with-status .mz-filter-field:first-child, .article-search-actions { grid-column:1 / -1; }
  .article-search-actions .el-button { flex:1; }
}
@media(max-width:760px) {
  .article-row { align-items: flex-start; flex-direction: column; gap: 12px; padding: 16px 0; }
  .article-row-cover { flex:auto; width:100%; max-height:180px; }
  .article-row-icon { display:none; }
  .article-row h2 { font-size:16px; }
  .article-row .article-byline { gap:4px; font-size:13px; }
  .article-cover-editor { grid-template-columns: minmax(96px, 34%) 1fr; gap:12px; }
  .article-editor-image-tools { flex-wrap:wrap; }
  .article-editor-image-tools .el-input { flex-basis:100%; }
  .article-row .el-button { min-height: 44px; }
  .article-drawer-actions .el-button:not(:only-child) { flex:1; padding-inline:8px; }
  .article-page :deep(.el-form-item) { margin-bottom: 16px; }
}
@media(max-width:360px) {
  .article-filters, .article-filters.with-status { grid-template-columns:minmax(0,1fr); }
}
</style>
