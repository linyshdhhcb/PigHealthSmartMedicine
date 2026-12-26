<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { ref } from 'vue'
import { ElButton, ElAlert, ElDescriptions, ElDescriptionsItem, ElEmpty, ElTag } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { FileDownloadIcon, UserShield01Icon } from '@hugeicons/core-free-icons'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
const props = defineProps<{ filters?: { advanced?: object; [key: string]: unknown }; permissions?: boolean }>()
const s = useSession(),
  base = s.base + '/exports',
  auth = '/platform/report-permissions'
type Grant = { grantId: string; permissionId: string | null; farm: string; code: string; login: string }
type FileRow = {
  id: string
  state: string
  createdAt: string
  expiresAt: string
  generatedAt: string | null
  kind?: string
}
const open = ref(false),
  busy = ref(false),
  error = ref(''),
  grants = ref<Grant[]>([]),
  items = ref<FileRow[]>([]),
  enabled = ref(false)
async function reload() {
  if (props.permissions) grants.value = await s.api<Grant[]>(auth)
  else {
    const r = await s.api<{ enabled: boolean; items: FileRow[] }>(base)
    enabled.value = r.enabled
    items.value = r.items
  }
}
async function perform(fn?: () => Promise<unknown>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  open.value = true
  try {
    if (fn) await fn()
    await reload()
  } catch (e) {
    error.value = err(e)
    enabled.value = false
    items.value = []
    grants.value = []
  } finally {
    busy.value = false
  }
}
async function permit(g: Grant) {
  const enable = !g.permissionId
  const r = await MzMessageBox.prompt(
    g.farm + ' · ' + g.login,
    enable ? '授予本场趋势导出权限' : '撤权并作废已有文件',
    {
      inputPlaceholder: '请填写原因',
      inputPattern: /^.{1,200}$/,
      inputErrorMessage: '请填写 1 到 200 字',
      confirmButtonText: '确认',
      cancelButtonText: '取消',
    },
  ).catch(() => null)
  if (r)
    await perform(() =>
      s.api(auth, 'POST', {
        grantId: g.grantId,
        permissionId: g.permissionId,
        enable,
        reason: r.value.trim(),
      }),
    )
}
async function download(row: FileRow) {
  const blob = await s.apiBlob(base + '/' + row.id + '/content?blob=true')
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = (s.platform ? '平台审计汇总' : row.kind === 'ADVANCED' ? '高级健康分析' : '健康趋势') + '-' + row.id.slice(0, 8) + '.csv'
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 30000)
}
function submit() {
  perform(async () => {
    const id = await s.api<string>(base, 'POST', props.filters)
    await s.api(base + '/' + id + '/generate', 'POST', {})
  })
}
</script>
<template>
  <ElButton :icon="permissions ? actionIcon.authorize : actionIcon.download" @click="perform()">{{ permissions ? '导出授权' : '导出 CSV' }}</ElButton>
  <MzDrawer
    v-model="open"
    :title="permissions ? '管理者导出授权' : '报表导出'"
    :title-icon="permissions ? UserShield01Icon : FileDownloadIcon"
    append-to-body
    size="min(510px,100%)"
    :before-close="
      (done: () => void) => {
        if (!busy) done()
      }
    "
  >
    <div class="mz-detail-stack">
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
      <p v-if="permissions" class="mz-detail-note">权限仅对当前管理者任期有效。撤权后已生成文件同步失效。</p>
      <div v-else class="mz-detail-block">
        <p class="mz-detail-note">
          {{
            s.platform
              ? '按已查询的筛选条件，仅导出 UTC 日期、操作结果与数量。'
              : props.filters?.advanced ? '按已查询的日期、场舍与栏位重新统计，导出趋势、疾病登记分布与处置效率汇总（不含病例正文）。' : '按已查询的日期与场舍重新统计，仅导出每日汇总。'
          }}文件自申请起 15 分钟有效。
        </p>
        <div v-if="enabled"><ElButton :icon="actionIcon.send" type="primary" :loading="busy" @click="submit">申请并生成</ElButton></div>
        <ElAlert v-else-if="!busy && !error" type="info" title="需要平台管理员单独授予导出权限" :closable="false" />
      </div>
      <section class="mz-detail-block">
        <header class="mz-action-group">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="permissions ? UserShield01Icon : FileDownloadIcon" :size="18" aria-hidden="true" />
            {{ permissions ? '在任管理者' : '导出记录' }}
          </h3>
          <ElButton :icon="actionIcon.refresh" :loading="busy" @click="perform()">刷新列表</ElButton>
        </header>
        <div v-if="permissions" class="mz-record-stack">
          <article v-for="g in grants" :key="g.grantId" class="mz-detail-block">
            <header class="mz-action-group">
              <strong>{{ g.farm }} · {{ g.code }}</strong>
              <ElTag :type="g.permissionId ? 'success' : 'info'">{{ g.permissionId ? '已授权' : '未授权' }}</ElTag>
            </header>
            <div class="mz-action-group">
              <span>管理者 · {{ g.login }}</span>
              <ElButton :icon="g.permissionId ? actionIcon.unlink : actionIcon.authorize" :disabled="busy" :type="g.permissionId ? 'danger' : 'primary'" plain @click="permit(g)">
                {{ g.permissionId ? '撤销授权' : '授权导出' }}
              </ElButton>
            </div>
          </article>
          <ElEmpty v-if="!busy && !error && !grants.length" description="暂无在任管理者" />
        </div>
        <div v-else class="mz-record-stack">
          <article v-for="r in items" :key="r.id" class="mz-detail-block">
            <header class="mz-action-group">
              <strong>{{ r.kind === 'ADVANCED' ? '高级健康分析' : r.kind === 'AUDIT' ? '审计汇总' : '每日趋势' }}</strong>
              <ElTag :type="r.state === 'READY' ? 'success' : 'info'">{{ r.state === 'READY' ? '可下载' : '待生成' }}</ElTag>
            </header>
            <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
              <ElDescriptionsItem label="文件编号">{{ r.id.slice(0, 8) }}</ElDescriptionsItem>
              <ElDescriptionsItem label="申请时间">{{ time(r.createdAt) }}</ElDescriptionsItem>
              <ElDescriptionsItem label="失效时间">{{ time(r.expiresAt) }}</ElDescriptionsItem>
            </ElDescriptions>
            <div>
              <ElButton :icon="actionIcon.download" v-if="r.state === 'READY'" :disabled="busy" @click="perform(() => download(r))">下载 CSV</ElButton>
              <ElButton :icon="actionIcon.retry" v-else :disabled="busy" @click="perform(() => s.api(base + '/' + r.id + '/generate', 'POST', {}))">
                重新生成
              </ElButton>
            </div>
          </article>
          <ElEmpty v-if="enabled && !busy && !error && !items.length" description="暂无导出记录" />
        </div>
      </section>
    </div>
  </MzDrawer>
</template>
<style scoped>
.mz-action-group { justify-content:space-between; }
strong { color:var(--mz-heading); font-weight:600; overflow-wrap:anywhere; }
</style>
