<script setup lang="ts">
import { ElButton, ElTooltip } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { MaximizeScreenIcon, MinimizeScreenIcon } from '@hugeicons/core-free-icons'

defineProps<{ title?: string; titleId: string; titleClass: string; maximized: boolean; ariaLevel?: string }>()
defineEmits<{ toggle: [] }>()
</script>

<template>
  <div class="mz-overlay-heading">
    <div class="mz-overlay-title">
      <slot><span :id="titleId" :class="titleClass" role="heading" :aria-level="ariaLevel || '2'">{{ title }}</span></slot>
    </div>
    <ElTooltip :content="maximized ? '还原窗口' : '全屏'" placement="bottom" :show-after="300">
      <ElButton text class="mz-overlay-expand mz-press" :aria-label="maximized ? '还原窗口' : '全屏'"
        :aria-pressed="maximized" @pointerdown.stop @mousedown.stop @click.stop="$emit('toggle')">
        <HugeiconsIcon :key="maximized ? 'restore' : 'expand'" class="mz-reveal"
          :icon="maximized ? MinimizeScreenIcon : MaximizeScreenIcon" :size="20" aria-hidden="true"/>
      </ElButton>
    </ElTooltip>
  </div>
</template>
