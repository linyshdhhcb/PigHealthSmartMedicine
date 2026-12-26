<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElDialog, type DialogProps } from 'element-plus'
import { Task01Icon } from '@hugeicons/core-free-icons'
import OverlayHeader from './OverlayHeader.vue'

defineOptions({ inheritAttrs: false })
const visible = defineModel<boolean>({ required: true })
withDefaults(defineProps<{
  title?: string
  titleIcon?: typeof Task01Icon
  appendToBody?: boolean
  headerAriaLevel?: string
  modalClass?: DialogProps['modalClass']
}>(), { appendToBody: true })
const maximized = ref(false)
watch(visible, value => { if (value) maximized.value = false })
</script>

<template>
  <ElDialog transition="mz-dialog" v-bind="$attrs" v-model="visible" :title="title" :header-aria-level="headerAriaLevel"
    :modal-class="['mz-dialog-mask', modalClass]"
    :append-to-body="appendToBody" :fullscreen="maximized"
    :class="['mz-overlay-dialog', { 'mz-overlay-maximized': maximized }]">
    <template #header="header">
      <OverlayHeader :title="title" :title-icon="titleIcon || Task01Icon" :title-id="header.titleId" :title-class="header.titleClass"
        :maximized="maximized" :aria-level="headerAriaLevel" @toggle="maximized = !maximized">
        <template v-if="$slots.header" #default><slot name="header" v-bind="header"/></template>
      </OverlayHeader>
    </template>
    <slot/>
    <template v-if="$slots.footer" #footer><slot name="footer"/></template>
  </ElDialog>
</template>
