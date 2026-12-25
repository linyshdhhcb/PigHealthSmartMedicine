<script setup lang="ts">
import { ElAlert, ElDescriptions, ElDescriptionsItem, ElTable, ElTableColumn } from 'element-plus'
import { time } from '@/shared/utils/format'
defineProps<{
  caseNo?: string
  house?: string
  asOf?: string
  changed?: boolean
  values: {
    reports: number
    urgent: number
    days?: number
    waiting?: number
    unassigned?: number
    inCase?: number
    closed?: number
    round?: number
    unknownCount?: number
    inspectionReports?: number
    records?: { priority: string; affected?: number; observed?: number; received: string }[]
  }
}>()
</script>
<template>
  <h3>
    D1 ·
    {{
      caseNo
        ? '病例 ' + caseNo + ' · 第 ' + values.round + ' 轮'
        : (house || '全部授权范围') + ' · 近 ' + values.days + ' 天'
    }}
  </h3>
  <p>快照时间 {{ time(asOf || '') }} · 按接收时间统计</p>
  <ElAlert v-if="changed" type="warning" title="病例已更新，请重新分析后再采纳" :closable="false" />
  <ElDescriptions :column="2" border>
    <ElDescriptionsItem label="异常上报">{{ values.reports }} 条</ElDescriptionsItem>
    <ElDescriptionsItem label="紧急">{{ values.urgent }} 条</ElDescriptionsItem>
    <template v-if="caseNo">
      <ElDescriptionsItem label="数量不详">{{ values.unknownCount }} 条</ElDescriptionsItem>
      <ElDescriptionsItem label="关联巡检">{{ values.inspectionReports }} 条</ElDescriptionsItem>
    </template>
    <template v-else>
      <ElDescriptionsItem label="待接诊">{{ values.waiting }} 条</ElDescriptionsItem>
      <ElDescriptionsItem label="待分派">{{ values.unassigned }} 条</ElDescriptionsItem>
      <ElDescriptionsItem label="进入病例">{{ values.inCase }} 条</ElDescriptionsItem>
      <ElDescriptionsItem label="已关闭">{{ values.closed }} 条</ElDescriptionsItem>
    </template></ElDescriptions
  >
  <ElTable v-if="values.records" :data="values.records" max-height="270">
    <ElTableColumn label="接收时间" min-width="160"
      ><template #default="{ row }">{{ time(row.received) }}</template></ElTableColumn
    >
    <ElTableColumn label="影响头数" width="100"
      ><template #default="{ row }">{{ row.affected ?? '不详' }}</template></ElTableColumn
    >
    <ElTableColumn label="巡检头数" width="100"
      ><template #default="{ row }">{{ row.observed ?? '无' }}</template></ElTableColumn
    >
  </ElTable>
</template>
