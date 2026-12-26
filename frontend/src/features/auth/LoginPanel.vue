<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElCard, ElForm, ElFormItem, ElInput, ElButton, ElAlert, ElMessage } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  ArrowRight02Icon, Key01Icon, Moon02Icon, PauseIcon, PlayIcon, SquareLock02Icon,
  Sun03Icon, UserIcon, ViewIcon, ViewOffIcon,
} from '@hugeicons/core-free-icons'
import { useSession } from '@/stores/session'
import FarmScene from '@/features/auth/components/FarmScene.vue'

const props = defineProps<{ registering?: boolean }>()
const router = useRouter()
const route = useRoute()
const emit = defineEmits<{ signingIn: [] }>()
const s = useSession()
s.error = ''
const confirmation = ref('')
const paused = ref(false)
const swapScene = ref(false)
const reset = ref(false),
  name = ref(''),
  password = ref(''),
  challenge = ref('')
function toggle() {
  reset.value = !reset.value
  password.value = ''
  challenge.value = ''
  s.error = ''
}
function submit() {
  s.run(async () => {
    if (reset.value) {
      await s.api('/auth/password-resets', 'POST', {
        challenge: challenge.value,
        newPassword: password.value,
      })
      toggle()
      ElMessage.success('密码已设置，请登录')
    } else {
      if (props.registering) {
        if (password.value !== confirmation.value) throw new Error('两次输入的密码不一致')
        await s.api('/auth/registrations', 'POST', { login: name.value, password: password.value })
        confirmation.value = ''
        ElMessage.success('普通账号已创建')
        try {
          await s.login(name.value, password.value)
        } catch {
          await router.replace({ path: '/login', query: route.query.next === 'ask' ? { next: 'ask' } : {} })
          throw new Error('账号已创建，请使用新账号登录')
        }
        return
      }
      emit('signingIn')
      await s.login(name.value, password.value)
    }
  })
}
</script>
<template>
  <main class="sign-in" :class="{ 'swap-scene': swapScene }">
    <header>
      <RouterLink to="/" aria-label="返回牧知首页">
        <h1><img src="/brand/pig.webp" width="48" height="48" alt="" />牧知 <span>MuZhi</span></h1>
      </RouterLink>
      <div class="scene-controls">
        <ElButton
          circle class="pause mz-press"
          :aria-label="paused ? '播放牧场动画' : '暂停牧场动画'"
          :title="paused ? '播放牧场动画' : '暂停牧场动画'"
          @click="paused = !paused"
        >
          <HugeiconsIcon :icon="paused ? PlayIcon : PauseIcon" :size="20" aria-hidden="true" />
        </ElButton>
        <ElButton circle class="mz-press" aria-label="切换牧场昼夜" title="切换牧场昼夜" @click="swapScene = !swapScene">
          <HugeiconsIcon class="moon" :icon="Moon02Icon" :size="21" aria-hidden="true" />
          <HugeiconsIcon class="sun" :icon="Sun03Icon" :size="21" aria-hidden="true" />
        </ElButton>
      </div>
    </header>
    <div class="intro">
      <p class="motto">守护每一次成长</p>
      <p>生猪健康管理智慧医药系统</p>
    </div>
    <ElCard shadow="never" class="entry">
      <h2>
        <span :key="reset ? 'reset' : 'login'" class="mz-reveal">{{ registering ? '注册普通账号' : reset ? '激活账号或重置密码' : '登录牧知' }}</span>
      </h2>
      <p v-if="registering" class="reg-note">注册后可使用智能问答。加入猪场需另行接受邀请。</p>
      <ElForm label-position="top" @submit.prevent="submit">
        <ElFormItem v-if="reset" label="一次性验证码">
          <ElInput
            v-model.trim="challenge"
            type="password"
            autocomplete="one-time-code"
            placeholder="由平台管理员提供"
          >
            <template #prefix><HugeiconsIcon :icon="Key01Icon" :size="19" aria-hidden="true" /></template>
          </ElInput>
        </ElFormItem>
        <ElFormItem v-else label="账号">
          <ElInput v-model.trim="name" autocomplete="username" :placeholder="registering ? '3–64 位英文、数字或 . _ @ + -' : '请输入账号'" maxlength="64">
            <template #prefix><HugeiconsIcon :icon="UserIcon" :size="19" aria-hidden="true" /></template>
          </ElInput>
        </ElFormItem>
        <ElFormItem :label="reset ? '新密码' : '密码'">
          <ElInput
            v-model="password"
            type="password"
            show-password
            :autocomplete="registering || reset ? 'new-password' : 'current-password'"
            :placeholder="registering || reset ? '至少 12 个字符，最多 72 字节' : '请输入密码'"
          >
            <template #prefix><HugeiconsIcon :icon="SquareLock02Icon" :size="19" aria-hidden="true" /></template>
            <template #password-icon="{ visible }">
              <HugeiconsIcon :icon="visible ? ViewIcon : ViewOffIcon" :size="19" aria-hidden="true" />
            </template>
          </ElInput>
        </ElFormItem>
        <ElFormItem v-if="registering" label="确认密码">
          <ElInput v-model="confirmation" type="password" autocomplete="new-password" placeholder="请再次输入密码" show-password>
            <template #prefix><HugeiconsIcon :icon="SquareLock02Icon" :size="19" aria-hidden="true" /></template>
          </ElInput>
        </ElFormItem>
        <ElAlert v-if="s.error" type="error" :title="s.error" :closable="false" />
        <ElButton
          class="submit mz-press"
          size="large"
          type="primary"
          native-type="submit"
          :loading="s.busy"
          :disabled="!password || !(reset ? challenge : name) || (registering && !confirmation)"
        >
          {{ registering ? '注册并登录' : reset ? '设置密码' : '登录' }}
          <HugeiconsIcon v-if="!s.busy" class="arrow" :icon="ArrowRight02Icon" :size="20" aria-hidden="true" />
        </ElButton>
        <div class="account-help">
          <ElButton v-if="!reset" :icon="registering ? actionIcon.enter : actionIcon.user" link type="primary"
            :disabled="s.busy" @click="router.push({path: registering ? '/login' : '/register', query: route.query.next === 'ask' ? { next: 'ask' } : {}})">
            {{ registering ? '已有账号，去登录' : '注册账号' }}
          </ElButton>
          <ElButton v-if="!registering" :icon="reset ? actionIcon.back : actionIcon.key" link type="primary" :disabled="s.busy" @click="toggle">
            {{ reset ? '返回登录' : '激活账号 / 忘记密码' }}
          </ElButton>
        </div>
      </ElForm>
    </ElCard>
    <FarmScene v-if="s.restoreState === 'ready'" :paused="paused" />
  </main>
