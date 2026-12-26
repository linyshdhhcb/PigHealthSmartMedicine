<script setup lang="ts">
import { ElDescriptions, ElDescriptionsItem } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { QuoteUpIcon } from '@hugeicons/core-free-icons'

defineProps<{ citation: { retrieval?: string; ordinal: number; ranges: string; body: string } }>()
const channels: Record<string, string> = {
  BM25: '关键词命中',
  VECTOR: '向量命中',
  BOTH: '关键词与向量均命中',
}
function locations(raw: string) {
  return (JSON.parse(raw) as { pdfPage?: number; markdownStart: number; markdownEnd: number }[])
    .map((r) =>
      r.pdfPage ? '第 ' + r.pdfPage + ' 页' : '清洗正文 ' + r.markdownStart + '–' + r.markdownEnd,
    )
    .join('、')
}
</script>

<template>
  <section class="mz-detail-block">
    <ElDescriptions class="mz-facts" :column="1" border label-width="96px">
      <ElDescriptionsItem v-if="channels[citation.retrieval || '']" label="检索方式">
        {{ channels[citation.retrieval || ''] }}
      </ElDescriptionsItem>
      <ElDescriptionsItem label="资料分块">{{ citation.ordinal + 1 }}</ElDescriptionsItem>
      <ElDescriptionsItem label="原文位置">{{ locations(citation.ranges) }}</ElDescriptionsItem>
    </ElDescriptions>
    <h4 class="mz-section-title"><HugeiconsIcon :icon="QuoteUpIcon" :size="18" aria-hidden="true" />原文摘录</h4>
    <p>{{ citation.body }}</p>
  </section>
</template>

<style scoped>
p { white-space:pre-wrap; overflow-wrap:anywhere; line-height:1.8; font-size:14px; color:var(--mz-text); }
</style>
