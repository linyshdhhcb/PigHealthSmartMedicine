<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Add01Icon, BookOpen01Icon, Clock01Icon, FileAttachmentIcon, FolderLibraryIcon, RefreshIcon, UserIcon } from '@hugeicons/core-free-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { defineAsyncComponent, computed, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ElAlert,
  ElDatePicker,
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
  ElRadioGroup,
  ElRadio,
  ElSelect,
  ElSkeleton,
  ElTag,
  ElUpload,
  type UploadRawFile,
} from 'element-plus'
import Experiments from '@/features/knowledge/components/Experiments.vue'
import { status, statusType, type IngestionJob as Job } from './components/ingestion-detail'
import ReviewBatch from './components/ReviewBatch.vue'
import { useSession } from '@/stores/session'
import { attachmentName, downloadAttachment, extensionOf, type AttachmentSource } from '@/shared/components/attachment-preview/attachment'
import { ApiFailure } from '@/api/errors'
import { time, err } from '@/shared/utils/format'
import { checkKnowledgeFormats, knowledgeOriginal, legacyKnowledgeFormats, type KnowledgeFormatManifest } from './components/formats'
const IngestionDetail = defineAsyncComponent({loader:()=>import('./components/IngestionDetail.vue'),loadingComponent:ElSkeleton,delay:120})
const AttachmentPreview = defineAsyncComponent(() => import('@/shared/components/attachment-preview/AttachmentPreview.vue'))
const originalOpen = ref(false), original = ref<AttachmentSource>()
const RichTextEditor = defineAsyncComponent(() => import('@/shared/components/rich-text/RichTextEditor.vue'))
type Base = { id: string; code: string; title: string; audience: string; sourceCount: number }
const s = useSession(),
  base = s.base
const libraries = ref<Base[]>([]),
  selected = ref(''),
  rows = ref<Job[]>([]),
  job = ref<Job>(),
  pendingDetail = ref<Job>(),
  detailLoading = ref(false),
  detailError = ref(''),
  drawer = ref(false),
  visible = ref(false),
  creating = ref(false),
  busy = ref(false),
  message = ref(''),
  error = ref(''),
  search = ref(''),
  tab = ref('quality')
