<script setup lang="ts">
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { defineAsyncComponent, computed, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElCollapse,
  ElCollapseItem,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElPagination,
  ElRadioGroup,
  ElRadio,
  ElSelect,
  ElTabPane,
  ElTabs,
  ElTag,
  ElUpload,
  type UploadRawFile,
} from 'element-plus'
import Experiments from '@/features/knowledge/components/Experiments.vue'
import PublicationPanel, { type Release } from '@/features/knowledge/components/PublicationPanel.vue'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { attachmentName, downloadAttachment, extensionOf, type AttachmentSource } from '@/shared/components/attachment-preview/attachment'
import { ApiFailure } from '@/api/errors'
import { time, err } from '@/shared/utils/format'
import { checkKnowledgeFormats, knowledgeOriginal, legacyKnowledgeFormats, type KnowledgeFormatManifest } from './components/formats'
const AttachmentPreview = defineAsyncComponent(() => import('@/shared/components/attachment-preview/AttachmentPreview.vue'))
const originalOpen = ref(false), original = ref<AttachmentSource>()
const RichTextEditor = defineAsyncComponent(() => import('@/shared/components/rich-text/RichTextEditor.vue'))
type Base = { id: string; code: string; title: string; audience: string; sourceCount: number }
type Attempt = { state: string; stage: string; attempt: number; errorCode: string }
type Job = Release &
  Attempt & {
    profile: string
    jobId: string
    revisionId: string
    title: string
    sourceKey: string
    revision: number
    fileId: string
    digest: string
    status: string
    submitter: string
    createdAt: string
    retryable: boolean
    rowVersion: number
    history: Attempt[]
    markdown?: string
    report?: string
    reportDigest?: string
    chunks?: { ordinal: number; body: string; kind: string; ranges: string; tokens: number }[]
  }
type Range = { markdownStart: number; markdownEnd: number; pdfPage?: number }
const s = useSession(),
  base = s.base
const libraries = ref<Base[]>([]),
  selected = ref(''),
  rows = ref<Job[]>([]),
  job = ref<Job>(),
  drawer = ref(false),
  visible = ref(false),
  creating = ref(false),
  busy = ref(false),
  message = ref(''),
  error = ref(''),
  search = ref(''),
  page = ref(1),
  tab = ref('quality')
const formats = ref<KnowledgeFormatManifest>()
const formatsLoading = ref(false), formatsError = ref(''), formatsLegacy = ref(false)
const formatAccept = computed(()=>formats.value?.formats.map(f=>'.'+f.extension).join(',')??'')
const formatLimit = computed(()=>formats.value ? formats.value.maxBytes / 1024 / 1024 : 0)
async function loadFormats() {
  if (formatsLoading.value) return
  formatsLoading.value=true;formatsError.value='';formatsLegacy.value=false
  try {
    const result=checkKnowledgeFormats(await s.api<KnowledgeFormatManifest>(base+'/knowledge-formats'))
    if(alive)formats.value=result
  } catch(e) {
    if (alive && e instanceof ApiFailure && e.status===404) { formats.value=legacyKnowledgeFormats;formatsLegacy.value=true }
    else if(alive)formatsError.value=err(e)
  }
  finally { if(alive)formatsLoading.value=false }
}
const library = computed(() => libraries.value.find((b) => b.id === selected.value))
const matches = computed(() =>
  rows.value.filter((r) =>
    (r.title + r.sourceKey + r.submitter).toLowerCase().includes(search.value.toLowerCase()),
  ),
)
const report = computed(() => (job.value?.report ? JSON.parse(job.value.report) : null))
const chunk = computed(() => job.value?.chunks?.[page.value - 1])
const ranges = computed<Range[]>(() => (chunk.value ? JSON.parse(chunk.value.ranges) : []))
const stages: Record<string, string> = {
  REGISTERED: '等待处理',
  FETCH: '获取原件',
  PARSE: '解析与分块',
  VALIDATE: '校验产物',
  STORE: '保存产物',
  IMPORT: '登记分块',
  PENDING_REVIEW: '待复核',
  IN_REVIEW: '复核中',
  APPROVED: '待抽检发布',
  RETURNED: '已退回',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
  WITHDRAWN: '已撤回',
  REVIEW: '待复核',
  BACKOFF: '等待重试',
  FAILED: '处理失败',
  SUCCEEDED: '处理完成',
  QUEUED: '排队中',
  RUNNING: '处理中',
  STORAGE_OFFLINE: '文件存储暂不可用',
  FARM_FROZEN: '猪场冻结时已中止，确认资料仍有效后可重试',
  WORKER_LOST: '上次处理超时中断',
  TIMEOUT: '解析超时',
  PROCESS_FAILED: '处理异常',
  INVALID_ARTIFACT: '产物校验失败，请检查原件',
  DIGEST_MISMATCH: '原件摘要不符',
}
function status(row: Job) {
  if (row.state === 'SUCCEEDED' && stages[row.status]) return stages[row.status]
  return row.state === 'FAILED' ? stages.FAILED : stages[row.stage] || row.stage
}
const active = (r: Job) => ['QUEUED', 'RUNNING'].includes(r.state)
let sequence = 0,
  timer = 0,
  alive = true
