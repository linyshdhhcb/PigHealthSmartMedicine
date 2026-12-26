<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { nextTick, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElAlert, ElButton, ElCard, ElConfigProvider, ElSkeleton } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import LoginPanel from '@/features/auth/LoginPanel.vue'
import { useSession } from '@/stores/session'
import { lazyPanel } from './lazyPanel'

const s = useSession()
const route = useRoute()
const router = useRouter()
document.title = '牧知 · 生猪健康管理'
watch(() => [s.me, s.restoreState, route.path], () => {
  if (!s.me || s.restoreState !== 'ready' || route.path === '/workspace') return
  const staff = s.me.user.admin || s.me.spaces.length > 0
  void router.replace(route.query.next === 'ask' ? '/ask' : staff ? '/workspace' : '/')
}, { immediate: true })
const loadWorkspace = () => import('./WorkspaceView.vue')
const WorkspaceView = lazyPanel(loadWorkspace)

// Hiding a teleported overlay drops browser focus. Restore it only if the
// original control survived the workspace's identity and scope checks.
let overlayFocus: HTMLElement | undefined
function protectHiddenOverlay(event: KeyboardEvent) {
  // Element Plus listens on document even while the focused panel is hidden.
  if (event.key === 'Escape') event.stopPropagation()
}
watch(() => s.restoreState, async (state, _, onCleanup) => {
  if (state !== 'ready') {
    document.addEventListener('keydown', protectHiddenOverlay, true)
    onCleanup(() => document.removeEventListener('keydown', protectHiddenOverlay, true))
  }
  if (state === 'pending') {
    const active = document.activeElement
    if (active instanceof HTMLElement && active.closest('.mz-dialog-mask, .mz-drawer-mask'))
      overlayFocus = active
  } else if (state === 'ready' && overlayFocus) {
    const target = overlayFocus
    overlayFocus = undefined
    await nextTick()
    if (target.isConnected) target.focus({ preventScroll: true })
  }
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
          <ElButton :icon="actionIcon.retry" type="primary" autofocus @click="s.restore()">重新验证</ElButton>
          <ElButton :icon="actionIcon.logout" @click="s.run(() => s.logout())" :loading="s.busy">退出此浏览器</ElButton>
          <ElAlert v-if="s.error" :title="s.error" type="error" :closable="false" />
        </template>
      </ElCard>
    </main>
    <LoginPanel v-if="!s.me" :key="route.path" :registering="route.path === '/register'" v-show="s.restoreState === 'ready'" @signing-in="prepareWorkspace" />
    <WorkspaceView v-else-if="route.path === '/workspace'" />
  </ElConfigProvider>
</template>
<style scoped>
.session-recovery { min-height: 100dvh; display: grid; place-items: center; padding: 16px; background: var(--el-bg-color-page); }
.session-recovery-card { width: min(400px, 100%); }
.session-recovery-card p { margin-bottom: 16px; }
.session-recovery-card .el-alert { margin-bottom: 16px; }
</style>