const formats = ref<KnowledgeFormatManifest>()
const formatsLoading = ref(false), formatsError = ref(''), formatsLegacy = ref(false)
const newRevision = ref(false)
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
const queue = ref('')
const coverage = computed(() => {
  const total = library.value?.sourceCount
  if (!total || rows.value.some(r => typeof r.liveRevision !== 'boolean')) return '暂无数据'
  const count = new Set(rows.value.filter(r => r.liveRevision).map(r => r.sourceId)).size
  return count + '/' + total + '（' + (100 * count / total).toFixed(1) + '%）'
})
const editing = ref<Job>()
const topic = ref(''), until = ref(''), topicFilter = ref('')
const topics = computed(() => {
  const groups = new Map<string, {all:Set<string>; live:Set<string>}>()
  for (const r of rows.value) {
    const key = r.topic || '未分类'
    const g = groups.get(key) ?? {all:new Set<string>(), live:new Set<string>()}
    g.all.add(r.sourceId)
    if (r.liveRevision) g.live.add(r.sourceId)
    groups.set(key,g)
  }
  return Array.from(groups, ([key,g])=>({key,label:key+' · '+g.live.size+'/'+g.all.size}))
})
watch(selected,()=>{topicFilter.value=''; editing.value=undefined})
async function saveMetadata() {
  const row = editing.value
  if (!row || busy.value || !topic.value.trim()) return
  busy.value = true
  try {
    await s.api(base+'/knowledge-revisions/'+row.revisionId+'/metadata','POST',
      {topic:topic.value.trim(),validUntil:until.value || null},row.revisionVersion)
    editing.value = undefined
    await refresh(false)
  } catch(e) { ElMessage.error(err(e)); await refresh(false); editing.value=undefined }
  finally {busy.value=false}
}
const formatCoverage = computed(() => {
  const groups = new Map<string,{sources:Set<string>; published:Set<string>}>()
  for (const row of rows.value) {
    if (typeof row.liveRevision !== 'boolean') return []
    const name = row.profile?.split('/').pop()?.toUpperCase() || '未分类'
    const group = groups.get(name) ?? {sources:new Set<string>(),published:new Set<string>()}
    group.sources.add(row.sourceId)
    if (row.liveRevision) group.published.add(row.sourceId)
    groups.set(name, group)
  }
  return [...groups].map(([name,g])=>name+' '+g.published.size+'/'+g.sources.size)
})
const duplicates = computed(() => {
  const seen = new Set<string>(), repeated = new Set<string>()
  for (const row of rows.value) {
    if (!row.digest) continue
    if (seen.has(row.digest)) repeated.add(row.digest)
    seen.add(row.digest)
  }
  return repeated
})
const queues = computed(() => [
  { label: '待复核', key: 'pending', icon: 'review', test: (r: Job) => r.status === 'PENDING_REVIEW' },
  { label: '复核中', key: 'review', icon: 'audit', test: (r: Job) => r.status === 'IN_REVIEW' },
  { label: '待发布', key: 'approved', icon: 'document', test: (r: Job) => r.status === 'APPROVED' },
  { label: '已发布', key: 'published', icon: 'knowledge', test: (r: Job) => r.status === 'PUBLISHED' },
  { label: '失败或退回', key: 'failed', test: (r: Job) => r.state === 'FAILED' || r.status === 'RETURNED' },
  { label: '质检未通过', key: 'quality', test: (r: Job) => r.qualityConclusion === 'FAILED' },
  { label: '资料已到期', key: 'expired', test: (r: Job) => !!r.expired },
  { label: '复核超期', key: 'overdue', test: (r: Job) => r.reviewOverdue === true },
  { label: '原件摘要重复', key: 'duplicate', test: (r: Job) => duplicates.value.has(r.digest) },
].map(q => ({ ...q, count: rows.value.filter(q.test).length })))
const matches = computed(() =>
  rows.value.filter((r) =>
    (!topicFilter.value || (r.topic || '未分类')===topicFilter.value) &&
    (!queue.value || queues.value.find(q => q.key === queue.value)?.test(r)) &&
    (r.title + r.sourceKey + r.submitter).toLowerCase().includes(search.value.toLowerCase()),
  ),
)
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
    queue.value = ''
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
  newRevision.value = !!previous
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
  if(reset) {
    pendingDetail.value = r
    job.value = undefined
    tab.value = 'quality'
    detailError.value = ''
    detailLoading.value = true
    drawer.value = true
  }
  try {
    const result = await s.api<Job>(base + '/index-jobs/' + r.jobId)
    if (!alive || current !== preview || !drawer.value) return
    job.value = result
  } catch (e) {
    if (!alive || current !== preview || !drawer.value) return
    if (reset) detailError.value = err(e)
    else ElMessage.error(err(e))
  } finally {
    if (alive && current === preview && reset) detailLoading.value = false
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
function previewOriginal(r: Job, page?: number) {
  original.value = { ...originalSource(r), initialPdfPage: page }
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
watch(drawer, (open) => {
  if (!open) {
    ++preview
    originalOpen.value = false
    original.value = undefined
    detailLoading.value = false
    detailError.value = ''
    pendingDetail.value = undefined
    job.value = undefined
  }
}, { flush: 'sync' })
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
        <ElButton type="primary" @click="open(true)"><HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />新建知识库</ElButton>
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
      <div class="mz-control-group mz-list-toolbar library-toolbar">
        <ElSelect
          v-model="selected"
          class="library-filter"
          placeholder="选择知识库"
          aria-label="知识库"
          filterable
          @change="refresh()"
          ><ElOption v-for="b in libraries" :key="b.id" :label="b.title" :value="b.id"
        /></ElSelect>
        <ElInput
          v-model.trim="search"
          class="library-filter"
          placeholder="查找标题、来源或提交人"
          clearable
          aria-label="查找标题、来源或提交人"
        />
        <ElSelect v-model="topicFilter" clearable filterable placeholder="全部主题" aria-label="按主题筛选，选项显示已发布来源数和全部来源数">
          <ElOption v-for="t in topics" :key="t.key" :label="t.label" :value="t.key"/>
        </ElSelect>
        <ElSelect v-model="queue" clearable aria-label="文档队列" placeholder="全部文档">
          <ElOption v-for="q in queues" :key="q.key" :value="q.key" :label="q.label+' · '+q.count"/>
        </ElSelect>
        <ElButton @click="refresh(false)"><HugeiconsIcon :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新</ElButton>
        <ElButton type="primary" :disabled="!selected" @click="open(false)"><HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />登记文档</ElButton>
      </div>
      <section v-if="library" class="mz-detail-block library-overview">
        <div class="mz-action-group">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="FolderLibraryIcon" :size="18" aria-hidden="true" />{{ library.code }}</h2>
          <ElTag effect="plain" type="info">{{ library.audience === 'VET' ? '仅兽医' : '全部授权角色' }}</ElTag>
          <span class="coverage">已发布来源覆盖率 <strong>{{ coverage }}</strong></span>
        </div>
        <dl class="queues">
          <div v-for="q in queues.slice(0, 4)" :key="q.key">
            <dt><img alt="" width="32" height="32" :src="'/icons/' + q.icon + '.svg'" />{{ q.label }}</dt>
            <dd>{{ q.count }}</dd>
          </div>
        </dl>
        <div v-if="formatCoverage.length" class="mz-action-group">
          <span>按原件格式统计已发布来源 / 全部来源（跨格式分别计入）</span>
          <ElTag v-for="stat in formatCoverage" :key="stat" effect="plain">{{ stat }}</ElTag>
        </div>
      </section>
      <ReviewBatch v-if="library" :key="selected" :rows="rows" @changed="refresh(false)"/>
      <ElEmpty
        v-if="!matches.length"
        :description="!selected ? '请先创建知识库' : '暂无符合条件的文档'"
      />
      <div v-else class="mz-record-stack">
        <article v-for="r in matches" :key="r.jobId">
          <img src="/icons/document.svg" alt="" width="38" height="38" />
          <div class="mz-detail-block">
            <div class="mz-action-group">
              <strong>{{ r.title }}</strong>
              <ElTag effect="plain" type="info">V{{ r.revision }}</ElTag>
              <ElTag :type="statusType(r)">{{ status(r) }}</ElTag>
              <ElTag v-if="r.reviewOverdue" type="danger">复核超期</ElTag>
              <ElTag v-if="r.qualityConclusion === 'FAILED'" type="warning">质检未通过</ElTag>
            </div>
            <div class="mz-action-group origin">
              <span class="mz-fact-label"><HugeiconsIcon :icon="FileAttachmentIcon" :size="16" aria-hidden="true" />{{ r.sourceKey }}</span>
              <span class="mz-fact-label"><HugeiconsIcon :icon="UserIcon" :size="16" aria-hidden="true" />{{ r.submitter }}</span>
              <span class="mz-fact-label"><HugeiconsIcon :icon="Clock01Icon" :size="16" aria-hidden="true" />{{ time(r.createdAt) }}</span>
              <ElTag :type="r.expired ? 'danger' : 'info'">{{ r.topic || '未分类' }} · {{ r.expired ? '已到期' : r.validUntil || '未设有效期' }}</ElTag>
            </div>
          </div>
          <div class="mz-action-group">
            <ElButton :icon="actionIcon.clock" link @click="editing=r;topic=r.topic||'';until=r.validUntil||''">主题与有效期</ElButton>
            <ElButton link type="primary" @click="inspect(r)">
              <HugeiconsIcon :icon="BookOpen01Icon" :size="16" aria-hidden="true" />入库详情
            </ElButton>
            <ElButton :icon="actionIcon.upload" link @click="open(false, r)">上传新版</ElButton>
          </div>
        </article>
      </div>
    </ElCard>
  </div>
  <MzDialog :model-value="!!editing" @close="editing=undefined" title="版本主题与有效期" :title-icon="Clock01Icon" width="min(450px,95vw)">
    <ElForm label-position="top">
      <ElFormItem label="主题" required><ElInput v-model="topic" maxlength="60"/></ElFormItem>
      <ElFormItem label="有效期末日（北京时间）">
        <ElDatePicker v-model="until" style="width: 100%" type="date" value-format="YYYY-MM-DD" :clearable="!editing?.validUntil"/>
      </ElFormItem>
      <p class="mz-detail-note">到期后退出检索。已有期限只能缩短，延期请提交新版复核。</p>
    </ElForm>
    <template #footer><ElButton :icon="actionIcon.save" type="primary" :loading="busy" :disabled="!topic.trim() || !!editing?.validUntil && (!until || until>editing.validUntil)" @click="saveMetadata">保存</ElButton></template>
  </MzDialog>
  <MzDialog
    v-model="visible"
    destroy-on-close
    :title="creating ? '新建知识库' : newRevision ? '上传新版' : '登记文档'"
    :title-icon="creating ? FolderLibraryIcon : FileAttachmentIcon"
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
          <div class="mz-action-group">
            <ElUpload :accept="formatAccept" :before-upload="choose" :show-file-list="false" :disabled="!formats || formatsLoading">
              <ElButton :disabled="!formats || formatsLoading"><HugeiconsIcon :icon="FileAttachmentIcon" :size="16" aria-hidden="true" />选择原件</ElButton>
            </ElUpload>
            <span v-if="formats">单文件最多 {{ formatLimit }} MiB</span>
          </div>
          <p v-if="file" class="mz-detail-note">{{ file.name }} · {{ Math.max(1, Math.round(file.size/1024)) }} KiB</p>
          <ElAlert v-if="formatsError" type="warning" :title="formatsError" :closable="false"/>
          <ElButton :icon="actionIcon.retry" v-if="formatsError" link type="primary" @click="loadFormats">重试格式清单</ElButton>
          <p v-if="formatsLoading">正在读取服务器支持格式…</p>
          <template v-if="formats">
            <ElAlert v-if="formatsLegacy" type="info" :closable="false" title="服务器尚未提供新版清单，暂保留原有 PDF、Markdown、TXT 支持"/>
            <p>上传后统一解析、分块并独立复核。</p>
            <ElCollapse>
              <ElCollapseItem name="formats" :title="`支持的原件格式（${formats.formats.length} 种）`">
                <dl class="format-list" aria-label="支持上传的原件格式">
                  <div v-for="f in formats.formats" :key="f.extension">
                    <dt>{{ f.label }}</dt><dd>.{{ f.extension }}</dd>
                  </div>
                </dl>
              </ElCollapseItem>
            </ElCollapse>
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
      ><ElButton :icon="actionIcon.cancel" :disabled="busy" @click="visible = false">取消</ElButton
      ><ElButton :icon="creating ? actionIcon.add : actionIcon.stockIn" type="primary" :loading="busy" :disabled="!creating && contentMode==='file' && !formats" @click="submit">{{
        creating ? '确认创建' : '提交入库'
      }}</ElButton></template
    >
  </MzDialog>
  <MzDrawer v-model="drawer" class="ingestion-detail-drawer" title="入库详情" :title-icon="BookOpen01Icon" size="min(100vw,880px)" :close-on-click-modal="false" destroy-on-close>
    <div v-if="detailLoading" class="detail-pending" role="status" aria-label="正在加载入库详情">
      <p>正在读取入库详情…</p><ElSkeleton animated :rows="7"/>
    </div>
    <div v-else-if="detailError" class="detail-pending">
      <ElAlert type="error" :closable="false" show-icon title="无法读取入库详情" :description="detailError"/>
      <ElButton :icon="actionIcon.retry" v-if="pendingDetail" type="primary" @click="inspect(pendingDetail)">重新加载详情</ElButton>
    </div>
    <IngestionDetail v-else-if="job" v-model:tab="tab" :job="job" :busy="busy" :library-title="library?.title"
      @preview="(page) => previewOriginal(job!,page)" @download="download(job)" @retry="retry(job)" @changed="updated" />
  </MzDrawer>
  <AttachmentPreview v-if="original && drawer" v-model="originalOpen" :source="original" />
</template>
<style scoped>
.detail-pending{display:grid;gap:16px;color:var(--mz-text);}
.detail-pending>.el-button{justify-self:start;margin:0;}
.format-picker { width:100%; display:grid; grid-template-columns:minmax(0,1fr); gap:10px; color:var(--mz-muted); line-height:1.6; }
.format-picker svg { margin-right:6px; color:var(--mz-primary); }
.format-picker .el-collapse { --el-collapse-header-font-size:14px; --el-collapse-border-color:var(--mz-card-line); }
.format-list { display:grid; grid-template-columns:repeat(auto-fit, minmax(min(100%, 170px), 1fr)); gap:1px; padding:1px; background:var(--mz-card-line); border-radius:var(--mz-radius); overflow:hidden; }
.format-list div { display:flex; align-items:center; justify-content:space-between; gap:8px; padding:8px 12px; background:var(--mz-row-hover); font-size:14px; color:var(--mz-heading); overflow-wrap:anywhere; }
.format-list dd { color:var(--mz-primary); }
article { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
strong { font-weight: 600; color: var(--mz-heading); overflow-wrap: anywhere; }
.library-toolbar { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)) auto auto; }
.library-toolbar .el-input { width: 100%; }
@media (max-width: 1120px) {
  .library-toolbar { grid-template-columns: repeat(2, minmax(0, 1fr)) auto auto; }
  .library-toolbar .library-filter { grid-column: span 2; }
}
.library-overview { margin-bottom: var(--mz-card-padding); }
.coverage { margin-left: auto; }
.queues { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; }
.queues div, .queues dt { display: flex; align-items: center; gap: 8px; }
.queues div { padding: 12px 16px; flex-wrap: wrap; border: 1px solid var(--mz-card-line); border-radius: var(--mz-card-radius); background: var(--mz-surface); }
.queues dt { color: var(--mz-heading); font-weight: 600; }
.queues dd { margin-left: auto; color: var(--mz-primary); font-size: var(--mz-number-size); font-weight: 650; font-variant-numeric: tabular-nums; }
.mz-record-stack { padding-top: 16px; border-top: 1px solid var(--mz-control-line); }
article strong { font-size: 16px; }
.origin { color: var(--mz-muted); column-gap: 16px; }
.el-button svg { margin-right: 6px; }
@media (max-width: 900px) {
  .queues { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
  .queues div { padding: 8px; }
  .coverage { width: 100%; }
}
article > div:first-of-type {
  flex: 1;
  min-width: min(230px, 100%);
}
.mz-list-surface p, .el-form p {
  font-size: 14px;
  line-height: 1.7;
  margin: 8px 0;
  color: var(--mz-text);
  overflow-wrap: anywhere;
}
@media (max-width: 760px) {
  .library-toolbar { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  article > div:first-of-type {
    min-width: 65%;
  }
}
</style>
