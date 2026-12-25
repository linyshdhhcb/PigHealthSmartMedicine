<script setup lang="ts">
import { ref,defineAsyncComponent } from 'vue'
import { ElRadioButton,ElRadioGroup } from 'element-plus'
import AdvancedAnalyticsPanel from './AdvancedAnalyticsPanel.vue'
const LegacyDailyTrends=defineAsyncComponent(()=>import('./LegacyDailyTrends.vue'))
const props=defineProps<{from:string;to:string;house:string}>()
const emit=defineEmits<{detail:[key:string,day:string]}>()
const mode=ref('advanced')
</script>
<template>
  <div class="analytics-views">
    <ElRadioGroup v-model="mode" aria-label="健康趋势分析视图">
      <ElRadioButton value="advanced">高级数据分析</ElRadioButton>
      <ElRadioButton value="legacy">每日趋势与明细</ElRadioButton>
    </ElRadioGroup>
    <AdvancedAnalyticsPanel v-if="mode==='advanced'" v-bind="props" />
    <LegacyDailyTrends v-else v-bind="props" @detail="(key,day)=>emit('detail',key,day)" />
  </div>
</template>
<style scoped>.analytics-views{display:flex;flex-direction:column;gap:12px;min-width:0}</style>
