<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, onMounted, ref, useId } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import { AiChat02Icon, AiChipIcon, Analytics01Icon, Clock01Icon, Layers01Icon, Settings01Icon, Sorting01Icon } from '@hugeicons/core-free-icons'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElSelect,
  ElTable,
  ElTableColumn,
  ElTabs,
  ElTabPane,
  ElTag,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import { time, err } from '@/shared/utils/format'
import { pricedSubtotal, summarizeCalls } from './call-summary'
type Kind = 'CHAT' | 'EMBEDDING' | 'RERANK'
const kinds = { CHAT: '对话 Chat', EMBEDDING: '嵌入 Embedding', RERANK: '重排 Rerank' }
const kindIcons = { CHAT: AiChat02Icon, EMBEDDING: Layers01Icon, RERANK: Sorting01Icon }
const scopes = { PUBLIC: '公共资料', FARM: '猪场私有资料', CLINICAL: '临床数据' }
type Endpoint = { ref: string; purpose: Kind; url: string; configured: boolean; keyRequired: boolean; defaultName?: string; defaultDimensions?: number; defaultTimeout?: number }
type Farm = { id: string; name: string }
type Call = {
  operation: string
  outcome: string
  createdAt: string
  durationMs: number
  inputChars: number
  promptTokens?: number
  completionTokens?: number
  costCny?: string
}
const diagnosis: Record<string, string> = {
  MODEL_INCOMPLETE: '模型未正常结束，请检查输出上限及工具调用设置。',
  MODEL_FILTERED: '模型拒答或内容被过滤，请核对服务策略。',
  MODEL_TIMEOUT: '响应超时，请检查服务负载或复制配置调整超时。',
  MODEL_UNAVAILABLE: '未能读取响应，请检查服务地址、网络和响应大小。',
  MODEL_HTTP_ERROR: '服务拒绝请求或返回错误，请检查服务路径、凭证及模型名称。',
  MODEL_INVALID_RESPONSE: '响应格式不符合协议，请检查返回结构、批量结果数量和索引。',
  INVALID_DIMENSIONS: '向量维度与配置不一致，请核对模型输出维度后复制配置。',
  INVALID_VECTOR: '向量为空值、全零或含无效数值，请检查嵌入服务。',
  ENDPOINT_UNAVAILABLE: '端点地址或密钥已变化，请重新核对服务端配置。',
}
function blank() {
  return {
    code: '',
    title: '',
    endpointRef: '',
    modelName: '',
    modelRevision: '',
    permittedScope: 'PUBLIC' as keyof typeof scopes,
    farmId: '' as string | null,
    dimensions: 1024 as number | null,
    maxInputChars: 16000,
    timeoutSeconds: 30,
  }
}
type Profile = ReturnType<typeof blank> & {
  id: string
  purpose: Kind
  revision: number
  enabled: boolean
  verifiedAt: string
  configured: boolean
  rowVersion: number
  endpointUrl: string
}
const versionForm = useId()
const s = useSession(),
  admin = s.platform,
  path = s.base + '/model-profiles'
const compact = useCompactTable(admin ? 1140 : 760)
function modelStatus(profile: Profile) {
  if (!admin) return '可用'
  if (!profile.configured) return '服务未就绪'
  if (profile.enabled) return '已启用'
  return profile.verifiedAt ? '已验证 · 停用' : '待测试'
}
const profiles = ref<Profile[]>([]),
  farms = ref<Farm[]>([]),
  endpoints = ref<Endpoint[]>([]),
  calls = ref<Call[]>([])
const kind = ref<Kind>('CHAT'),
  editing = ref(false),
  history = ref(false),
  busy = ref(false),
  error = ref(''),
  form = ref(blank())
