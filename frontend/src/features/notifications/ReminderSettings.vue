<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElAlert, ElButton, ElPopconfirm, ElTag } from 'element-plus'
import { useSession } from '@/stores/session'
import { time, err } from '@/shared/utils/format'
type Delivery = {
  id: string
  state: string
  attempt: number
  retries: number
  lastError: string | null
  createdAt: string
}
type Status = { configured: boolean; subscriptionId?: string; items?: Delivery[] }
const s = useSession(),
  url = '/me/reminders',
  data = ref<Status>(),
  busy = ref(false),
  error = ref('')
const states: Record<string, string> = {
  WAITING: '等待投递',
  SENDING: '投递中',
  SENT: '网关已接收',
  FAILED: '投递失败',
}
const reasons: Record<string, string> = {
  TEMPORARY: '网关繁忙',
  NETWORK: '连接异常',
  REJECTED: '网关拒绝',
  INTERRUPTED: '投递中断',
  LEASE_LIMIT: '投递超时',
}
async function sync(action?: string) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    if (action !== undefined) await s.api(url + action, 'POST', {})
    data.value = await s.api<Status>(url)
  } catch (e) {
    data.value = undefined
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
onMounted(() => sync())
</script>
<template>
  <section class="reminders">
    <div class="line">
      <strong>外部待办提醒</strong>
      <ElTag v-if="data" :type="data.subscriptionId ? 'success' : 'info'">{{
        data.subscriptionId ? '已订阅' : '未订阅'
      }}</ElTag>
      <ElButton link :loading="busy" @click="sync()">刷新提醒</ElButton>
    </div>
    <ElAlert v-if="error" :title="error" type="error" :closable="false" />
    <p>
      适用于此账号的所有空间。新待办只向组织网关发送账号标识和固定模板，详情需登录查看。退订不影响站内通知。
    </p>
    <p v-if="data && !data.configured">外部网关暂不可用。</p>
    <ElPopconfirm
      v-if="data?.subscriptionId"
      title="退订并取消尚未发送的提醒？"
      confirm-button-text="退订"
      cancel-button-text="返回"
      @confirm="sync('/' + data?.subscriptionId + '/stop')"
    >
      <template #reference><ElButton :disabled="busy">退订提醒</ElButton></template>
    </ElPopconfirm>
    <ElPopconfirm
      v-else-if="data?.configured"
      title="同意向组织网关发送账号标识和待办提醒？"
      confirm-button-text="同意订阅"
      cancel-button-text="返回"
      @confirm="sync('')"
    >
      <template #reference><ElButton type="primary" :disabled="busy">订阅提醒</ElButton></template>
    </ElPopconfirm>
    <template v-if="data?.items?.length">
      <p>近 24 小时内仍可办理的未读提醒 · 最多 30 条</p>
      <article v-for="item in data.items" :key="item.id">
        <div class="line">
          <ElTag :type="item.state === 'FAILED' ? 'danger' : 'info'">{{ states[item.state] }}</ElTag
          >{{ time(item.createdAt) }} · 已尝试 {{ item.attempt }} 次
          <span v-if="item.lastError">{{ reasons[item.lastError] }}</span>
          <ElButton
            v-if="item.state === 'FAILED' && item.retries < 3 && data.configured"
            :disabled="busy"
            @click="sync('/deliveries/' + item.id + '/retry')"
            >重试</ElButton
          >
        </div>
        <small>追踪号 {{ item.id }}</small>
      </article>
    </template>
  </section>
</template>
<style scoped>
.reminders {
  margin: 16px 0;
  padding: 16px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
  overflow-wrap: anywhere;
}
.line {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}
p,
article {
  font-size: 14px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
}
article {
  border-top: 1px solid var(--el-border-color);
  margin-top: 12px;
  padding-top: 10px;
}
</style>
