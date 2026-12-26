<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElButton, ElSelect, ElOption, ElAlert } from 'element-plus'
import { useSession } from '@/stores/session'
import { err } from '@/shared/utils/format'
import { assignBatch, eligible, pending, type Candidate, type Revision } from './review-batch'

const props = defineProps<{ rows: Revision[] }>()
const emit = defineEmits<{ changed: [] }>()
const session = useSession()
const base = session.base
const options = computed(() => props.rows.filter(pending))
const selected = ref<string[]>([])
const people = ref<Candidate[]>([])
const reviewer = ref('')
const busy = ref(false)
const error = ref('')
const results = ref<string[]>([])
let snapshot: Revision[] = []
let alive = true
onUnmounted(() => { alive = false })
const current = () => alive && base === session.base
watch(selected, () => {
  reviewer.value = ''
  people.value = []
  error.value = ''
}, { flush: 'sync' })

async function check() {
  if (busy.value || !selected.value.length) return
  snapshot = options.value.filter(r => selected.value.includes(r.revisionId))
  if (snapshot.length !== selected.value.length) {
    error.value = '部分文档状态已变化，请清空后重新选择'
    return
  }
  busy.value = true
  results.value = []
  error.value = ''
  try {
    people.value = await eligible(snapshot, id => session.api<Candidate[]>(base + '/revisions/' + id + '/reviewers'), current)
    if (!people.value.length) error.value = '没有共同符合资格的复核人，请分组指派'
  } catch (e) {
    error.value = err(e)
  } finally {
    busy.value = false
  }
}

async function assign() {
  const reviewerId = reviewer.value
  if (busy.value || !people.value.some(p => p.id === reviewerId)) return
  busy.value = true
  const expiresAt = new Date(Date.now() + 48 * 3600000).toISOString()
  try {
    const report = await assignBatch(snapshot, () => current() ? props.rows : undefined,
      r => session.api(base + '/revisions/' + r.revisionId + '/review-assignments',
        'POST', { reviewerId, expiresAt }, r.revisionVersion), err)
    if (!current()) return
    selected.value = []
    results.value = report
    emit('changed')
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <section aria-label="批量指派复核">
    <div class="mz-action-group">
      <ElSelect v-model="selected" multiple filterable clearable collapse-tags :disabled="busy"
        aria-label="待复核文档" placeholder="选择待复核文档" style="width:min(100%,320px)">
        <ElOption v-for="r in options" :key="r.revisionId" :value="r.revisionId"
          :label="r.title + ' · V' + r.revision"/>
      </ElSelect>
      <ElButton :icon="actionIcon.verify" v-if="!people.length" :disabled="!selected.length" :loading="busy" @click="check">核对复核资格</ElButton>
      <template v-else>
        <ElSelect v-model="reviewer" filterable :disabled="busy" aria-label="共同复核人" placeholder="共同复核人" style="width:min(100%,215px)">
          <ElOption v-for="p in people" :key="p.id" :value="p.id" :label="p.login"/>
        </ElSelect>
        <ElButton :icon="actionIcon.send" :disabled="!reviewer" :loading="busy" @click="assign">指派 {{ selected.length }} 份 · 48 小时</ElButton>
      </template>
    </div>
    <ElAlert v-if="error" :title="error" type="warning" :closable="false"/>
    <div aria-live="polite"><p v-for="(result,i) in results" :key="i">{{ result }}</p></div>
  </section>
</template>
<style scoped>
section { margin: 12px 0; min-width: 0; overflow-wrap: anywhere }
.mz-action-group { flex-wrap: wrap; justify-content: flex-start }
</style>
