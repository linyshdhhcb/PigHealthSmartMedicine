<script setup lang="ts">
import { onMounted, onUnmounted, watch } from 'vue'
import { ElAlert, ElButton, ElCard, ElConfigProvider, ElSkeleton } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import LoginPanel from '@/features/auth/LoginPanel.vue'
import { useSession } from '@/stores/session'
import { lazyPanel } from './lazyPanel'

const s = useSession()
const loadWorkspace = () => import('./WorkspaceView.vue')
const WorkspaceView = lazyPanel(loadWorkspace)

// Capture before Element Plus handles the event, including in teleported forms.
// Only the input method matters. A keyboard-triggered click has no pointerdown.
function markInput(event: Event) {
  document.documentElement.toggleAttribute('data-mz-keyboard', event.type === 'keydown')
}
onMounted(() => {
  document.addEventListener('keydown', markInput, true)
  document.addEventListener('pointerdown', markInput, true)
})
onUnmounted(() => {
  document.removeEventListener('keydown', markInput, true)
  document.removeEventListener('pointerdown', markInput, true)
  document.documentElement.removeAttribute('data-mz-keyboard')
})

// Fetch only the static module during password verification. Business requests
// still require a verified identity and the workspace's current scope.
function prepareWorkspace() {
  void loadWorkspace().catch(() => { /* The mounted loader handles errors and retry. */ })
}
watch(() => s.me, (current, previous) => {
  if (!current && previous && location.hash.startsWith('#work/'))
    history.replaceState(history.state, '', location.pathname + location.search)
})
void s.restore()
</script>
<template>
  <ElConfigProvider :locale="zhCn">
    <main v-if="s.restoreState !== 'ready'" class="session-recovery" aria-live="polite">
      <ElCard shadow="never" class="session-recovery-card">
        <template v-if="s.restoreState === 'pending'">
          <p>正在恢复登录状态…</p>
          <ElSkeleton :rows="2" animated />
        </template>
        <template v-else>
          <ElAlert type="warning" title="暂时无法验证登录状态，请检查网络或后端服务。" :closable="false" />
          <ElButton type="primary" @click="s.restore()">重新验证</ElButton>
          <ElButton @click="s.run(() => s.logout())" :loading="s.busy">退出此浏览器</ElButton>
          <ElAlert v-if="s.error" :title="s.error" type="error" :closable="false" />
        </template>
      </ElCard>
    </main>
    <LoginPanel v-if="!s.me" v-show="s.restoreState === 'ready'" @signing-in="prepareWorkspace" />
    <WorkspaceView v-else />
  </ElConfigProvider>
</template>
<style scoped>
.session-recovery { min-height: 100dvh; display: grid; place-items: center; padding: 16px; background: var(--el-bg-color-page); }
.session-recovery-card { width: min(400px, 100%); }
.session-recovery-card p { margin-bottom: 16px; }
.session-recovery-card .el-alert { margin-bottom: 16px; }
</style>
