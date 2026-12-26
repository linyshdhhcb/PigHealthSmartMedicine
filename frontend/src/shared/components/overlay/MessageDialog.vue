<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref } from 'vue'
import { ElAlert, ElButton, ElForm, ElFormItem, ElInput } from 'element-plus'
import { messageDismissal, validateMessageInput, type MessageOptions } from './message-options'
import MzDialog from './MzDialog.vue'

const props = defineProps<{ message: string; title: string; options: MessageOptions; prompt: boolean }>()
const emit = defineEmits<{ confirm: [value: string]; cancel: [reason: 'cancel' | 'close']; closed: [] }>()
const visible = ref(true)
const value = ref('')
const error = ref('')
const input = ref<InstanceType<typeof ElInput>>()
let settled = false
function confirm() {
  if (props.prompt) {
    error.value = validateMessageInput(value.value, props.options)
    if (error.value) {
      input.value?.focus()
      return
    }
  }
  settled = true
  visible.value = false
  emit('confirm', value.value)
}
function cancel(explicit = false) {
  if (settled) return
  settled = true
  visible.value = false
  emit('cancel', messageDismissal(explicit, props.options))
}
</script>

<template>
  <MzDialog v-model="visible" :title="title" width="min(94vw,420px)" align-center
    @opened="prompt && input?.focus()" @close="cancel()" @closed="$emit('closed')">
    <ElAlert v-if="options.type" :title="message" :type="options.type" :closable="false" show-icon/>
    <p v-else class="mz-message-text">{{ message }}</p>
    <ElForm v-if="prompt" class="mz-message-form" @submit.prevent="confirm">
      <ElFormItem :error="error">
        <ElInput ref="input" v-model="value" :type="options.inputType || 'text'" :placeholder="options.inputPlaceholder"
          aria-label="输入内容" @input="error = ''"/>
      </ElFormItem>
    </ElForm>
    <template #footer>
      <ElButton :icon="actionIcon.cancel" @click="cancel(true)">{{ options.cancelButtonText || '取消' }}</ElButton>
      <ElButton :icon="actionIcon.check" type="primary" @click="confirm">{{ options.confirmButtonText || '确定' }}</ElButton>
    </template>
  </MzDialog>
</template>
