<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ArrowLeft01Icon, MailLock01Icon, RefreshIcon, UserAccountIcon } from '@hugeicons/core-free-icons'
import { ElAlert, ElAvatar, ElButton, ElCard, ElDescriptions, ElDescriptionsItem, ElForm, ElFormItem, ElInput, ElMessage, ElTag, ElUpload, ElSkeleton, type UploadRawFile } from 'element-plus'
import { useSession } from '@/stores/session'
import { type UserProfile } from '@/types/session'
import { err, time } from '@/shared/utils/format'
const emit = defineEmits<{ back: [] }>()
const s = useSession()
const busy = ref(false)
const problem = ref('')
const current = computed(() => s.profile)
const form = ref({ displayName: '', realName: '', phone: '', bio: '', email: '' })
const candidateEmail = ref(''), code = ref(''), sentFor = ref('')
const savedForm = ref(''), refreshing = ref(false), avatarProblem = ref(false)
const dirty = computed(() => JSON.stringify(form.value) !== savedForm.value)
const emailProblem = computed(() => !!form.value.email.trim() && !validEmail(form.value.email))
const remaining = ref(0)
let deadline = 0
let timer = 0
const displayName = computed(() => current.value?.displayName || s.me?.user.login || '')
const validEmail = (value: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.trim()) && value.length <= 254
function resetForm(p: UserProfile) {
  form.value = { displayName: p.displayName, realName: p.realName, phone: p.phone, bio: p.bio, email: p.email || '' }
  candidateEmail.value = p.email || ''
  code.value = sentFor.value = ''
  savedForm.value = JSON.stringify(form.value)
  avatarProblem.value = false
}
async function run(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  try { await fn() } catch (e) {
    problem.value = err(e)
    ElMessage.error(problem.value)
  } finally { busy.value = false }
}
function refresh() {
  void run(async () => resetForm(await s.loadProfile()))
}
async function onFocus() {
  if (busy.value || refreshing.value || dirty.value || sentFor.value || code.value || candidateEmail.value !== (current.value?.email || '')) return
  refreshing.value = true
  try { await run(async () => { const p = await s.loadProfile(); resetForm(p) }) } finally { refreshing.value = false }
}
onMounted(() => { refresh(); window.addEventListener('focus', onFocus) })
onUnmounted(() => { window.clearInterval(timer); window.removeEventListener('focus', onFocus) })
watch(candidateEmail, () => { code.value = ''; sentFor.value = '' })
function save() {
  if (!current.value || emailProblem.value) return
  void run(async () => {
    const result = await s.api<UserProfile>('/me/profile', 'PUT', { ...form.value, email: current.value?.emailVerificationEnabled ? current.value.email : form.value.email.trim() || null }, current.value!.rowVersion)
    s.acceptProfile(result)
    resetForm(result)
    ElMessage.success('个人资料已保存')
  })
}
function choose(raw: UploadRawFile) {
  if (!current.value || busy.value) return false
  if (raw.size < 1 || raw.size > 2 * 1024 * 1024 || !['image/png','image/jpeg'].includes(raw.type)) {
    ElMessage.warning('请选择不超过 2 MB 的 PNG 或 JPEG 图片')
    return false
  }
  void run(async () => {
    const body = new FormData()
    body.append('file', raw)
    s.acceptProfile(await s.api<UserProfile>('/me/profile/avatar', 'POST', body, current.value!.rowVersion))
    avatarProblem.value=false
    ElMessage.success('头像已更新')
  })
  return false
}
async function clearAvatar() {
  if (!current.value || busy.value) return
  if (!(await MzMessageBox.confirm('恢复为默认头像？', '移除个人头像').then(() => true, () => false))) return
  await run(async () => {
    s.acceptProfile(await s.api<UserProfile>('/me/profile/avatar', 'DELETE', undefined, current.value!.rowVersion))
    avatarProblem.value=false
    ElMessage.success('已恢复默认头像')
  })
}
function updateTimer() {
  remaining.value = Math.max(0, Math.ceil((deadline - Date.now()) / 1000))
  if (remaining.value === 0) window.clearInterval(timer)
}
function requestCode() {
  if (!validEmail(candidateEmail.value) || remaining.value || !current.value?.emailVerificationEnabled) return
  const target = candidateEmail.value.trim().toLowerCase()
  void run(async () => {
    const response = await s.api<{ expiresInSeconds: number; retryAfterSeconds: number }>('/me/profile/email/code', 'POST', { email: target })
    sentFor.value = target
    deadline = Date.now() + response.retryAfterSeconds * 1000
    window.clearInterval(timer)
    updateTimer()
    timer = window.setInterval(updateTimer, 1000)
    ElMessage.success('验证码已发送，' + Math.ceil(response.expiresInSeconds / 60) + ' 分钟内有效')
  })
}
function verify() {
  const target = candidateEmail.value.trim().toLowerCase()
  if (sentFor.value !== target || !/^[0-9]{6}$/.test(code.value)) return
  void run(async () => {
    const result = await s.api<UserProfile>('/me/profile/email/verify', 'POST', { email: target, code: code.value })
    s.acceptProfile(result)
    form.value.email = result.email || ''
    savedForm.value = JSON.stringify({...JSON.parse(savedForm.value || '{}'),email:form.value.email})
    code.value = sentFor.value = ''
    ElMessage.success('邮箱验证成功')
  })
}
</script>
<template>
  <section class="mz-list-page profile-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/profile.svg" alt="" />个人中心</h1>
        <p>维护个人资料与联系信息，不改变账号、猪场归属和业务权限。</p>
      </div>
      <div class="mz-action-group">
        <ElButton :disabled="busy" @click="refresh">
          <HugeiconsIcon :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新资料
        </ElButton>
        <ElButton :disabled="busy" @click="emit('back')">
          <HugeiconsIcon :icon="ArrowLeft01Icon" :size="16" aria-hidden="true" />返回工作区
        </ElButton>
      </div>
    </header>
    <ElAlert v-if="problem" :title="problem" type="error" :closable="false" />
    <ElSkeleton v-if="busy && !current" :rows="6" animated />
    <div v-if="current" class="profile-layout">
      <ElCard shadow="never" class="mz-list-surface profile-overview">
        <ElAvatar :size="96" :src="!avatarProblem ? current.avatarData || undefined : undefined" class="profile-large-avatar" @error="avatarProblem=true">{{ displayName.slice(0, 1).toUpperCase() }}</ElAvatar>
        <h2>{{ displayName }}</h2>
        <ElDescriptions class="mz-facts" border :column="1" label-width="82px">
          <ElDescriptionsItem label="账号">{{ current.login }}</ElDescriptionsItem>
          <ElDescriptionsItem label="所在空间">{{ s.platform ? '平台空间' : s.farm?.name || '个人空间' }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="current.updatedAt" label="最近更新">{{ time(current.updatedAt) }}</ElDescriptionsItem>
        </ElDescriptions>
        <div class="mz-action-group profile-upload">
          <ElUpload accept="image/png,image/jpeg" :before-upload="choose" :show-file-list="false" :disabled="busy">
            <ElButton :icon="actionIcon.uploadImage" type="primary" :disabled="busy">上传头像</ElButton>
          </ElUpload>
          <ElButton :icon="actionIcon.reset" v-if="current.avatarData" :disabled="busy" @click="clearAvatar">恢复默认</ElButton>
        </div>
        <ElAlert v-if="avatarProblem" title="头像加载失败，请刷新资料或重新上传" type="warning" :closable="false" />
        <p class="profile-muted">支持 PNG、JPEG，最大 2 MB。上传后自动裁剪。</p>
      </ElCard>
      <div class="profile-forms">
        <ElCard shadow="never" class="mz-list-surface">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="UserAccountIcon" :size="18" aria-hidden="true" />基本资料</h2>
          <ElForm label-position="top" @submit.prevent="save" :disabled="busy">
            <div class="profile-fields">
              <ElFormItem label="登录账号"><ElInput :model-value="current.login" disabled /></ElFormItem>
              <ElFormItem label="昵称"><ElInput v-model.trim="form.displayName" placeholder="设置展示昵称" maxlength="48" show-word-limit /></ElFormItem>
              <ElFormItem label="真实姓名"><ElInput v-model.trim="form.realName" placeholder="可选，个人资料姓名" maxlength="48" /></ElFormItem>
              <ElFormItem label="联系电话"><ElInput v-model.trim="form.phone" placeholder="可选，手机号或电话" maxlength="32" /></ElFormItem>
              <ElFormItem label="联系邮箱" class="profile-full" :error="emailProblem ? '请输入有效邮箱地址' : undefined">
                <ElInput v-model.trim="form.email" :readonly="current.emailVerificationEnabled" placeholder="可选，联系邮箱" maxlength="254" />
                <ElTag v-if="current.emailVerifiedAt" type="success" size="small">已验证</ElTag>
                <ElTag v-else-if="form.email" type="warning" size="small">未验证</ElTag>
              </ElFormItem>
              <ElFormItem label="个人简介" class="profile-full"><ElInput v-model="form.bio" type="textarea" :rows="4" maxlength="500" show-word-limit placeholder="介绍岗位、专业方向或职责" /></ElFormItem>
            </div>
            <div class="mz-form-actions"><ElButton :icon="actionIcon.reset" :disabled="busy" @click="resetForm(current)">重置</ElButton><ElButton :icon="actionIcon.save" type="primary" native-type="submit" :loading="busy" :disabled="emailProblem || !dirty">保存资料</ElButton></div>
          </ElForm>
        </ElCard>
        <ElCard shadow="never" class="mz-list-surface">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="MailLock01Icon" :size="18" aria-hidden="true" />邮箱安全</h2>
          <ElAlert v-if="!current.emailVerificationEnabled" type="info" title="邮箱验证码功能未启用，联系邮箱仅作个人联系方式，不可用于身份认证或找回密码。" :closable="false" />
          <template v-else>
            <ElAlert v-if="current.emailVerifiedAt" type="success" :title="'当前邮箱已验证 · ' + time(current.emailVerifiedAt)" :closable="false" />
            <ElAlert v-else type="warning" title="尚未验证邮箱，绑定或更换邮箱前需确认所有权。" :closable="false" />
            <ElForm label-position="top" @submit.prevent="verify" :disabled="busy" class="email-form">
              <ElFormItem label="待验证邮箱" required><ElInput v-model.trim="candidateEmail" placeholder="输入您可接收邮件的邮箱" maxlength="254" autocomplete="email" /></ElFormItem>
              <ElFormItem label="邮箱验证码" required>
                <div class="code-input">
                  <ElInput v-model.trim="code" placeholder="6 位数字验证码" maxlength="6" inputmode="numeric" autocomplete="one-time-code" />
                  <ElButton :icon="actionIcon.mail" :disabled="busy || remaining > 0 || !validEmail(candidateEmail)" @click="requestCode">{{ remaining > 0 ? remaining + ' 秒后重发' : '获取验证码' }}</ElButton>
                </div>
              </ElFormItem>
              <div class="mz-form-actions"><ElButton :icon="actionIcon.verify" type="primary" native-type="submit" :loading="busy" :disabled="!/^\d{6}$/.test(code) || sentFor !== candidateEmail.trim().toLowerCase()">验证并绑定邮箱</ElButton></div>
            </ElForm>
          </template>
          <p class="profile-muted">邮箱验证不改变现有登录方式，不会自动开通邮箱登录或邮件找回密码。</p>
        </ElCard>
      </div>
    </div>
  </section>
</template>
<style scoped>
.profile-layout { display:grid; grid-template-columns:minmax(220px, 300px) minmax(0, 1fr); gap:var(--mz-block-gap); align-items:start; min-width:0; }
.profile-overview { text-align:center; }
.profile-large-avatar { background:var(--mz-control-primary); color:white; font-size:34px; font-weight:600; margin-bottom:var(--mz-action-gap); }
.profile-overview h2 { margin:0 0 var(--mz-block-gap); font-size:18px; font-weight:600; color:var(--mz-heading); line-height:24px; overflow-wrap:anywhere; }
.profile-overview .mz-facts { text-align:left; }
.profile-forms .mz-section-title { margin-bottom:var(--mz-block-gap); }
.profile-upload { justify-content:center; flex-wrap:wrap; margin-top:var(--mz-block-gap); }
.profile-forms { display:grid; gap:var(--mz-block-gap); min-width:0; }
.profile-fields { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); column-gap:var(--mz-card-padding); }
.profile-full { grid-column:1/-1; }
.profile-full .el-tag { margin-top:8px; }
.profile-muted { color:var(--mz-muted); font-size:14px; margin-top:var(--mz-action-gap); line-height:1.6; }
.email-form { margin-top:var(--mz-block-gap); }
.code-input { display:flex; gap:var(--mz-action-gap); align-items:center; width:100%; min-width:0; }
.code-input .el-input { flex:1; min-width:0; }
@media(max-width:760px){.profile-layout,.profile-fields{grid-template-columns:minmax(0,1fr)}.code-input .el-button{min-height:44px}}
</style>