const options = computed(() => endpoints.value.filter((x) => x.purpose === kind.value))
const rows = computed(() => profiles.value.filter((x) => x.purpose === kind.value))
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
async function refresh() {
  profiles.value = await s.api(path)
}
onMounted(() =>
  run(async () => {
    await refresh()
    if (admin) {
      endpoints.value = await s.api('/platform/model-endpoints')
      farms.value = await s.api('/platform/farms')
    }
  }),
)
function edit(row?: Profile) {
  form.value = row
    ? (Object.fromEntries(Object.keys(blank()).map((k) => [k, row[k as keyof Profile]])) as ReturnType<
        typeof blank
      >)
    : blank()
  if (!row && options.value.length === 1) {
    form.value.endpointRef = options.value[0].ref
    applyDefaults(form.value.endpointRef)
  }
  editing.value = true
}
function applyDefaults(provider: string) {
  const endpoint = options.value.find((item) => item.ref === provider)
  form.value.modelName = endpoint?.defaultName ?? ''
  form.value.dimensions = endpoint?.defaultDimensions ?? 1024
  form.value.timeoutSeconds = endpoint?.defaultTimeout ?? 30
}
function save() {
  const f = form.value
  if (
    !/^[a-zA-Z0-9_-]{1,32}$/.test(f.code) ||
    ![f.title, f.endpointRef, f.modelName, f.modelRevision].every((x) => x.trim()) ||
    (f.permittedScope !== 'PUBLIC' && !f.farmId)
  )
    return ElMessage.warning('请填写完整配置并检查编码')
  run(async () => {
    await s.api(path, 'POST', {
      ...f,
      purpose: kind.value,
      farmId: f.permittedScope === 'PUBLIC' ? null : f.farmId,
      dimensions: kind.value === 'EMBEDDING' ? f.dimensions : null,
    })
    editing.value = false
    ElMessage.success('已保存新版本，请测试连接')
    await refresh()
  })
}
function change(p: Profile, action: string) {
  run(async () => {
    const next = await s.api<Profile>(path + '/' + p.id + '/' + action, 'POST', {}, p.rowVersion)
    profiles.value = profiles.value.map((r) => (r.id === next.id ? next : r))
    if (action === 'probe' && !next.verifiedAt) {
      error.value = '测试失败，模型已停用。请查看最近的 PROBE 记录。'
      calls.value = await s.api(path + '/' + p.id + '/calls')
      history.value = true
    } else
      ElMessage.success(action === 'probe' ? '连接及响应校验通过' : next.enabled ? '已启用' : '已停用')
  })
}
const fees = computed(() => pricedSubtotal(calls.value))
const summaries = computed(() => summarizeCalls(calls.value))
function logs(p: Profile) {
  run(async () => {
    calls.value = await s.api(path + '/' + p.id + '/calls')
    history.value = true
  })
}
</script>
<template>
  <section class="mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img width="40" height="40" src="/icons/model.svg" alt="" />模型配置</h1>
        <p>{{ admin ? '按用途和数据范围配置服务，测试通过后可启用。' : '仅展示当前猪场获准使用的模型。' }}</p>
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <ElAlert v-if="error" type="error" :title="error" />
      <ElTabs v-model="kind" class="model-tabs">
        <ElTabPane v-for="(label, key) in kinds" :key="key" :name="key" :label="label">
          <template #label>
            <span class="mz-option-label">
              <HugeiconsIcon :icon="kindIcons[key]" :size="16" aria-hidden="true" />
              {{ label }}
            </span>
          </template>
        </ElTabPane>
      </ElTabs>
      <ElAlert
        v-if="admin && !options.length && !busy"
        type="info"
        :closable="false"
        title="尚未登记此类服务，请在服务端配置 PIGHEALTH_MODEL_ENDPOINTS 后重启。"
      />
      <div v-if="admin" class="mz-action-group model-toolbar">
        <p v-if="options.length" class="mz-detail-note">
          测试连接会发送{{ kind === 'CHAT' ? '一条' : '两条' }}固定样本，可能产生费用。测试失败将停用该版本。
        </p>
        <ElButton :icon="actionIcon.add" :disabled="busy || !options.length" type="primary" @click="edit()">新增配置</ElButton>
      </div>
      <ElTable :data="rows" :empty-text="busy ? '正在加载模型…' : '暂无模型'" aria-label="模型配置">
        <ElTableColumn :label="compact ? '配置与版本' : '配置名称'" :min-width="compact ? 140 : 156">
          <template #default="{ row: p }">
            <strong>{{ p.title }} · V{{ p.revision }}</strong>
            <p v-if="admin">{{ p.code }}</p>
            <div v-if="compact" class="model-details">
              <ElTag :type="!admin || (p.enabled && p.configured) ? 'success' : 'info'">{{ modelStatus(p as Profile) }}</ElTag>
              <p>数据范围 · {{ scopes[(p as Profile).permittedScope] }}</p>
              <p v-if="p.farmId">{{ farms.find((f) => f.id === p.farmId)?.name }}</p>
              <p>模型版本 · <span v-if="admin">{{ p.modelName }} </span>{{ p.modelRevision }} {{ p.dimensions ? p.dimensions + ' 维' : '' }}</p>
              <template v-if="admin">
                <p>服务端点 · {{ p.endpointRef }}</p>
                <p>{{ p.endpointUrl }}</p>
                <p>输入 {{ p.maxInputChars }} 字符 · 超时 {{ p.timeoutSeconds }} 秒</p>
              </template>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn v-if="!compact" label="状态" min-width="110">
          <template #default="{ row: p }">
            <ElTag :type="!admin || (p.enabled && p.configured) ? 'success' : 'info'">{{ modelStatus(p as Profile) }}</ElTag>
          </template>
        </ElTableColumn>
        <ElTableColumn v-if="!compact" label="数据范围" min-width="116">
          <template #default="{ row: p }">
            {{ scopes[(p as Profile).permittedScope] }}
            <p v-if="p.farmId">{{ farms.find((f) => f.id === p.farmId)?.name }}</p>
          </template>
        </ElTableColumn>
        <ElTableColumn v-if="!compact" label="模型版本" min-width="138">
          <template #default="{ row: p }">
            <p v-if="admin">{{ p.modelName }}</p>
            {{ p.modelRevision }} {{ p.dimensions ? p.dimensions + ' 维' : '' }}
          </template>
        </ElTableColumn>
        <ElTableColumn v-if="admin && !compact" label="服务端点" min-width="180">
          <template #default="{ row: p }">{{ p.endpointRef }}<p>{{ p.endpointUrl }}</p></template>
        </ElTableColumn>
        <ElTableColumn v-if="admin && !compact" label="调用限制" min-width="132">
          <template #default="{ row: p }">输入 {{ p.maxInputChars }} 字符<p>超时 {{ p.timeoutSeconds }} 秒</p></template>
        </ElTableColumn>
        <ElTableColumn v-if="admin" label="操作" :width="compact ? 110 : 210">
          <template #default="{ row: p }">
            <div class="model-actions" :class="{ 'model-actions--compact': compact }">
              <ElButton :icon="actionIcon.connect" link type="primary" :disabled="busy || !p.configured" @click="change(p as Profile, 'probe')">测试连接</ElButton>
              <ElButton :icon="p.enabled ? actionIcon.pause : actionIcon.play" link :type="p.enabled ? 'danger' : 'primary'"
                :disabled="busy || (!p.enabled && (!p.verifiedAt || !p.configured))"
                @click="change(p as Profile, p.enabled ? 'disable' : 'enable')">{{ p.enabled ? '停用' : '启用' }}</ElButton>
              <ElButton :icon="actionIcon.copy" link type="primary" :disabled="busy" @click="edit(p as Profile)">复制配置</ElButton>
              <ElButton :icon="actionIcon.history" link @click="logs(p as Profile)" :disabled="busy">调用记录</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ElTable>
    </ElCard>
    <MzDialog v-model="editing" :title="kinds[kind] + ' · 新版本'" :title-icon="Settings01Icon" width="min(660px,95vw)" top="5vh">
      <ElForm :id="versionForm" class="model-form" label-position="top" @submit.prevent="save">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="AiChipIcon" :size="18" aria-hidden="true" />模型与服务</h3>
        <ElFormItem label="配置编码 · 同编码自动递增版本"
          ><ElInput v-model.trim="form.code" maxlength="32" placeholder="字母、数字、下划线或短横线"
        /></ElFormItem>
        <ElFormItem label="显示名称"><ElInput v-model.trim="form.title" maxlength="100" /></ElFormItem>
        <ElFormItem label="服务端点" class="model-endpoint"
          ><ElSelect v-model="form.endpointRef" @change="applyDefaults"
            ><ElOption
              v-for="o in options"
              :key="o.ref"
              :value="o.ref"
              :label="
                o.ref + ' · ' + (!o.keyRequired ? '免密' : o.configured ? '密钥就绪' : '缺少密钥')
              " /></ElSelect
          ><p v-if="form.endpointRef">{{ options.find((o) => o.ref === form.endpointRef)?.url }}</p></ElFormItem
        >
        <ElFormItem label="模型标识"
          ><ElInput v-model.trim="form.modelName" maxlength="160"
        /></ElFormItem>
        <ElFormItem label="模型版本"
          ><ElInput v-model.trim="form.modelRevision" maxlength="100"
        /></ElFormItem>
        <h3 class="mz-section-title"><HugeiconsIcon :icon="Settings01Icon" :size="18" aria-hidden="true" />使用范围与限制</h3>
        <ElFormItem label="允许处理的数据"
          ><ElSelect v-model="form.permittedScope"
            ><ElOption v-for="(label, key) in scopes" :key="key" :value="key" :label="label" /></ElSelect
        ></ElFormItem>
        <ElFormItem v-if="form.permittedScope !== 'PUBLIC'" label="限定猪场"
          ><ElSelect v-model="form.farmId" filterable
            ><ElOption v-for="f in farms" :key="f.id" :value="f.id" :label="f.name" /></ElSelect
        ></ElFormItem>
        <ElFormItem v-if="kind === 'EMBEDDING'" label="向量维度"
          ><ElInputNumber v-model="form.dimensions" :precision="0" :min="1" :max="16000"
        /></ElFormItem>
        <ElFormItem label="输入字符上限"
          ><ElInputNumber v-model="form.maxInputChars" :precision="0" :min="64" :max="500000"
        /></ElFormItem>
        <ElFormItem label="超时秒数"
          ><ElInputNumber v-model="form.timeoutSeconds" :precision="0" :min="1" :max="120"
        /></ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton :icon="actionIcon.cancel" :disabled="busy" @click="editing = false">取消</ElButton>
        <ElButton :icon="actionIcon.save" type="primary" native-type="submit" :form="versionForm" :loading="busy">保存版本</ElButton>
      </template>
    </MzDialog>
    <MzDrawer v-model="history" title="最近 50 次调用" :title-icon="AiChipIcon" size="min(780px,100%)">
      <div class="mz-detail-stack">
        <section v-if="calls.length" class="mz-detail-block">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="Analytics01Icon" :size="18" aria-hidden="true" />按操作统计 · 最近 {{ calls.length }} 次
          </h3>
          <div class="mz-detail-note mz-action-group">
            <strong>本页可核算小计 {{ fees.amount == null ? '暂无' : '¥' + fees.amount }}</strong>
            <span>已核算 {{ fees.priced }} 次</span><span>未核算 {{ fees.unknown }} 次</span>
          </div>
          <ElTable :data="summaries" aria-label="调用统计">
            <ElTableColumn prop="operation" label="操作" min-width="125" />
            <ElTableColumn prop="count" label="次数" width="68" align="right" />
            <ElTableColumn label="成功率" min-width="92" align="right">
              <template #default="{ row }">{{ row.successRate }}%</template>
            </ElTableColumn>
            <ElTableColumn prop="failures" label="失败" width="68" align="right" />
            <ElTableColumn label="P95 耗时" min-width="112" align="right">
              <template #default="{ row }">{{ row.p95 }} ms</template>
            </ElTableColumn>
            <ElTableColumn prop="inputChars" label="输入字符数" min-width="110" align="right" />
          </ElTable>
          <p>耗时包含失败请求。字符数不能换算为实际账单。</p>
        </section>
        <section class="mz-detail-block">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="Clock01Icon" :size="18" aria-hidden="true" />调用明细</h3>
          <ElTable :data="calls" empty-text="暂无调用" aria-label="调用明细">
            <ElTableColumn label="操作与时间" min-width="154">
              <template #default="{ row }">{{ row.operation }}<p>{{ time(row.createdAt) }}</p></template>
            </ElTableColumn>
            <ElTableColumn label="结果与耗时" min-width="178">
              <template #default="{ row }">
                {{ row.outcome }} · {{ row.durationMs }} ms
                <p v-if="diagnosis[row.outcome]" class="diagnosis">{{ diagnosis[row.outcome] }}</p>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="inputChars" label="输入字符数" min-width="108" align="right" />
            <ElTableColumn label="输入 / 输出 token" min-width="148" align="right">
              <template #default="{ row }">{{ row.promptTokens ?? '未知' }} / {{ row.completionTokens ?? '未知' }}</template>
            </ElTableColumn>
            <ElTableColumn label="费用" min-width="130" align="right">
              <template #default="{ row }">{{ row.costCny == null ? '费用无法核算' : '¥' + row.costCny }}</template>
            </ElTableColumn>
          </ElTable>
        </section>
      </div>
    </MzDrawer>
  </section>
