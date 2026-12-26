<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Alert02Icon, BookOpen01Icon, Clock01Icon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { ref } from 'vue'
import {
  ElButton,
  ElInput,
  ElDescriptions,
  ElDescriptionsItem,
  ElRadioGroup,
  ElRadioButton,
  ElEmpty,
  ElTag,
  ElAlert,
  ElMessage,
  ElPopconfirm,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
type Failure = {
  id: string
  attempt: number
  errorCode: string
  rowVersion?: number
  scope?: 'PUBLIC' | 'PRIVATE'
  retryable: boolean
  failedAt?: string
}
const s = useSession()
const open = ref(false),
  busy = ref(false),
  error = ref(''),
  kind = ref('DOCUMENT'),
  trace = ref(''),
  page = ref(1),
  more = ref(false),
  items = ref<Failure[]>([])
const reasons: Record<string, string> = {
  FARM_FROZEN: '猪场冻结时已中止',
  WORKER_LOST: '处理进程中断',
  TIMEOUT: '任务超时',
  PROCESS_FAILED: '处理失败',
  INVALID_ARTIFACT: '产物校验失败',
  DIGEST_MISMATCH: '文件摘要不一致',
  STORAGE_OFFLINE: '存储不可用',
  NETWORK: '网络异常',
  TEMPORARY: '网关繁忙',
  REJECTED: '网关拒绝',
  LEASE_LIMIT: '投递超时',
  INTERRUPTED: '投递中断',
  UNKNOWN: '接收结果未知，不可重试',
  OTHER: '其他错误',
}
async function load(n = 1, retry?: Failure) {
  if (busy.value) return
  open.value = true
  error.value = ''
  busy.value = true
  try {
    const q = new URLSearchParams({ kind: kind.value, page: String(n) })
    if (trace.value) {
      if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(trace.value)) {
        error.value = '请输入完整的任务编号'
        items.value = []
        more.value = false
        return
      }
      q.set('id', trace.value)
    }
    if (retry) {
      const document = kind.value === 'DOCUMENT'
      await s.api(
        '/platform/' + (document ? 'index-jobs' : 'failures') + '/' + retry.id + '/retry',
        'POST',
        {},
        retry.rowVersion,
      )
      ElMessage.success('已提交重试')
    }
    const result = await s.api<{ items: Failure[]; hasMore: boolean }>('/platform/failures?' + q)
    page.value = n
    more.value = result.hasMore
    items.value = result.items
  } catch (e) {
    items.value = []
    more.value = false
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
function change() {
  trace.value = ''
  load()
}
</script>
<template>
  <ElButton :icon="actionIcon.warning" @click="load()">失败任务</ElButton>
  <MzDrawer v-model="open" title="失败任务" :title-icon="Alert02Icon" append-to-body size="min(580px,100%)" destroy-on-close>
    <section class="mz-detail-stack">
      <ElRadioGroup v-model="kind" :disabled="busy" @change="change"
        ><ElRadioButton value="DOCUMENT"><span class="mz-option-label"><component :is="actionIcon.book" />知识入库</span></ElRadioButton
        ><ElRadioButton value="REMINDER"><span class="mz-option-label"><component :is="actionIcon.bell" />外部提醒</span></ElRadioButton></ElRadioGroup
      >
      <p class="mz-detail-note">
        {{
          kind === 'DOCUMENT'
            ? '仅列出最新尝试失败的任务。私有资料由所属猪场处理。'
            : '重试前再次检查接收授权和待办状态，退订后停止投递。'
        }}
      </p>
      <div class="controls">
        <ElInput
          v-model.trim="trace"
          clearable
          :disabled="busy"
          placeholder="完整任务编号"
          aria-label="完整任务编号"
          @keyup.enter="load()"
          @clear="load()"
        /><ElButton :icon="actionIcon.search" type="primary" :loading="busy" @click="load()">查询</ElButton>
      </div>
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
      <ElEmpty v-else-if="!busy && !items.length" description="没有匹配的失败任务" />
      <article v-for="item in items" :key="item.id" class="mz-detail-block">
        <div class="mz-action-group">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="item.scope ? BookOpen01Icon : Clock01Icon" :size="18" aria-hidden="true" />{{
            item.scope === 'PRIVATE' ? '私有库' : item.scope === 'PUBLIC' ? '公共库' : '外部提醒'
          }}</h3>
          <ElTag type="danger">{{ reasons[item.errorCode] }}</ElTag>
          <ElPopconfirm
            v-if="item.retryable"
            title="确认重新提交此任务？"
            :width="230"
            confirm-button-text="确定重试"
            cancel-button-text="取消"
            @confirm="load(1, item)"
            ><template #reference
              ><ElButton :icon="actionIcon.retry" :disabled="busy" link type="primary">重试</ElButton></template
            >
            <template #actions="{ confirm, cancel }">
              <ElButton :icon="actionIcon.cancel" size="small" @click="cancel">取消</ElButton>
              <ElButton :icon="actionIcon.retry" type="primary" size="small" @click="confirm">确定重试</ElButton>
            </template>
          </ElPopconfirm>
        </div>
        <ElDescriptions class="mz-facts" border :column="1" label-width="94px">
          <ElDescriptionsItem label="失败时间">{{ item.failedAt ? time(item.failedAt) : '未记录时间' }}</ElDescriptionsItem>
          <ElDescriptionsItem label="尝试次数">第 {{ item.attempt }} 次</ElDescriptionsItem>
          <ElDescriptionsItem label="错误码"><code>{{ item.errorCode }}</code></ElDescriptionsItem>
          <ElDescriptionsItem label="任务编号"><code>{{ item.id }}</code></ElDescriptionsItem>
        </ElDescriptions>
      </article>
      <footer v-if="page > 1 || more">
        <ElButton :icon="actionIcon.prev" :disabled="busy || page === 1" @click="load(page - 1)">上一页</ElButton> 第
        {{ page }} 页 <ElButton :icon="actionIcon.next" :disabled="busy || !more" @click="load(page + 1)">下一页</ElButton>
      </footer>
    </section>
  </MzDrawer>
</template>
<style scoped>
.controls { display: flex; align-items: center; gap: 12px; }
footer { padding-top: 16px; border-top: 1px solid var(--mz-control-line); }
code {
  font-size: 13px;
}
</style>
