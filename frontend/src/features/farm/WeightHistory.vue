<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref, onMounted, onUnmounted } from 'vue'
import { ElButton, ElTable, ElTableColumn } from 'element-plus'
import { time } from '@/shared/utils/format'
import { init, use, type ECharts } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])
type Point = {id:string; measuredAt:string; kg:number; pen:string; house:string}
const props = defineProps<{ points: Point[]; editable?:boolean; compact?: boolean }>()
defineEmits<{correct:[point:Point]}>()
const host = ref<HTMLElement>()
let chart: ECharts | undefined
const observer = new ResizeObserver(() => chart?.resize())
onMounted(() => {
  if (!host.value) return
  chart = init(host.value)
  chart.setOption({
    animation: false,
    grid: { top: 24, left: 18, right: 20, bottom: 10, containLabel: true },
    xAxis: {type:'time', axisLabel:{hideOverlap:true}},
    yAxis: {type:'value',name:'kg',scale:true},
    tooltip: {trigger:'axis',renderMode:'richText'},
    series: [{ type:'line', color:'#12846c',
      data: [...props.points].reverse().map(p=>[Date.parse(p.measuredAt),p.kg]) }],
  })
  observer.observe(host.value)
})
onUnmounted(() => { observer.disconnect(); chart?.dispose() })
</script>
<template>
  <div v-if="points.length>1" ref="host" style="height:210px" aria-label="可见称重趋势，详细数据见下表"/>
  <ElTable :data="points" max-height="320" empty-text="暂无可见称重记录">
    <ElTableColumn :label="compact ? '体重与登记信息' : '登记时间'" min-width="150">
      <template #default="{row}">
        <div v-if="compact"><strong>{{ row.kg }} kg</strong> · {{ row.house }} / {{ row.pen }}</div>
        {{ time(row.measuredAt) }}
      </template>
    </ElTableColumn>
    <ElTableColumn v-if="!compact" prop="kg" label="体重 (kg)" min-width="108"/>
    <ElTableColumn v-if="!compact" label="登记位置" min-width="122">
      <template #default="{row}">{{row.house}} · {{row.pen}}</template>
    </ElTableColumn>
    <ElTableColumn v-if="editable" label="操作" width="130">
      <template #default="{row}"><ElButton :icon="actionIcon.edit" link type="primary" @click="$emit('correct',row as Point)">更正与历史</ElButton></template>
    </ElTableColumn>
  </ElTable>
</template>
