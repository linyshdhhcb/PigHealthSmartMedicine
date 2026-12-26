<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElCard, ElSegmented, ElTable, ElTableColumn } from 'element-plus'
import { init, use, graphic, type ECharts } from 'echarts/core'
import { LineChart, PieChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, LegendComponent } from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'
import { useDemo } from './model'

use([LineChart, PieChart, GridComponent, TooltipComponent, LegendComponent, SVGRenderer])
defineProps<{ stats: boolean }>()
const demo = useDemo()
const period = ref('近 7 天')
const line = ref<HTMLElement>()
const ring = ref<HTMLElement>()
const distribution = [
  { name: '育肥猪', value: 568, itemStyle: { color: '#00ae87' } },
  { name: '保育猪', value: 346, itemStyle: { color: '#5293f4' } },
  { name: '仔猪', value: 244, itemStyle: { color: '#ffb347' } },
  { name: '母猪', value: 128, itemStyle: { color: '#9177e7' } },
]
const points = computed(() => {
  const days = period.value === '近 7 天' ? 7 : 14
  const nums = [6, 4, 7, 6, 9, 7, 5, 8, 5, 11, 6, 9, 4, demo.reports.length]
  const end = [
    4,
    3,
    5,
    4,
    6,
    5,
    4,
    6,
    3,
    7,
    3,
    6,
    2,
    demo.reports.filter((r) => r.state === '已结案').length,
  ]
  return nums.map((value, i) => ({ day: '12/' + (11 + i), value, end: end[i] })).slice(-days)
})
let trend: ECharts, pie: ECharts, resize: ResizeObserver
function draw() {
  const series = (name: string, key: 'value' | 'end', color: string) => ({
    name,
    type: 'line',
    smooth: 0.35,
    showSymbol: true,
    symbol: 'circle',
    symbolSize: 7,
    itemStyle: { color, borderColor: '#fff', borderWidth: 1.5 },
    lineStyle: { width: 2.7 },
    areaStyle: {
      color: new graphic.LinearGradient(0, 0, 0, 1, [
        { offset: 0, color: color + '44' },
        { offset: 1, color: color + '00' },
      ]),
    },
    data: points.value.map((p) => p[key]),
  })
  trend.setOption({
    grid: { top: 24, bottom: 26, left: 28, right: 20 },
    tooltip: { trigger: 'axis', confine: true },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: points.value.map((p) => p.day),
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: '#75858e', margin: 12 },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitNumber: 4,
      axisLabel: { color: '#75858e' },
      splitLine: { lineStyle: { color: '#e5ebef', type: 'dashed' } },
    },
    series: [series('新增异常', 'value', '#00a77e'), series('结案病例', 'end', '#5293f4')],
  })
}
onMounted(() => {
  trend = init(line.value!, undefined, { renderer: 'svg' })
  pie = init(ring.value!, undefined, { renderer: 'svg' })
  draw()
  pie.setOption({
    tooltip: { trigger: 'item', confine: true, formatter: '{b} {c} 头 · {d}%' },
    series: [
      {
        type: 'pie',
        radius: ['65%', '89%'],
        padAngle: 2,
        label: { show: false },
        data: distribution,
        itemStyle: { borderRadius: 4 },
      },
    ],
  })
  resize = new ResizeObserver(() => {
    trend.resize()
    pie.resize()
  })
  resize.observe(line.value!)
  resize.observe(ring.value!)
})
watch(points, draw)
onBeforeUnmount(() => {
  resize.disconnect()
  trend.dispose()
  pie.dispose()
})
</script>

<template>
  <section class="chart-grid">
    <ElCard shadow="never">
      <div class="section-title">
        <h2>异常与结案趋势</h2>
        <ElSegmented
          v-model="period"
          :options="['近 7 天', '近 14 天']"
          size="small"
          aria-label="统计周期"
        >
          <template #default="{ item }">
            <span class="mz-option-label"><component :is="actionIcon.plan" />{{ item }}</span>
          </template>
        </ElSegmented>
      </div>
      <div class="legend">
        <span><i style="background: #00a77e"></i>新增异常</span
        ><span><i style="background: #5293f4"></i>结案病例</span>
      </div>
      <div
        ref="line"
        class="trend"
        role="img"
        :aria-label="points.map((p) => p.day + '新增' + p.value + '结案' + p.end).join('，')"
      ></div>
    </ElCard>
    <ElCard shadow="never">
      <div class="section-title">
        <h2>猪群结构</h2>
        <span class="subtle">按生长阶段</span>
      </div>
      <div class="distribution">
        <div class="donut">
          <div ref="ring" class="structure-plot"></div>
          <div class="donut-text"><b>1,286</b><span>总存栏 / 头</span></div>
        </div>
        <div class="segments">
          <div v-for="part in distribution" :key="part.name">
            <i :style="{ background: part.itemStyle.color }"></i>{{ part.name }} <b>{{ part.value }}</b
            ><span>{{ ((part.value / 1286) * 100).toFixed(1) }}%</span>
          </div>
        </div>
      </div>
    </ElCard>
  </section>
  <ElCard v-if="stats" shadow="never">
    <h2>每日明细</h2>
    <ElTable :data="points">
      <ElTableColumn prop="day" label="日期" />
      <ElTableColumn prop="value" label="新增异常（条）" />
      <ElTableColumn prop="end" label="结案病例（例）" />
    </ElTable>
  </ElCard>
</template>