</template>

<style scoped>
.sign-in {
  --sky: #b1efe6;
  --ink: #104b40;
  --paper: #fffefa;
  --scene-image: url('/brand/login/meadow.webp');
  --scene-control: #ffffffb8;
  --el-text-color-primary: #133831;
  --el-text-color-regular: #29453f;
  --el-text-color-placeholder: #647873;
  --el-border-color: #80928d;
  --el-border-color-hover: #427b6e;
  --field: #fff;
  --el-color-error: #a52a37;
  --el-color-error-light-9: #fff0ef;
  --el-color-primary: #00765b;
  --el-color-primary-light-3: #00664e;
  --el-color-primary-light-5: #005441;
  --disabled: #387e6c;
  position: relative;
  isolation: isolate;
  min-height: 100dvh;
  display: grid;
  place-items: center end;
  padding: 96px max(5vw, 25vw - 212px) 72px 0;
  color: var(--ink);
  background: var(--sky);
}
/* Follow the app theme by default. A local scene change never changes the workspace. */
:root.dark .sign-in:not(.swap-scene),
:root:not(.dark) .sign-in.swap-scene {
  --sky: #082d4a;
  --ink: #fff9e5;
  --paper: #112b35;
  --scene-image: url('/brand/login/night.webp');
  --scene-control: #103345e6;
  --night-only: inline;
  --day-only: none;
  --cloud-opacity: .28;
  --balloon-light: saturate(.92) drop-shadow(0 0 14px #ffc56955);
  --el-text-color-primary: #f4fffa;
  --el-text-color-regular: #d6e8e4;
  --el-text-color-placeholder: #aac3c4;
  --el-border-color: #718c90;
  --el-border-color-hover: #9ec5bb;
  --field: #0c242e;
  --el-color-error: #ffb9b7;
  --el-color-error-light-9: #46292e;
  --el-color-primary: #71dfbf;
  --el-color-primary-light-3: #92f0d5;
  --el-color-primary-light-5: #aaf5e2;
  --disabled: #75acaa;
  --submit-text: #092f2b;
}
header,
h1,
.scene-controls {
  display: flex;
  align-items: center;
}
header {
  position: absolute;
  inset: clamp(24px, 5vh, 56px) 5vw auto;
  justify-content: space-between;
}
h1 {
  gap: 12px;
  font-size: 27px;
  font-weight: 700;
}
h1 img {
  padding: 4px;
  border-radius: 14px;
  background: white;
  box-shadow: 0 3px 12px #11393512;
}
h1 span {
  margin-left: -4px;
  font: 600 20px/1.2 'Segoe UI', system-ui, sans-serif;
}
.scene-controls .el-button {
  width: 44px;
  height: 44px;
  --el-button-bg-color: var(--scene-control);
  --el-button-border-color: #ffffff66;
  --el-button-text-color: var(--ink);
  --el-button-hover-bg-color: var(--paper);
  --el-button-hover-border-color: var(--paper);
  --el-button-hover-text-color: var(--ink);
}
.sun { display: var(--night-only, none); }
.moon { display: var(--day-only, inline); }

.intro {
  position: absolute;
  left: 7vw;
  top: 17%;
  font-size: clamp(14px, min(1.38vw, 2.5vh), 23px);
  letter-spacing: .17em;
}
.motto {
  margin: 0 0 12px -.05em;
  font: 500 clamp(28px, min(4.5vw, 8vh), 88px)/1.2 'STXingkai', 'STKaiti', 'KaiTi', 'Kaiti SC', serif;
  letter-spacing: .04em;
}
.entry {
  --el-bg-color-overlay: var(--paper);
  --el-card-bg-color: var(--paper);
  --el-card-border-color: #ffffff40;
  --el-card-border-radius: 24px;
  --el-card-padding: 40px 40px 22px;
  --el-component-size: 46px;
  position: relative;
  width: min(424px, 44vw);
  box-shadow: 0 22px 64px #092d3833, 0 4px 14px #103c2b0c;
  transition:
    transform var(--mz-arrival, 0s) var(--mz-ease-out),
    opacity var(--mz-arrival, 0s) var(--mz-ease-out);
}
@starting-style {
  .entry {
    transform: translateY(6px);
    opacity: .7;
  }
}
h2 {
  font-size: 27px;
  font-weight: 600;
  line-height: 1.4;
  margin-bottom: 26px;
}
h2 span { display: inline-block; }
h2::after {
  content: '';
  position: absolute;
  top: 14px;
  right: -8px;
  width: min(114px, 27%);
  aspect-ratio: 3 / 2;
  background: url('/brand/login/daisies.webp') center / contain no-repeat;
  transform: rotate(-8deg);
  pointer-events: none;
}
.entry .el-input {
  --el-input-bg-color: var(--field);
  font-size: 15px;
}
.entry .el-alert { margin-bottom: 10px; }
.entry .submit {
  --el-button-disabled-bg-color: var(--disabled);
  --el-button-disabled-border-color: var(--disabled);
  --el-button-disabled-text-color: var(--submit-text, white);
  --el-button-text-color: var(--submit-text, white);
  --el-button-hover-text-color: var(--submit-text, white);
  width: 100%;
  height: 48px;
  font-size: 16px;
  font-weight: 600;
}
.submit { margin: 10px 0 12px; }
.el-button:focus-visible {
  outline: 2px solid var(--ink);
  outline-offset: 3px;
}
.arrow { margin-left: 10px; }
.account-help { display: flex; align-items:center; justify-content:center; flex-wrap:wrap; }
.reg-note { color:var(--ink); font-size:14px; line-height:1.65; margin:0 0 14px; }
.account-help .el-button { min-height: 44px; }
@media (max-width: 1100px) {
  .sign-in { padding-right: 5vw; }
  .entry { --el-card-padding: 32px 30px 18px; }
  h2 { font-size: 24px; }
}
@media (min-aspect-ratio: 21/10) {
  header { top: 3vh; }
  .intro { top: 15%; }
  .motto { margin-bottom: 4px; }
}
@media (max-width: 860px), (max-height: 560px) {
  .sign-in { padding: 72px 3vw 16px 0; }
  header { inset: 12px 3vw auto; }
  h1 { font-size: 22px; gap: 9px; }
  h1 img { width: 40px; height: 40px; border-radius: 12px; }
  h1 span { font-size: 16px; }
  .entry { --el-card-padding: 20px 20px 6px; }
  h2 { font-size: 22px; margin-bottom: 14px; }
  .motto { margin-bottom: 4px; }
  .submit { margin: 0; }
}
@media (max-width: 680px), (max-aspect-ratio: 6/5) {
  .sign-in {
    grid-template-rows: minmax(max(216px, 50vw), 1fr) auto;
    place-items: stretch;
    padding: 0;
  }
  header { inset: 16px 16px auto; }
  .intro { left: 18px; top: 62px; font-size: 14px; letter-spacing: .08em; }
  .motto { display: none; }
  .entry {
    grid-row: 2;
    width: 100%;
    --el-card-border-radius: 26px 26px 0 0;
    --el-card-padding: 28px max(24px, (100% - 380px) / 2) max(16px, env(safe-area-inset-bottom));
    box-shadow: 0 -4px 20px #103d3512;
  }
  h2 { font-size: 24px; margin-bottom: 18px; }
  .submit { margin: 6px 0; }
}
@media (max-width: 680px) and (max-height: 680px) {
  header { top: 6px; }
  .intro { top: 50px; font-size: 13px; }
  .entry { --el-card-padding: 20px 16px 6px; }
  .entry .el-input { font-size: 14px; }
  .submit { margin: 0; }
  h2 { margin-bottom: 10px; font-size: 22px; }
}
@media (prefers-reduced-motion: reduce) {
  .pause { display: none; }
}
@media (forced-colors: active) {
  .scene-controls, h2::after { display: none; }
  .entry .el-input { outline: 1px solid CanvasText; }
  .entry .el-input:focus-within { outline: 2px solid Highlight; }
}
@media (forced-colors: active) and ((max-width: 680px) or (max-aspect-ratio: 6/5)) {
  .sign-in { grid-template-rows: 108px auto; align-content: start; }
}
</style>
