<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref,defineAsyncComponent } from 'vue'
import { ElRadioButton,ElRadioGroup } from 'element-plus'
import AdvancedAnalyticsPanel from './AdvancedAnalyticsPanel.vue'
const LegacyDailyTrends=defineAsyncComponent(()=>import('./LegacyDailyTrends.vue'))
const props=defineProps<{from:string;to:string;house:string}>()
const emit=defineEmits<{detail:[key:string,day:string]}>()
const mode=ref('advanced')
</script>
<template>
  <div class="mz-list-page analytics-views">
    <ElRadioGroup v-model="mode" aria-label="健康趋势分析视图">
      <ElRadioButton value="advanced"><span class="mz-option-label"><component :is="actionIcon.chart" />高级数据分析</span></ElRadioButton>
      <ElRadioButton value="legacy"><span class="mz-option-label"><component :is="actionIcon.plan" />每日趋势与明细</span></ElRadioButton>
    </ElRadioGroup>
    <AdvancedAnalyticsPanel v-if="mode==='advanced'" v-bind="props" />
    <LegacyDailyTrends v-else v-bind="props" @detail="(key,day)=>emit('detail',key,day)" />
  </div>
</template>
<style scoped>
@media(max-width:760px) {
  .analytics-views :deep(.el-radio-button__inner) {
    display:inline-flex;
    align-items:center;
    min-height:44px;
    padding-inline:6px;
  }
}
</style>
