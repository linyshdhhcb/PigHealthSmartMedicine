<script setup lang="ts">
import { computed } from 'vue'
import { richHtml } from './richText'
const props = defineProps<{ value?: string | null }>()
const html = computed(() => richHtml(props.value))
</script>
<template>
  <!-- Only the restricted Markdown renderer produces HTML; never pass API values to v-html. -->
  <div class="mz-rich-content" v-html="html"></div>
</template>
