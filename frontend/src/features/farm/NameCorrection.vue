<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElButton, ElOption, ElSelect } from 'element-plus'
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
  <div class="mz-action-group">
    <ElSelect v-model="selection" filterable clearable aria-label="选择需要更正名称的记录"
      placeholder="按编码或名称查找" style="width:min(265px,100%)">
      <ElOption v-for="row in rows" :key="row.id" :value="row.id"
        :label="[row.code,row.house,row.name].filter(Boolean).join(' · ')"/>
    </ElSelect>
    <ElButton :disabled="!selected"
      @click="selected && dialog?.open(kind==='houses'?'HOUSE':'PEN',selected.id,selected.code)">更正名称与历史</ElButton>
    <CorrectionDialog ref="dialog" @saved="$emit('saved',selection)"/>
  </div>
</template>