function schedule() {
  window.clearTimeout(timer)
  if (alive && rows.value.some(active)) timer = window.setTimeout(() => refresh(false), 2200)
}
async function refresh(reset = true) {
  const generation = ++sequence
  if (reset) {
    rows.value = []
    search.value = ''
  }
  error.value = ''
  try {
    const list = await s.api<Base[]>(base + '/knowledge-bases')
    if (generation !== sequence) return
    libraries.value = list
    if (!library.value) selected.value = list[0]?.id || ''
    if (!selected.value) return
    const revisions = await s.api<Job[]>(base + '/knowledge-bases/' + selected.value + '/revisions')
    if (generation !== sequence) return
    rows.value = revisions
    if (drawer.value && job.value && active(job.value)) await inspect(job.value, false)
    schedule()
  } catch (e) {
    if (generation === sequence) error.value = err(e)
  }
}
onMounted(() => { void refresh(); void loadFormats() })
onUnmounted(() => {
  sequence++
  alive = false
  window.clearTimeout(timer)
})
const form = ref(blank()),
  file = ref<UploadRawFile>()
const contentMode = ref<'file' | 'manual'>('file')
const manualBody = ref('')
function changeMode() { form.value.fileId = ''; message.value = '' }
function changeManual(value: string) { manualBody.value = value; form.value.fileId = '' }
function blank() {
  return { code: '', title: '', audience: 'VET', sourceKey: '', fileId: '' }
}
function open(create: boolean, previous?: Job) {
  creating.value = create
  form.value = blank()
  file.value = undefined
  contentMode.value = 'file'
  manualBody.value = ''
  message.value = ''
  if (previous) {
    form.value.title = previous.title
    form.value.sourceKey = previous.sourceKey
  }
  visible.value = true
  if (!create && (!formats.value || formatsLegacy.value)) void loadFormats()
}
function choose(raw: UploadRawFile) {
  file.value = undefined
  form.value.fileId = ''
  if (!formats.value) { message.value='尚未获取服务器格式清单，请重试'; return false }
  if (raw.size < 1 || raw.size > formats.value.maxBytes) {
    message.value = '请选择不超过 ' + formatLimit.value + ' MiB 的非空文件'
    return false
  }
  if (!formats.value.formats.some(x=>x.extension===extensionOf(raw.name))) {
    message.value = '该文件格式不受支持，请从下方已验证格式中选择'
    return false
  }
  file.value = raw
  form.value.fileId = ''
  message.value = ''
  if (!form.value.title) form.value.title = raw.name.replace(/\.[^.]+$/, '').slice(0, 160)
  return false
}
async function submit() {
  if (busy.value) return
  const f = form.value
  const manual = contentMode.value === 'manual'
  if (!creating.value && !manual && (!formats.value || !file.value || file.value.size>formats.value.maxBytes || !formats.value.formats.some(x=>x.extension===extensionOf(file.value!.name)))) { message.value='请先获取服务器支持格式并选择有效原件'; return }
  if (!f.title || (creating.value ? !f.code : !f.sourceKey || (manual ? !manualBody.value.trim() || manualBody.value.length > 60000 : !file.value))) {
    message.value = '请填写必填项并选择文件或撰写正文，在线正文不超过 6 万字符'
    return
  }
  busy.value = true
  try {
    if (creating.value) {
      selected.value = await s.api<string>(base + '/knowledge-bases', 'POST', {
        title: f.title,
        code: f.code,
        audience: f.audience,
      })
    } else {
      if (!f.fileId) {
        const data = new FormData()
        const original = manual ? new File([manualBody.value], 'authored.md', { type: 'text/markdown' }) : file.value!
        data.append('file', original)
        f.fileId = (await s.api<{ id: string }>(base + '/files?knowledge=true', 'POST', data)).id
      }
      await s.api(base + '/knowledge-bases/' + selected.value + '/revisions', 'POST', {
        title: f.title,
        fileId: f.fileId,
        sourceKey: f.sourceKey,
      })
    }
    visible.value = false
    ElMessage.success(creating.value ? '已创建知识库' : '已登记文档，相同来源与内容会复用已有任务')
    await refresh()
  } catch (e) {
    message.value = err(e)
  } finally {
    busy.value = false
  }
}
async function updated() {
  if (job.value) await inspect(job.value, false)
  await refresh(false)
}
let preview = 0
async function inspect(r: Job, reset = true) {
  const current = ++preview
  try {
    const result = await s.api<Job>(base + '/index-jobs/' + r.jobId)
    if (!alive || current !== preview || (!reset && !drawer.value)) return
    job.value = result
    if (reset) {
      page.value = 1
      tab.value = 'quality'
      drawer.value = true
    }
  } catch (e) {
    ElMessage.error(err(e))
  }
}
async function retry(r: Job) {
  busy.value = true
  try {
    const next = await s.api<Job>(base + '/index-jobs/' + r.jobId + '/retry', 'POST', {}, r.rowVersion)
    await inspect(next)
    await refresh(false)
  } catch (e) {
    ElMessage.error(err(e))
  } finally {
    busy.value = false
  }
}
function originalSource(r: Job): AttachmentSource {
  const path = base + '/knowledge-files/' + r.fileId + '/content'
  return knowledgeOriginal(path, r.title, r.profile.split('/').pop() ?? '', formats.value)
}
function previewOriginal(r: Job) {
  original.value = originalSource(r)
  originalOpen.value = true
}
async function download(r: Job) {
  try {
    const source = originalSource(r)
    const blob = await s.apiBlob(source.previewPath ?? source.path, undefined, source.previewRepresentation ?? 'binary')
    if (alive) downloadAttachment(blob, attachmentName(source))
  } catch (e) {
    ElMessage.error(err(e))
  }
}
watch(drawer, (open) => { if (!open) { originalOpen.value = false; original.value = undefined } }, { flush: 'sync' })
</script>
<template>
  <div class="library mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/knowledge.svg" alt="" />{{ s.platform ? '公共知识库' : '猪场私有库' }}</h1>
        <p>{{ s.platform ? '平台公共资料' : s.farm?.name }} · {{ libraries.length }} 个知识库</p>
      </div>
      <div class="mz-action-group">
        <Experiments />
        <ElButton type="primary" @click="open(true)">新建知识库</ElButton>
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
      <div class="line">
        <ElSelect
          v-model="selected"
          placeholder="选择知识库"
          aria-label="知识库"
          style="width: 230px"
          filterable
          @change="refresh()"
          ><ElOption v-for="b in libraries" :key="b.id" :label="b.title" :value="b.id"
        /></ElSelect>
        <ElInput
          v-model.trim="search"
          placeholder="查找标题、来源或提交人"
          clearable
          style="width: 225px"
        />
        <ElButton @click="refresh(false)">刷新</ElButton>
        <ElButton type="primary" :disabled="!selected" @click="open(false)">登记文档</ElButton>
      </div>
      <p v-if="library">
        {{ library.code }} · {{ library.audience === 'VET' ? '仅兽医' : '全部授权角色' }} ·
        {{ library.sourceCount }} 个来源
      </p>
      <ElEmpty
        v-if="!matches.length"
        :description="!selected ? '请先创建知识库' : '暂无符合条件的文档'"
      />
      <article v-for="r in matches" :key="r.jobId">
        <img src="/icons/document.svg" alt="" width="38" height="38" />
        <div>
          <strong>{{ r.title }} · V{{ r.revision }}</strong>
          <p>{{ r.sourceKey }} · {{ r.submitter }} · {{ time(r.createdAt) }}</p>
        </div>
        <ElTag :type="r.state === 'FAILED' ? 'danger' : active(r) ? 'info' : 'warning'">{{
          status(r)
        }}</ElTag>
        <div class="line">
          <ElButton link type="primary" @click="inspect(r)">入库详情</ElButton
          ><ElButton link @click="open(false, r)">上传新版</ElButton>
        </div>
      </article></ElCard
    >
  </div>
  <MzDialog
    v-model="visible"
    :title="creating ? '新建知识库' : '登记文档'"
    :width="creating ? 'min(480px,94vw)' : contentMode === 'file' ? 'min(680px,94vw)' : 'min(900px,96vw)'"
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    :show-close="!busy"
  >
    <ElForm label-position="top" @submit.prevent="submit" :disabled="busy">
      <ElAlert v-if="message" type="error" :title="message" :closable="false" />
      <ElFormItem v-if="creating" label="库编码" required
        ><ElInput v-model.trim="form.code" maxlength="32" placeholder="英文、数字、连字符或下划线"
      /></ElFormItem>
      <ElFormItem v-else label="来源标识" required
        ><ElInput
          v-model.trim="form.sourceKey"
          maxlength="120"
          placeholder="同一资料的不同版本沿用同一标识"
      /></ElFormItem>
      <ElFormItem :label="creating ? '库名称' : '文档标题'" required
        ><ElInput v-model.trim="form.title" :maxlength="creating ? 120 : 160"
      /></ElFormItem>
      <ElFormItem v-if="creating" label="发布后可见范围"
        ><ElSelect v-model="form.audience"
          ><ElOption value="VET" label="仅兽医" /><ElOption value="ALL" label="全部授权角色" /></ElSelect
      ></ElFormItem>
      <ElFormItem v-if="!creating" label="内容来源" required>
        <ElRadioGroup v-model="contentMode" @change="changeMode">
          <ElRadio value="file">上传原件</ElRadio><ElRadio value="manual">在线撰写</ElRadio>
        </ElRadioGroup>
      </ElFormItem>
      <ElFormItem v-if="!creating && contentMode === 'file'" label="原件" required>
        <div class="format-picker">
          <ElUpload :accept="formatAccept" :before-upload="choose" :show-file-list="false" :disabled="!formats || formatsLoading">
            <ElButton :disabled="!formats || formatsLoading">选择原件</ElButton>
          </ElUpload>
          <p v-if="file">{{ file.name }} · {{ Math.max(1, Math.round(file.size/1024)) }} KiB</p>
          <ElAlert v-if="formatsError" type="warning" :title="formatsError" :closable="false"/>
          <ElButton v-if="formatsError" link type="primary" @click="loadFormats">重试格式清单</ElButton>
          <p v-if="formatsLoading">正在读取服务器支持格式…</p>
          <template v-if="formats">
            <ElAlert v-if="formatsLegacy" type="info" :closable="false" title="服务器尚未提供新版清单，暂保留原有 PDF、Markdown、TXT 支持"/>
            <p>已验证支持 {{ formats.formats.length }} 种扩展名 · 单文件最多 {{formatLimit}} MiB · 上传后统一解析、分块及独立复核</p>
            <div class="format-tags" aria-label="支持上传的原件格式">
              <ElTag v-for="f in formats.formats" :key="f.extension" effect="plain">{{f.label}} · .{{f.extension}}</ElTag>
            </div>
          </template>
        </div>
      </ElFormItem>
      <template v-if="!creating && contentMode === 'manual'">
        <ElAlert type="info" title="在线正文将作为 Markdown 原件登记，依旧经过解析、审核及发布流程，不会直接进入问答索引。" :closable="false" />
        <ElFormItem label="资料正文" required>
          <RichTextEditor :model-value="manualBody" @update:model-value="changeManual" label="知识资料正文" :maxlength="60000" :disabled="busy" />
        </ElFormItem>
      </template>
    </ElForm>
    <template #footer
      ><ElButton :disabled="busy" @click="visible = false">取消</ElButton
      ><ElButton type="primary" :loading="busy" :disabled="!creating && contentMode==='file' && !formats" @click="submit">{{
        creating ? '确认创建' : '提交入库'
      }}</ElButton></template
    >
  </MzDialog>
  <MzDrawer v-model="drawer" title="入库详情" size="min(94vw,760px)" :close-on-click-modal="false" destroy-on-close>
    <section v-if="job">
      <h2>{{ job.title }} · V{{ job.revision }}</h2>
      <p>{{ job.sourceKey }} · 第 {{ job.attempt }} 次处理 · {{ status(job) }}</p>
      <div class="line">
        <ElButton type="primary" @click="previewOriginal(job)">预览原件</ElButton>
        <ElButton @click="download(job)">下载原件</ElButton
        ><ElButton v-if="job.retryable" :loading="busy" @click="retry(job)"
          >重新处理</ElButton
        >
      </div>
      <p>原件 SHA-256 · {{ job.digest }}</p>
      <ElAlert
        v-if="job.errorCode"
        type="error"
        :title="stages[job.errorCode] || job.errorCode"
        :closable="false"
      />
      <ElTabs v-model="tab">
        <ElTabPane label="质量报告" name="quality">
          <template v-if="report">
            <ElAlert type="info" :closable="false" title="请对照原件检查缺页、表格与单位。" />
            <p>解析器 · {{ report.capabilities?.parser }} · {{ report.capabilities?.mimeType }}</p>
            <p>
              {{ report.chunks?.count }} 个分块 · {{ report.capabilities?.grids }} 个表格 ·
              {{ report.capabilities?.images }} 张图片
            </p>
            <p>
              风险提示 ·
              {{
                report.warnings
                  ?.map((v: string) =>
                    v === 'ORIGINAL_PAGE_COVERAGE_UNKNOWN' ? '原件页码覆盖情况未知' : v,
                  )
                  .join('、') || '无'
              }}
            </p>
            <p>报告 SHA-256 · {{ job.reportDigest }}</p>
            <ElCollapse
              ><ElCollapseItem title="完整报告">
                <pre>{{ JSON.stringify(report, null, 2) }}</pre>
              </ElCollapseItem></ElCollapse
            >
          </template>
          <p v-for="h in job.history" :key="h.attempt">
            第 {{ h.attempt }} 次 · {{ stages[h.stage] }} · {{ stages[h.state] }}
            {{ stages[h.errorCode] }}
          </p>
        </ElTabPane>
        <ElTabPane v-if="job.state === 'SUCCEEDED'" lazy label="复核与发布" name="publish"
          ><PublicationPanel :key="job.revisionId + job.status" :job="job" @changed="updated"
        /></ElTabPane>
        <ElTabPane v-if="job.markdown" name="markdown" label="清洗正文">
          <RichTextView :value="job.markdown" />
          <ElCollapse><ElCollapseItem title="Markdown 源文（定位核验）"><pre>{{ job.markdown }}</pre></ElCollapseItem></ElCollapse>
        </ElTabPane>
        <ElTabPane v-if="job.chunks?.length" name="chunks" label="分块与定位">
          <ElPagination
            small
            layout="prev,pager,next"
            :pager-count="5"
            :page-size="1"
            :total="job.chunks.length"
            v-model:current-page="page"
          />
          <p>{{ chunk?.kind }} · 约 {{ chunk?.tokens }} tokens</p>
          <pre>{{ chunk?.body }}</pre>
          <div v-for="(range, i) in ranges" :key="i">
            <p>
              原文位置 {{ i + 1 }} · {{ range.pdfPage ? '第 ' + range.pdfPage + ' 页 · ' : '' }}正文偏移
              {{ range.markdownStart }}–{{ range.markdownEnd }}
            </p>
            <pre>{{ job.markdown?.slice(range.markdownStart, range.markdownEnd) }}</pre>
          </div>
        </ElTabPane></ElTabs
      >
    </section>
  </MzDrawer>
  <AttachmentPreview v-if="original && drawer" v-model="originalOpen" :source="original" />
