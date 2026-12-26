<script setup lang="ts">
import { ref } from 'vue'
import { ElCard, ElForm, ElFormItem, ElInput, ElButton, ElAlert, ElMessage } from 'element-plus'
import { useSession } from '@/stores/session'
const emit = defineEmits<{ signingIn: [] }>()
const s = useSession()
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
      emit('signingIn')
      await s.login(name.value, password.value)
    }
  })
}
</script>
<template>
  <main class="sign-in">
    <section>
      <img src="/brand/pig.webp" width="60" alt="牧知" />
      <h1>牧知 <small>MuZhi</small></h1>
      <p>生猪健康管理智慧医药系统</p>
    </section>
    <ElCard shadow="never" class="entry">
      <h2><span :key="reset ? 'reset' : 'login'" class="mz-reveal">{{ reset ? '激活账号或重置密码' : '登录牧知' }}</span></h2>
      <ElForm label-position="top" @submit.prevent="submit">
        <ElFormItem v-if="reset" label="一次性验证码"
          ><ElInput
            v-model.trim="challenge"
            type="password"
            autocomplete="one-time-code"
            placeholder="由平台管理员提供"
        /></ElFormItem>
        <ElFormItem v-else label="账号"
          ><ElInput v-model.trim="name" autocomplete="username" placeholder="请输入账号"
        /></ElFormItem>
        <ElFormItem :label="reset ? '新密码' : '密码'"
          ><ElInput
            v-model="password"
            type="password"
            show-password
            :autocomplete="reset ? 'new-password' : 'current-password'"
            :placeholder="reset ? '至少 12 个字符，最多 72 字节' : '请输入密码'"
        /></ElFormItem>
        <ElAlert v-if="s.error" type="error" :title="s.error" :closable="false" />
        <ElButton
          class="submit mz-press"
          size="large"
          type="primary"
          native-type="submit"
          :loading="s.busy"
          :disabled="!password || !(reset ? challenge : name)"
          >{{ reset ? '设置密码' : '登录' }}</ElButton
        >
        <ElButton link type="primary" :disabled="s.busy" @click="toggle">{{
          reset ? '返回登录' : '激活账号 / 忘记密码'
        }}</ElButton>
      </ElForm>
    </ElCard>
  </main>
</template>
<style scoped>
.sign-in {
  min-height: 100dvh;
  display: flex;
  align-items: center;
  justify-content: space-evenly;
  gap: 32px;
  padding: 6vw;
  background:
    linear-gradient(180deg, #ecfcf7 0%, #edfbf8aa 32%, transparent 85%),
    url('/brand/farm.webp') center bottom/cover;
  color: #123f38;
}
section {
  align-self: flex-start;
  margin-top: 9vh;
}
img {
  display: inline-block;
  border-radius: 16px;
  vertical-align: middle;
}
h1 {
  display: inline-block;
  vertical-align: middle;
  font-size: 38px;
  font-weight: 700;
  margin-left: 14px;
}
small {
  color: #007c60;
  font-size: 20px;
}
p {
  margin-top: 16px;
  font-size: 22px;
  letter-spacing: 2px;
}
.entry {
  width: min(400px, 100%);
  padding: 14px;
  border-radius: 20px;
  box-shadow: 0 20px 70px #15463420;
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
  font-size: 23px;
  font-weight: 600;
  margin-bottom: 22px;
}
h2 span { display: inline-block; }
.submit {
  width: 100%;
  margin: 8px 0 20px;
}
@media (max-width: 760px) {
  .sign-in {
    flex-direction: column;
    justify-content: center;
  }
  section {
    margin: 0 auto;
  }
  p {
    font-size: 16px;
  }
  .entry { --el-component-size: 44px; }
  .entry .el-button { min-height: 44px; }
}
</style>
