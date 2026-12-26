<script setup lang="ts">
import { ElAlert, ElDescriptions, ElDescriptionsItem, ElTable, ElTableColumn } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Database01Icon, Task01Icon } from '@hugeicons/core-free-icons'
import { time } from '@/shared/utils/format'
defineProps<{
  caseNo?: string
  house?: string
  asOf?: string
  changed?: boolean
  values: {
    reports: number
    urgent: number
    effective?: number
    effectiveUrgent?: number
    withdrawn?: number
    duplicate?: number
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
  <section class="mz-detail-block">
    <h3 class="mz-section-title"><HugeiconsIcon :icon="Database01Icon" :size="18" aria-hidden="true" />D1 · 业务快照</h3>
    <ElAlert v-if="changed" type="warning" title="病例已更新，请重新分析后再采纳" :closable="false" />
    <ElDescriptions class="mz-facts" :column="1" border label-width="96px">
      <ElDescriptionsItem v-if="caseNo" label="病例">{{ caseNo }} · 第 {{ values.round }} 轮</ElDescriptionsItem>
      <ElDescriptionsItem v-else label="统计范围">{{ house || '全部授权范围' }} · 近 {{ values.days }} 天</ElDescriptionsItem>
      <ElDescriptionsItem label="快照时间">{{ time(asOf || '') }}</ElDescriptionsItem>
    </ElDescriptions>
    <p class="mz-detail-note">按接收时间统计{{ caseNo ? '。' : '，每天按 24 小时滚动计算。' }}</p>
    <ElDescriptions class="mz-facts" :column="1" border label-width="132px">
      <ElDescriptionsItem :label="caseNo ? '关联上报' : '收到上报'">{{ values.reports }} 条</ElDescriptionsItem>
      <ElDescriptionsItem :label="caseNo ? '紧急' : '收到的紧急上报'">{{ values.urgent }} 条</ElDescriptionsItem>
      <template v-if="caseNo">
        <ElDescriptionsItem label="数量不详">{{ values.unknownCount }} 条</ElDescriptionsItem>
        <ElDescriptionsItem label="关联巡检">{{ values.inspectionReports }} 条</ElDescriptionsItem>
      </template>
      <template v-else>
        <template v-if="values.effective != null">
          <ElDescriptionsItem label="有效异常">{{ values.effective }} 条</ElDescriptionsItem>
          <ElDescriptionsItem label="有效异常中紧急">{{ values.effectiveUrgent }} 条</ElDescriptionsItem>
          <ElDescriptionsItem label="已撤销">{{ values.withdrawn }} 条</ElDescriptionsItem>
          <ElDescriptionsItem label="重复关联">{{ values.duplicate }} 条</ElDescriptionsItem>
        </template>
        <ElDescriptionsItem v-else label="有效异常">历史快照未区分撤销与重复</ElDescriptionsItem>
        <ElDescriptionsItem label="待接诊">{{ values.waiting }} 条</ElDescriptionsItem>
        <ElDescriptionsItem label="待分派">{{ values.unassigned }} 条</ElDescriptionsItem>
        <ElDescriptionsItem label="进入病例">{{ values.inCase }} 条</ElDescriptionsItem>
        <ElDescriptionsItem label="已关闭">{{ values.closed }} 条</ElDescriptionsItem>
      </template>
    </ElDescriptions>
    <h4 v-if="values.records" class="mz-section-title"><HugeiconsIcon :icon="Task01Icon" :size="18" aria-hidden="true" />关联上报明细</h4>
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
  </section>
</template>