</template>
<style scoped>
.format-picker{width:100%;display:grid;gap:8px;}
.format-picker p{margin:0;color:var(--el-text-color-secondary);line-height:1.6;}
.format-tags{display:flex;flex-wrap:wrap;gap:6px;}
.format-tags :deep(.el-tag){max-width:100%;white-space:normal;height:auto;min-height:24px;}
.library {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
}
/* Dense work pages use the shared compact heading instead of a banner. */
h1,
.line,
article {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
h1,
h2,
strong {
  color: var(--mz-heading);
  font-weight: 600;
  overflow-wrap: anywhere;
}
h1 {
  font-size: 20px;
}
h2 {
  font-size: 18px;
}
article {
  padding: 16px 0;
  border-top: 1px solid var(--el-border-color-lighter);
}
article > div:first-of-type {
  flex: 1;
  min-width: min(230px, 100%);
}
p,
pre {
  font-size: 14px;
  line-height: 1.7;
  margin: 8px 0;
  color: var(--mz-text);
  overflow-wrap: anywhere;
}
pre {
  white-space: pre-wrap;
  background: #f5f8f7;
  padding: 14px;
}
@media (max-width: 760px) {
  /* Dense work pages use the shared compact heading instead of a banner. */
  header p {
    max-width: 50%;
  }
  h1 {
    font-size: 18px;
  }
  article > div:first-of-type {
    min-width: 65%;
  }
}
</style>
