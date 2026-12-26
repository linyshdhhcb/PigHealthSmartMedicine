<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ChartLineData01Icon } from '@hugeicons/core-free-icons'
import {
  ElCard,
  ElAlert,
  ElButton,
  ElRadioGroup,
  ElRadioButton,
  ElTable,
  ElTableColumn,
  ElPagination,
} from 'element-plus'
import { init, use, type ECharts } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { CanvasRenderer } from 'echarts/renderers'
import { LegendComponent, GridComponent, TooltipComponent, DataZoomComponent } from 'echarts/components'
import ReportExport from './ReportExport.vue'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
use([LineChart, CanvasRenderer, LegendComponent, GridComponent, TooltipComponent, DataZoomComponent])
type Point = {
  day: string
  due: number
  timely: number
  received: number
  accepted: number
  median: number | null
  p90: number | null
  reviews: number
  overdue: number
}
const props = defineProps<{ from: string; to: string; house: string }>()
const emit = defineEmits<{ detail: [key: string, day: string] }>()
const s = useSession(),
  host = ref<HTMLDivElement>(),
  items = ref<Point[]>([]),
  page = ref(1),
  mode = ref('巡检'),
  error = ref(''),
  asOf = ref('')
let chart: ECharts | undefined, observer: ResizeObserver | undefined
const rows = computed(() => items.value.slice((page.value - 1) * 10, page.value * 10))
const groups: Record<string, [string, keyof Point][]> = {
  巡检: [
    ['到期', 'due'],
    ['按时', 'timely'],
  ],
  异常: [
    ['上报', 'received'],
    ['已接诊', 'accepted'],
  ],
  耗时: [
    ['中位秒', 'median'],
    ['P90 秒', 'p90'],
  ],
  复查: [
    ['待复查', 'reviews'],
    ['逾期', 'overdue'],
  ],
}
function render() {
  chart?.setOption(
    {
      color: ['#087863', '#d27720'],
      tooltip: { trigger: 'axis' },
      legend: { top: 0 },
      grid: { left: 12, right: 16, bottom: 48, top: 44, containLabel: true },
      xAxis: {
        type: 'category',
        data: items.value.map((p) => p.day),
        axisLabel: { formatter: (d: string) => d.slice(5) },
      },
      yAxis: { type: 'value', minInterval: mode.value === '耗时' ? undefined : 1 },
      dataZoom: [{ type: 'slider', height: 18, bottom: 8 }],
      series: groups[mode.value]!.map(([name, k]) => ({
        type: 'line',
        name,
        data: items.value.map((p) => p[k]),
        showSymbol: items.value.length < 40,
      })),
    },
    true,
  )
}
watch(mode, render)
onMounted(async () => {
  if (!host.value) return
  chart = init(host.value)
  observer = new ResizeObserver(() => chart?.resize())
  observer.observe(host.value)
  const q = new URLSearchParams({ from: props.from, to: props.to })
  if (props.house) q.set('houseId', props.house)
  try {
    const result = await s.api<{ items: Point[]; asOf: string }>(s.base + '/reports/trends?' + q)
    items.value = result.items
    asOf.value = result.asOf
    render()
  } catch (e) {
    error.value = err(e)
  }
})
onUnmounted(() => {
  observer?.disconnect()
  chart?.dispose()
  chart = undefined
})
</script>
<template>
  <ElCard shadow="never" class="mz-list-surface">
    <div class="mz-action-group tools">
      <h3 class="mz-section-title"><HugeiconsIcon :icon="ChartLineData01Icon" :size="18" aria-hidden="true" />按日统计</h3>
      <ElRadioGroup v-model="mode">
        <ElRadioButton v-for="(_, name) in groups" :key="name" :value="name">
          <span class="mz-option-label"><component :is="actionIcon.byLabel(name)" />{{ name }}</span>
        </ElRadioButton>
      </ElRadioGroup>
      <ReportExport v-if="asOf" :filters="{ trends: { from, to, houseId: house || null } }" />
    </div>
    <ElAlert v-if="error" :title="error" type="error" />
    <div
      ref="host"
      style="height: 250px; width: 100%"
      role="img"
      :aria-label="mode + '每日趋势，下方可查看明细'"
    ></div>
    <p v-if="asOf" class="mz-detail-note">
      截至 {{ time(asOf) }} · 按猪场当地日分组。复查按当前待复查病例的截止日统计。耗时仅计已接诊异常。
    </p>
    <ElTable :data="rows">
      <ElTableColumn prop="day" label="日期" width="104" fixed />
      <ElTableColumn label="按时 / 到期" min-width="172"
        ><template #default="{ row }"
          ><ElButton :icon="actionIcon.audit" link type="primary" @click="emit('detail', 'inspections', row.day)"
            >{{ row.timely }} / {{ row.due }}
            {{ row.due ? ' · ' + Math.round((100 * row.timely) / row.due) + '%' : '' }}</ElButton
          ></template
        ></ElTableColumn
      >
      <ElTableColumn label="已接诊 / 上报" min-width="110"
        ><template #default="{ row }"
          ><ElButton :icon="actionIcon.enter" link type="primary" @click="emit('detail', 'acceptance', row.day)"
            >{{ row.accepted }} / {{ row.received }}</ElButton
          ></template
        ></ElTableColumn
      >
      <ElTableColumn label="中位 / P90 秒" min-width="140"
        ><template #default="{ row }"
          >{{ row.median ?? '—' }} / {{ row.p90 ?? '—' }}</template
        ></ElTableColumn
      >
      <ElTableColumn label="逾期 / 待复查" min-width="108"
        ><template #default="{ row }"
          ><ElButton :icon="actionIcon.history" link type="primary" @click="emit('detail', 'review-dates', row.day)"
            >{{ row.overdue }} / {{ row.reviews }}</ElButton
          ></template
        ></ElTableColumn
      >
    </ElTable>
    <ElPagination
      v-model:current-page="page"
      hide-on-single-page
      layout="prev,pager,next"
      :pager-count="5"
      :total="items.length"
    />
  </ElCard>
</template>
<style scoped>
.tools { justify-content: space-between; }
.tools, .mz-detail-note { margin-bottom:var(--mz-block-gap); }
.el-pagination { margin-top:var(--mz-block-gap); justify-content:flex-end; }
@media(max-width:600px){ .el-pagination { justify-content:center; } }
</style>
