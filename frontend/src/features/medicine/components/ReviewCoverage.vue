<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref, watch } from 'vue'
import { ElAlert, ElButton } from 'element-plus'
import { useSession } from '@/stores/session'

type Coverage = { house: string; pen: string; pending: number; candidateAvailable: boolean }
const session = useSession()
const records = ref<Coverage[]>([])
const busy = ref(false)
const failed = ref(false)
const refresh = ref(0)

watch(() => [session.base, session.me?.user.sessionId, session.me?.user.contextVersion,
    session.manager, refresh.value], async (_, __, cleanup) => {
  let active = true
  cleanup(() => { active = false })
  records.value = []
  busy.value = failed.value = false
  if (!session.farm || !session.manager) return
  busy.value = true
  try {
    const next = await session.api<Coverage[]>(session.base + '/prescriptions/review-coverage')
    if (active) records.value = next
  } catch {
    if (active) failed.value = true
  } finally {
    if (active) busy.value = false
  }
}, { immediate: true })
</script>

<template>
  <ElAlert v-if="failed || records.length || busy" :closable="false"
    :type="failed ? 'error' : busy ? 'info' : 'warning'"
    :title="failed ? '复核人员需求加载失败' : busy ? '核对复核人员需求中' : '待指定独立复核兽医'">
    <div v-for="(row, index) in records" :key="index">
      {{ row.house }} · {{ row.pen }} · {{ row.pending }} 项待指定
      {{ row.candidateAvailable ? '已有候选人，请提醒开方兽医选择。' : '请核对本栏兽医资质及责任区，补齐后由开方兽医指定。' }}
    </div>
    <ElButton :icon="actionIcon.refresh" link type="primary" :loading="busy" @click="refresh++">刷新复核需求</ElButton>
  </ElAlert>
</template>