</template>
<style scoped>
.model-toolbar { justify-content:space-between; margin:var(--mz-block-gap) 0; }
.model-actions { display:grid; grid-template-columns:repeat(2, minmax(0,1fr)); gap:0 var(--mz-action-gap); }
.model-actions--compact { grid-template-columns:minmax(0,1fr); }
.model-details { display:grid; justify-items:start; gap:6px; margin-top:8px; }
.model-details p { min-width:0; }
.model-form { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:16px; }
.model-form > .el-form-item { margin:0; min-width:0; }
.model-form .el-input-number { width:100%; }
.model-form .mz-section-title, .model-endpoint { grid-column:1 / -1; }
.model-form .mz-section-title:not(:first-child) { padding-top:16px; border-top:1px solid var(--mz-card-line); }
.model-endpoint p { min-width:0; margin-top:6px; }
@media (max-width:640px) {
  .model-form { grid-template-columns:minmax(0,1fr); }
  .model-tabs { --el-tabs-header-height:52px; }
  .model-tabs .mz-option-label { flex-direction:column; gap:3px; font-size:13px; }
  .model-tabs :deep(.el-tabs__item) { padding-inline:clamp(4px, 10vw - 28px, 16px); }
}
strong { color:var(--mz-heading); font-weight:600; overflow-wrap:anywhere; }
.el-table p, .el-form p, .mz-detail-block > p { color:var(--mz-muted); line-height:1.6; overflow-wrap:anywhere; }
.el-table p.diagnosis { color:var(--mz-attention); }
</style>
