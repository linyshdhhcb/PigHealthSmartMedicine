<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { onMounted, ref } from 'vue'
import { ElButton } from 'element-plus'
import 'element-plus/es/components/button/style/css'

const checking = ref(false)
const status = ref('正在连接服务…')

async function checkHealth() {
  checking.value = true
  try {
    const response = await fetch('/api/health', { signal: AbortSignal.timeout(5000) })
    const data = await response.json()
    if (!response.ok || data.service !== 'pighealth' || data.status !== 'UP') throw new Error()
    status.value = '后端服务已连接'
  } catch {
    status.value = '无法连接后端服务，请检查服务是否已启动'
  } finally {
    checking.value = false
  }
}

onMounted(checkHealth)
</script>

<template>
  <main class="grid min-h-screen place-items-center px-6">
    <section class="w-full max-w-xl">
      <p class="font-medium tracking-widest text-emerald-700">牧知 / V2</p>
      <h1 class="my-5 text-3xl font-semibold">生猪健康管理智慧医药系统</h1>
      <div class="flex flex-wrap items-center justify-between gap-4 border-t border-emerald-900/15 pt-5">
        <p role="status">{{ status }}</p>
        <ElButton :icon="actionIcon.retry" :disabled="checking" @click="checkHealth">重新检测</ElButton>
      </div>
    </section>
  </main>
</template>
