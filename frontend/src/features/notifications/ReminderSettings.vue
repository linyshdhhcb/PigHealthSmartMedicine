<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HistoryIcon, Notification02Icon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { computed, onMounted, ref } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import { ElAlert, ElButton, ElEmpty, ElLoading, ElPopconfirm, ElTag, ElTable, ElTableColumn, ElDescriptions, ElDescriptionsItem } from 'element-plus'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { useSession } from '@/stores/session'
import { time, err } from '@/shared/utils/format'
type Delivery = {
  id: string; state: string; attempt: number; retries: number; lastError: string | null;
  createdAt: string; nextAt: string | null; sentAt: string | null; failedAt: string | null; retryable: boolean
}
type Channel = { channel: 'GATEWAY' | 'EMAIL'; configured: boolean; eligible: boolean; subscriptionId: string | null; items: Delivery[] }
type Status = { channels: Channel[]; configured: boolean; subscriptionId?: string; items?: Delivery[] }
const vLoading = ElLoading.directive
const s = useSession(), url = '/me/reminders'
const data = ref<Status>(), busy = ref(false), error = ref(''), selected = ref<Channel['channel']>('GATEWAY')
const detail = ref<Delivery>(), drawer = ref(false)
const compact = useCompactTable()
const states: Record<string, string> = { WAITING: '等待投递', SENDING: '投递中', SENT: '通道已接收', FAILED: '投递失败' }
const reasons: Record<string, string> = { TEMPORARY: '暂时拒绝', NETWORK: '连接异常', REJECTED: '通道拒绝', INTERRUPTED: '投递中断', LEASE_LIMIT: '投递超时', UNKNOWN: '接收结果未知；为避免重复，不可重试', UNCONFIGURED: '通道未配置' }
const names = { GATEWAY: '组织消息网关', EMAIL: '已核验邮箱' }
const channels = computed(() => data.value?.channels ?? (data.value ? [{ channel: 'GATEWAY' as const, configured: data.value.configured, eligible: true, subscriptionId: data.value.subscriptionId ?? null, items: data.value.items ?? [] }] : []))
const current = computed(() => channels.value.find(c => c.channel === selected.value))
const stateLabel = (item: Delivery) => item.lastError === 'UNKNOWN' ? '结果未知' : states[item.state] ?? item.state
const stateType = (item: Delivery) => item.state === 'SENT' ? 'success' : item.state === 'FAILED' ? 'danger' : 'info'
async function sync(action?: string, body: Record<string, unknown> = {}) {
  if (busy.value) return
  busy.value = true; error.value = ''
  try {
    if (action !== undefined) await s.api(url + action, 'POST', body)
    data.value = await s.api<Status>(url)
  } catch (e) {
    data.value = undefined; error.value = err(e)
  } finally { busy.value = false }
}
function inspect(item: Delivery) { detail.value = item; drawer.value = true }
onMounted(() => sync())
</script>
<template>
  <section class="reminders" v-loading="busy" aria-label="外部待办提醒">
    <div class="line heading">
      <h3 class="mz-section-title"><HugeiconsIcon :icon="Notification02Icon" :size="18" aria-hidden="true" />外部待办提醒</h3>
      <ElButton :icon="actionIcon.refresh" link :disabled="busy" @click="sync()">刷新提醒</ElButton>
    </div>
    <p>本人主动订阅，覆盖此账号所有空间。只发送固定待办提示，不发送病例、猪场或处方详情；请登录牧知查看。退订不影响站内消息。</p>
    <ElAlert v-if="error" :title="error" type="error" :closable="false" />
    <div class="channel-grid">
      <article v-for="channel in channels" :key="channel.channel" class="channel">
        <div class="line">
          <strong>{{ names[channel.channel] }}</strong>
          <ElTag :type="channel.subscriptionId ? 'success' : 'info'">{{ channel.subscriptionId ? '已订阅' : '未订阅' }}</ElTag>
          <ElTag :type="channel.configured ? 'success' : 'warning'" effect="plain">{{ channel.configured ? '通道已配置' : '尚未配置' }}</ElTag>
        </div>
        <p v-if="channel.channel === 'GATEWAY'">由组织网关完成收件人绑定；接收成功不代表终端已读。</p>
        <p v-else>仅向您已核验的邮箱发送；邮箱变更或再次核验会自动退订，需重新同意。</p>
        <p v-if="channel.channel === 'EMAIL' && !channel.eligible" class="warn">请先进入个人中心核验邮箱。</p>
        <div class="mz-action-group actions">
          <ElPopconfirm :width="244" v-if="channel.subscriptionId" title="退订并取消尚未发送的提醒？" @confirm="sync('/' + channel.subscriptionId + '/stop')">
            <template #reference><ElButton :icon="actionIcon.bellOff" :disabled="busy">退订提醒</ElButton></template>
            <template #actions="{ confirm, cancel }">
              <ElButton size="small" :icon="actionIcon.cancel" text @click="cancel">返回</ElButton>
              <ElButton size="small" :icon="actionIcon.check" type="primary" @click="confirm">退订</ElButton>
            </template>
          </ElPopconfirm>
          <ElPopconfirm :width="244" v-else :title="channel.channel === 'EMAIL' ? '同意向已核验邮箱发送固定待办提醒？' : '同意向组织网关发送账号标识和固定待办提醒？'" @confirm="sync('', { channel: channel.channel })">
            <template #reference><ElButton :icon="actionIcon.bell" type="primary" :disabled="busy || !channel.configured || !channel.eligible">订阅提醒</ElButton></template>
            <template #actions="{ confirm, cancel }">
              <ElButton size="small" :icon="actionIcon.cancel" text @click="cancel">返回</ElButton>
              <ElButton size="small" :icon="actionIcon.check" type="primary" @click="confirm">同意订阅</ElButton>
            </template>
          </ElPopconfirm>
          <ElButton :icon="actionIcon.history" link type="primary" @click="selected = channel.channel">投递记录 {{ channel.items.length }}</ElButton>
        </div>
      </article>
    </div>
    <template v-if="current">
      <div class="line history-heading">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />{{ names[current.channel] }} · 投递记录</h3>
        <small>最近24小时内仍可办理的未读提醒，最多30条</small>
      </div>
      <ElTable v-if="current.items.length" :key="selected + compact" :data="current.items" style="width:100%">
        <ElTableColumn v-if="compact" label="提醒" min-width="145">
          <template #default="{row}">
            <ElTag :type="stateType(row as Delivery)" size="small">{{ stateLabel(row as Delivery) }}</ElTag>
            <div class="compact-detail"><time>{{ time(row.createdAt) }}</time><span>已尝试 {{ row.attempt }} 次</span></div>
          </template>
        </ElTableColumn>
        <template v-else>
        <ElTableColumn label="状态" min-width="110"><template #default="{row}"><ElTag :type="stateType(row as Delivery)" size="small">{{ stateLabel(row as Delivery) }}</ElTag></template></ElTableColumn>
        <ElTableColumn label="创建时间" min-width="160"><template #default="{row}">{{ time(row.createdAt) }}</template></ElTableColumn>
        <ElTableColumn label="尝试" width="70" prop="attempt" />
        </template>
        <ElTableColumn label="操作" :width="compact ? 84 : 150" fixed="right">
          <template #default="{row}">
            <div class="mz-action-group">
              <ElButton :icon="actionIcon.view" link type="primary" @click="inspect(row as Delivery)">详情</ElButton>
              <ElButton :icon="actionIcon.retry" v-if="row.retryable" link type="primary" :disabled="busy" @click="sync('/deliveries/' + row.id + '/retry')">重试</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElEmpty v-else class="reminder-empty" image="/icons/inbox.svg" :image-size="50" description="暂无符合条件的外部提醒" />
      <ElAlert v-if="current.channel === 'EMAIL'" title="若 SMTP 接收后连接中断，系统不会自动或手工重复发送结果未知的提醒；请以邮件和站内消息为准。" type="info" :closable="false" />
    </template>
    <MzDrawer v-model="drawer" title="外部待办投递详情" size="min(530px,96vw)" destroy-on-close>
      <ElDescriptions v-if="detail" :column="1" border class="mz-facts" label-width="96px">
        <ElDescriptionsItem label="追踪号">{{ detail.id }}</ElDescriptionsItem>
        <ElDescriptionsItem label="状态">{{ stateLabel(detail) }}</ElDescriptionsItem>
        <ElDescriptionsItem label="创建时间">{{ time(detail.createdAt) }}</ElDescriptionsItem>
        <ElDescriptionsItem label="已尝试">{{ detail.attempt }} 次（手工重试 {{ detail.retries }}/3 轮）</ElDescriptionsItem>
        <ElDescriptionsItem label="最近结果">{{ detail.lastError ? reasons[detail.lastError] ?? '投递异常' : '—' }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.state === 'WAITING'" label="下次尝试">{{ detail.nextAt ? time(detail.nextAt) : '—' }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.sentAt" label="通道接收">{{ time(detail.sentAt) }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.failedAt" label="失败时间">{{ time(detail.failedAt) }}</ElDescriptionsItem>
      </ElDescriptions>
      <template #footer><ElButton :icon="actionIcon.cancel" @click="drawer = false">关闭</ElButton></template>
    </MzDrawer>
  </section>
</template>
<style scoped>
.reminders { margin:var(--mz-block-gap) 0; padding:var(--mz-card-padding); background:var(--mz-page); border-radius:var(--mz-card-radius); overflow-wrap:anywhere; }
.reminders > p { margin:8px 0 var(--mz-block-gap); }
.line { display:flex; gap:var(--mz-action-gap); align-items:center; flex-wrap:wrap; }
.heading { justify-content:space-between; }
.channel-grid { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:var(--mz-block-gap); }
.channel { padding:var(--mz-card-padding); min-width:0; border:1px solid var(--mz-card-line); border-radius:var(--mz-card-radius); background:var(--mz-surface); }
.channel strong { color:var(--mz-heading); font-weight:600; }
.channel p { margin-top:8px; }
.channel .actions { margin-top:var(--mz-block-gap); }
.history-heading { margin:var(--mz-block-gap) 0 var(--mz-action-gap); }
.reminder-empty { --el-empty-padding:16px 0; --el-empty-description-margin-top:8px; background:var(--mz-surface); border-radius:var(--mz-card-radius); }
.reminders :deep(.el-alert) { margin:var(--mz-block-gap) 0; }
p, small, .compact-detail { font-size:14px; line-height:1.6; color:var(--mz-text); }
.warn { color:var(--mz-attention); }
.compact-detail { display:grid; margin-top:6px; overflow-wrap:anywhere; }
@media(max-width:760px) { .channel-grid { grid-template-columns:1fr; } }
</style>
