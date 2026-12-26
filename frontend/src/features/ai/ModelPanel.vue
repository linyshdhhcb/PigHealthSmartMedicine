<script setup lang="ts">
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, onMounted, ref } from 'vue'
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
  ElSelect,
  ElTabs,
  ElTabPane,
  ElTag,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { time, err } from '@/shared/utils/format'
import { pricedSubtotal, summarizeCalls } from './call-summary'
type Kind = 'CHAT' | 'EMBEDDING' | 'RERANK'
const kinds = { CHAT: '对话 Chat', EMBEDDING: '嵌入 Embedding', RERANK: '重排 Rerank' }
const scopes = { PUBLIC: '公共资料', FARM: '猪场私有资料', CLINICAL: '临床数据' }
type Endpoint = { ref: string; purpose: Kind; url: string; configured: boolean; keyRequired: boolean }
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
const s = useSession(),
  admin = s.platform,
  path = s.base + '/model-profiles'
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
  editing.value = true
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
    <header class="mz-page-heading"><div class="mz-page-heading__main">
      <h1><img width="36" height="36" src="/icons/model.svg" alt="" />模型配置</h1>
      <p>
        {{ admin ? '按用途和数据范围配置服务，测试通过后可启用。' : '仅展示当前猪场获准使用的模型。' }}
      </p></div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <ElAlert v-if="error" type="error" :title="error" />
      <ElTabs v-model="kind"
        ><ElTabPane v-for="(label, key) in kinds" :key="key" :name="key" :label="label"
      /></ElTabs>
      <ElAlert
        v-if="admin && !options.length && !busy"
        type="info"
        :closable="false"
        title="尚未登记此类服务，请在服务端配置 PIGHEALTH_MODEL_ENDPOINTS 后重启。"
      />
      <p v-if="admin && options.length">
        测试连接会发送{{
          kind === 'CHAT' ? '一条' : '两条'
        }}固定样本，可能产生费用。测试失败将停用该版本。
      </p>
      <ElButton v-if="admin" :disabled="busy || !options.length" type="primary" @click="edit()"
        >新增配置</ElButton
      >
      <ElEmpty v-if="!rows.length && !busy" description="暂无模型" />
      <article v-for="p in rows" :key="p.id">
        <div>
          <strong>{{ p.title }} · V{{ p.revision }}</strong>
          <ElTag :type="!admin || (p.enabled && p.configured) ? 'success' : 'info'">{{
            !admin
              ? '可用'
              : !p.configured
                ? '服务未就绪'
                : p.enabled
                  ? '已启用'
                  : p.verifiedAt
                    ? '已验证 · 停用'
                    : '待测试'
          }}</ElTag>
          <p>
            {{ scopes[p.permittedScope] }} {{ farms.find((f) => f.id === p.farmId)?.name }} ·
            {{ p.modelRevision }} {{ p.dimensions ? p.dimensions + ' 维' : '' }}
          </p>
          <p v-if="admin">
            {{ p.code }} · {{ p.modelName }} · {{ p.maxInputChars }} 字符 ·
            {{ p.timeoutSeconds }} 秒<br />{{ p.endpointRef }} · {{ p.endpointUrl }}
          </p>
        </div>
        <div v-if="admin">
          <ElButton link type="primary" :disabled="busy || !p.configured" @click="change(p, 'probe')"
            >测试连接</ElButton
          >
          <ElButton
            link
            :type="p.enabled ? 'danger' : 'primary'"
            :disabled="busy || (!p.enabled && (!p.verifiedAt || !p.configured))"
            @click="change(p, p.enabled ? 'disable' : 'enable')"
            >{{ p.enabled ? '停用' : '启用' }}</ElButton
          >
          <ElButton link type="primary" :disabled="busy" @click="edit(p)">复制配置</ElButton
          ><ElButton link @click="logs(p)" :disabled="busy">调用记录</ElButton>
        </div>
      </article>
    </ElCard>
    <MzDialog v-model="editing" :title="kinds[kind] + ' · 新版本'" width="min(540px,95vw)" top="5vh">
      <ElForm label-position="top" @submit.prevent="save">
        <ElFormItem label="配置编码 · 同编码自动递增版本"
          ><ElInput v-model.trim="form.code" maxlength="32" placeholder="字母、数字、下划线或短横线"
        /></ElFormItem>
        <ElFormItem label="显示名称"><ElInput v-model.trim="form.title" maxlength="100" /></ElFormItem>
        <ElFormItem label="服务端点"
          ><ElSelect v-model="form.endpointRef"
            ><ElOption
              v-for="o in options"
              :key="o.ref"
              :value="o.ref"
              :label="
                o.ref + ' · ' + (!o.keyRequired ? '免密' : o.configured ? '密钥就绪' : '缺少密钥')
              " /></ElSelect
          >{{ options.find((o) => o.ref === form.endpointRef)?.url }}</ElFormItem
        >
        <ElFormItem label="模型标识"
          ><ElInput v-model.trim="form.modelName" maxlength="160"
        /></ElFormItem>
        <ElFormItem label="模型版本"
          ><ElInput v-model.trim="form.modelRevision" maxlength="100"
        /></ElFormItem>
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
        <ElButton type="primary" native-type="submit" :loading="busy">保存版本</ElButton>
      </ElForm></MzDialog
    >
    <MzDrawer v-model="history" title="最近 50 次调用" size="min(460px,95vw)"
      ><ElEmpty v-if="!calls.length" description="暂无调用" />
      <ElCard v-else shadow="never">
        <strong>按操作统计 · 最近 {{ calls.length }} 次</strong>
        <p>本页可核算小计 {{ fees.amount == null ? '暂无' : '¥' + fees.amount }} · 已核算 {{ fees.priced }} 次 · 未核算 {{ fees.unknown }} 次</p>
        <div v-for="item in summaries" :key="item.operation">
          <p>{{ item.operation }} · {{ item.count }} 次 · 成功率 {{ item.successRate }}% · 失败 {{ item.failures }} 次</p>
          <p>P95 耗时 {{ item.p95 }} ms · 输入 {{ item.inputChars }} 字符</p>
        </div>
        <small>耗时包含失败请求。字符数不能换算为实际账单。</small>
      </ElCard>
      <article v-for="(c, i) in calls" :key="i">
        <div>
          {{ time(c.createdAt) }} · {{ c.operation }}
          <p v-if="diagnosis[c.outcome]">{{ diagnosis[c.outcome] }}</p>
          <p>输入 {{ c.promptTokens ?? '未知' }} / 输出 {{ c.completionTokens ?? '未知' }} token · {{ c.costCny == null ? '费用无法核算' : '¥' + c.costCny }}</p>
          <p>{{ c.outcome }} · {{ c.durationMs }} ms · {{ c.inputChars }} 字符</p>
        </div>
      </article></MzDrawer
    >
  </section>
</template>
<style scoped>
section {
  display: grid;
  gap: 16px;
}
/* Dense work pages use the shared compact heading instead of a banner. */
h1,
article {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  color: var(--mz-heading);
}
h1 {
  font-size: 20px;
}
p {
  font-size: 14px;
  color: var(--mz-text);
  overflow-wrap: anywhere;
}
article {
  justify-content: space-between;
  padding: 18px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
  overflow-wrap: anywhere;
}
@media (max-width: 720px) {
  /* Dense work pages use the shared compact heading instead of a banner. */
  header p {
    max-width: 50%;
  }
}
</style>
