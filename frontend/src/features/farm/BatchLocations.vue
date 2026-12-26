<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Route01Icon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, ref, onMounted } from 'vue'
import {
  ElButton,
  ElAlert,
  ElDatePicker,
  ElEmpty,
  ElTimeline,
  ElTimelineItem,
  ElTag,
  ElSkeleton,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { type Row } from '@/types/session'
interface Position {
  eventId: string
  penId: string
  house: string
  pen: string
  type: string
  count: number
  delta: number
  fromAt: string
  toAt: string | null
  peerBatch?: string
  peerPen?: string
  correctsId?: string
}
const props = defineProps<{ batch: Row }>()
const emit = defineEmits<{ close: []; ledger: [id: string] }>()
const s = useSession()
const open = ref(true),
  loading = ref(false),
  error = ref(''),
  chosen = ref<Date | null>(null)
const at = ref(''),
  cursor = ref(''),
  items = ref<Position[]>([])
const total = computed(() => items.value.reduce((n, p) => n + p.count, 0))
const zone = Intl.DateTimeFormat().resolvedOptions().timeZone
const names: Record<string, string> = {
  IN: '入栏',
  OUT: '出栏',
  TRANSFER: '转栏',
  REGROUP: '拆并批次',
  CORRECTION: '盘点更正',
}
function local(value: string) {
  const time = new Date(value).toLocaleString('zh-CN', { hour12: false })
  const fraction = value.match(/\.([0-9]+)Z$/)?.[1]
  return fraction ? time + '.' + fraction : time
}
async function query(time = '', more = false) {
  if (loading.value) return
  loading.value = true
  error.value = ''
  if (!more) {
    items.value = []
    cursor.value = ''
    at.value = time
  }
  const params = new URLSearchParams()
  if (time) params.set('at', time)
  if (more) params.set('cursor', cursor.value)
  try {
    const page = await s.api<{ items: Position[]; nextCursor?: string }>(
      s.base + '/batches/' + props.batch.id + '/locations?' + params,
    )
    items.value = more ? [...items.value, ...page.items] : page.items
    cursor.value = page.nextCursor ?? ''
  } catch (e) {
    error.value = e instanceof Error ? e.message : '查询失败'
  } finally {
    loading.value = false
  }
}
function allLocations() {
  chosen.value = null
  query()
}
function selectedTime() {
  if (!chosen.value) return
  query(
    at.value && new Date(at.value).getTime() === chosen.value.getTime()
      ? at.value
      : chosen.value.toISOString(),
  )
}
function inspect(value: string) {
  chosen.value = new Date(value)
  query(value)
}
onMounted(() => query())
</script>
<template>
  <MzDrawer
    v-model="open"
    :title="batch.code + ' · 存栏轨迹'"
    size="min(100%, 620px)"
    @closed="emit('close')"
  >
    <div class="mz-action-group time-query">
      <ElDatePicker
        v-model="chosen"
        type="datetime"
        style="width:100%;min-width:0"
        placeholder="选择回查时刻"
        aria-label="回查时刻"
        :disabled="loading"
        :disabled-date="(date: Date) => date.getTime() > Date.now()"
      />
      <ElButton :icon="actionIcon.search" type="primary" :disabled="!chosen || loading" @click="selectedTime">查询存栏</ElButton>
      <ElButton :icon="actionIcon.list" :disabled="loading" @click="allLocations">全部轨迹</ElButton>
    </div>
    <p class="mz-detail-note">时间按 {{ zone }} 显示。区间含开始时刻，不含结束时刻。</p>
    <ElAlert v-if="error" type="error" :title="error" :closable="false" />
    <ElSkeleton v-if="loading && !items.length" animated :rows="6" />
    <template v-else-if="!error || items.length">
      <ElAlert
        v-if="at"
        class="query-result"
        type="info"
        :closable="false"
        :title="local(at) + ' · ' + items.length + ' 个栏位，共 ' + total + ' 头'"
      />
      <ElEmpty v-if="!items.length" :description="at ? '该时刻没有存栏' : '暂无存栏流水'" />
      <section v-else class="mz-detail-block">
        <h2 class="mz-section-title"><HugeiconsIcon :icon="Route01Icon" :size="18" aria-hidden="true" />{{ at ? '指定时刻存栏' : '栏位变动记录' }}</h2>
        <ElTimeline>
          <ElTimelineItem
            v-for="p in items"
            :key="p.eventId + p.penId"
            :timestamp="local(p.fromAt)"
            placement="top"
            :type="p.count ? 'primary' : 'info'"
          >
            <div class="mz-action-group">
              <strong>{{ p.house }} / {{ p.pen }}</strong>
              <ElTag :type="p.delta > 0 ? 'success' : 'warning'">{{ names[p.type] }} {{ p.delta > 0 ? '+' : '' }}{{ p.delta }}</ElTag>
            </div>
            <p v-if="p.peerBatch">{{ p.delta > 0 ? '来自' : '转至' }} {{ p.peerBatch }} / {{ p.peerPen }}</p>
            <p>存栏 {{ p.count }} 头　{{ p.count ? (p.toAt ? '持续至 ' + local(p.toAt) : '当前在栏') : '该栏已清零' }}</p>
            <small>流水　{{ p.eventId }}</small>
            <small v-if="p.correctsId">原流水　{{ p.correctsId }}</small>
            <div class="mz-action-group">
              <ElButton :icon="actionIcon.tracking" link type="primary" :disabled="loading" @click="emit('ledger', p.correctsId || p.eventId)">
                查看原单与更正入口
              </ElButton>
              <ElButton :icon="actionIcon.view" v-if="!at" link type="primary" :disabled="loading" @click="inspect(p.fromAt)">
                查看此时全部栏位
              </ElButton>
            </div>
          </ElTimelineItem>
        </ElTimeline>
      </section>
      <ElButton :icon="actionIcon.older" v-if="cursor" :loading="loading" @click="query('', true)">加载更早流水</ElButton>
    </template>
  </MzDrawer>
</template>
<style scoped>
.time-query {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
}
@media (max-width: 520px) {
  .time-query { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .time-query > :first-child { grid-column: 1 / -1; --el-input-height: 44px; }
}
.mz-detail-note {
  margin: var(--mz-block-gap) 0;
}
.query-result { margin-bottom: var(--mz-card-padding); }
small {
  color: var(--mz-muted);
  display: block;
  overflow-wrap: anywhere;
  user-select: all;
}
.el-timeline {
  padding-left: 6px;
  overflow-wrap: anywhere;
}
.el-timeline p {
  margin: 6px 0;
}
.el-timeline small + .mz-action-group {
  margin-top: var(--mz-action-gap);
}
</style>
