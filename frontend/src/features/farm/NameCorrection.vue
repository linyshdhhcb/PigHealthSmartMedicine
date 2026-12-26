<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, ref, watch } from 'vue'
import { ElButton, ElOption, ElSelect } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Search01Icon } from '@hugeicons/core-free-icons'
import type { Row } from '@/types/session'
import CorrectionDialog from './CorrectionDialog.vue'
const props=defineProps<{kind:'houses'|'pens'; rows:(Row & {house?:string})[]}>()
defineEmits<{saved:[id:string]}>()
const dialog=ref<InstanceType<typeof CorrectionDialog>>()
const selection=ref('')
const selected=computed(()=>props.rows.find(r=>r.id===selection.value))
watch(()=>props.kind,()=>{selection.value=''})
</script>
<template>
  <div class="mz-action-group name-correction">
    <ElSelect v-model="selection" filterable clearable aria-label="选择需要更正名称的记录"
      placeholder="按编码或名称查找">
      <template #prefix><HugeiconsIcon :icon="Search01Icon" :size="16" aria-hidden="true" /></template>
      <ElOption v-for="row in rows" :key="row.id" :value="row.id"
        :label="[row.code,row.house,row.name].filter(Boolean).join(' · ')"/>
    </ElSelect>
    <ElButton :icon="actionIcon.edit" :disabled="!selected"
      @click="selected && dialog?.open(kind==='houses'?'HOUSE':'PEN',selected.id,selected.code)">更正名称与历史</ElButton>
    <CorrectionDialog ref="dialog" @saved="$emit('saved',selection)"/>
  </div>
</template>
<style scoped>
.name-correction .el-select { width: min(320px, 100%); --el-border-color: var(--mz-control-accessible); }
@media (max-width: 500px) {
  .name-correction .el-select, .name-correction .el-button { width: 100%; }
}
</style>
