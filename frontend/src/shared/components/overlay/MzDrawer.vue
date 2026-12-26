<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElDrawer, type DrawerProps } from 'element-plus'
import type { FileViewIcon } from '@hugeicons/core-free-icons'
import OverlayHeader from './OverlayHeader.vue'

defineOptions({ inheritAttrs: false })
const visible = defineModel<boolean>({ required: true })
withDefaults(defineProps<{
  title?: string
  titleIcon?: typeof FileViewIcon
  size?: string | number
  appendToBody?: boolean
  headerAriaLevel?: string
  modalClass?: DrawerProps['modalClass']
}>(), {
  size: '30%', appendToBody: true
})
const maximized = ref(false)
watch(visible, value => { if (value) maximized.value = false })
</script>

<template>
  <ElDrawer v-bind="$attrs" v-model="visible" :title="title" :header-aria-level="headerAriaLevel"
    :modal-class="['mz-drawer-mask', modalClass]"
    :append-to-body="appendToBody" :size="maximized ? '100%' : size"
    :class="['mz-overlay-drawer', { 'mz-overlay-maximized': maximized }]">
    <template #header="header">
      <OverlayHeader :title="title" :title-icon="titleIcon" :title-id="header.titleId" :title-class="header.titleClass"
        :maximized="maximized" :aria-level="headerAriaLevel" @toggle="maximized = !maximized">
        <template v-if="$slots.header" #default><slot name="header" v-bind="header"/></template>
      </OverlayHeader>
    </template>
    <slot/>
    <template v-if="$slots.footer" #footer><slot name="footer"/></template>
  </ElDrawer>
</template>
