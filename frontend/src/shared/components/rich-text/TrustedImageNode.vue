<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed } from 'vue'
import { NodeViewWrapper } from '@tiptap/vue-3'
import type { NodeViewProps } from '@tiptap/core'
import { ElButton } from 'element-plus'
const props = defineProps<NodeViewProps>()
const url = computed(() => {
  const id = String(props.node.attrs.id)
  const images = props.extension.options.images
  const candidate = images.allowed(id) ? images.url(id) : undefined
  return typeof candidate === 'string' && candidate.startsWith('blob:') ? candidate : undefined
})
</script>
<template>
  <NodeViewWrapper as="span" class="mz-editor-trusted-image" :class="{selected: selected}" contenteditable="false">
    <img v-if="url" :src="url" :alt="node.attrs.alt || '文章配图'" />
    <span v-else class="missing">图片暂不可用</span>
    <span class="caption">{{ node.attrs.alt || '文章配图' }}<ElButton :icon="actionIcon.remove" v-if="editor.isEditable" size="small" text type="danger" @click.stop="deleteNode">移除图片</ElButton></span>
  </NodeViewWrapper>
</template>
<style scoped>
.mz-editor-trusted-image{display:block;max-width:100%;margin:12px 0;padding:8px;border:1px solid var(--mz-row-line);border-radius:8px;overflow:hidden}.mz-editor-trusted-image.selected{outline:2px solid var(--mz-primary)}img{display:block;max-width:100%;max-height:380px;object-fit:contain;margin:auto}.caption{display:flex;align-items:center;justify-content:space-between;gap:8px;font-size:12px;color:var(--mz-muted);overflow-wrap:anywhere}.missing{display:block;text-align:center;background:var(--mz-page);padding:24px;color:var(--mz-muted)}
</style>