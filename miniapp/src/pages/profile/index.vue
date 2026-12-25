<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { onLoad, onShow, onHide, onUnload } from '@dcloudio/uni-app'
import { me, scope, refresh, profile, loadProfile, saveProfile, uploadProfileAvatar,
  removeProfileAvatar, verifyProfileEmail, api, describe } from '../../core/session'
import { emptyProfileForm, profileForm, validEmail, type UserProfile } from '../../core/profile'

const initial = scope.value
const allowed = computed(() => !!me.value && scope.value === initial)
const current = ref<UserProfile>(), form = ref(emptyProfileForm()), busy = ref(false), error = ref(''), hidden = ref(false)
const candidate = ref(''), code = ref(''), sentFor = ref('')
const remaining = ref(0), expires = ref(0), avatarFailed = ref(false)
let deadline = 0, expiry = 0, timer: ReturnType<typeof setInterval> | undefined, unloaded = false, epoch = 0
const target = computed(() => candidate.value.trim().toLowerCase())
const displayName = computed(() => current.value?.displayName || current.value?.login || '个人中心')
const canRequest = computed(() => !!current.value?.emailVerificationEnabled && validEmail(target.value) && !remaining.value)
const canVerify = computed(() => !!current.value?.emailVerificationEnabled && sentFor.value === target.value && expires.value > 0 && /^\d{6}$/.test(code.value))
function active() { return allowed.value && !unloaded }
function visible(seq: number) { return active() && !hidden.value && seq === epoch }
function setCurrent(p: UserProfile, reset = true) {
  current.value = p; avatarFailed.value = false
  if (reset) form.value = profileForm(p)
  if (!sentFor.value) candidate.value = p.email || ''
}
function tick() {
  remaining.value = Math.max(0, Math.ceil((deadline - Date.now()) / 1000))
  expires.value = Math.max(0, Math.ceil((expiry - Date.now()) / 1000))
  if (!expires.value) { sentFor.value = ''; code.value = '' }
}
function startTimer() { clearInterval(timer); tick(); timer = setInterval(tick,1000) }
function clear() {
  epoch++; current.value = undefined; form.value = emptyProfileForm(); candidate.value = ''
  code.value = sentFor.value = ''; deadline = expiry = 0; remaining.value = expires.value = 0
  error.value = ''; busy.value = false; clearInterval(timer)
}
watch(scope, () => { if (!allowed.value) clear() }, {flush:'sync'})
watch(target, value => {
  code.value = ''
  if (sentFor.value && value !== sentFor.value) { sentFor.value = ''; expiry = 0; expires.value = 0 }
})
async function run(fn: (seq: number) => Promise<void>) {
  if (!active() || hidden.value || busy.value) return
  busy.value = true; error.value = ''
  const seq = epoch
  try { await fn(seq) }
  catch (e) { if (visible(seq)) error.value = describe(e) }
  finally { if (active()) { busy.value = false; if (!hidden.value && seq !== epoch) void reload() } }
}
async function reload() {
  return run(async seq => {
    await refresh()
    if (!visible(seq)) return
    const p = await loadProfile()
    if (visible(seq)) setCurrent(p)
  })
}
function reset() { if (current.value && !busy.value) form.value = profileForm(current.value) }
function save() {
  const p=current.value
  if (!p) return
  void run(async seq => {
    const result=await saveProfile(form.value,p)
    if (visible(seq)) { setCurrent(result); uni.showToast({title:'个人资料已保存',icon:'none'}) }
  })
}
function choose() {
  const p=current.value
  if (!p) return
  // Native album/camera may briefly background the page; permit only the same
  // account and page instance, and revalidate the UI on return.
  void run(async seq => {
    const result=await uploadProfileAvatar(p,active)
    if (visible(seq)) { setCurrent(result,false); uni.showToast({title:'头像已更新',icon:'none'}) }
  })
}
function removeAvatar() {
  const p=current.value
  if (!p || !p.avatarData) return
  void run(async seq => {
    const decision=await uni.showModal({title:'恢复默认头像',content:'确认移除当前头像？'})
    if (!decision.confirm || !visible(seq) || current.value !== p) return
    const result=await removeProfileAvatar(p)
    if (visible(seq)) { setCurrent(result,false); uni.showToast({title:'已恢复默认头像',icon:'none'}) }
  })
}
function requestCode() {
  if (!canRequest.value) return
  const email=target.value
  void run(async seq => {
    const result=await api<{expiresInSeconds:number;retryAfterSeconds:number}>('/me/profile/email/code','POST',{email})
    if (!active()) return
    // No success message or countdown until server acknowledges delivery.
    if (!Number.isSafeInteger(result.expiresInSeconds) || result.expiresInSeconds <= 0 ||
        !Number.isSafeInteger(result.retryAfterSeconds) || result.retryAfterSeconds <= 0)
      throw Error('邮件服务响应无效，请稍后核对')
    deadline=Date.now()+result.retryAfterSeconds*1000
    if (target.value === email) { sentFor.value=email; expiry=Date.now()+result.expiresInSeconds*1000; code.value='' }
    tick()
    if (!hidden.value) startTimer()
    if (visible(seq)) uni.showToast({title:'验证码已发送',icon:'none'})
  })
}
function verify() {
  if (!canVerify.value) return
  const email=target.value, value=code.value
  void run(async seq => {
    const result=await verifyProfileEmail(email,value)
    if (!active()) return
    sentFor.value=code.value=''; expiry=expires.value=0
    if (visible(seq)) { setCurrent(result,false); form.value.email=result.email || ''; uni.showToast({title:'邮箱验证成功',icon:'none'}) }
  })
}
function conceal() {
  hidden.value=true; epoch++; current.value=undefined; form.value=emptyProfileForm(); code.value=''; error.value=''
  clearInterval(timer)
  // Keep only the active challenge email and server-confirmed expiry/cooldown
  // in memory so switching to a mail app does not require a new send.
}
onLoad(() => { startTimer(); void reload() })
onShow(() => { if (hidden.value) { hidden.value=false; startTimer(); if (!busy.value) void reload() } })
onHide(conceal)
onUnload(() => { unloaded=true; clear() })
</script>

<template>
  <view class="screen">
    <view v-if="!allowed" class="warning">请返回首页核验当前身份</view>
    <template v-else>
      <view class="line"><view class="heading grow">个人中心</view>
        <button size="mini" :disabled="busy" @tap="reload">刷新资料</button></view>
      <view v-if="error" class="warning">{{ error }}</view>
      <view v-if="busy && !current" class="muted">正在核对个人资料…</view>
      <view v-if="current" class="card profile-overview">
        <image v-if="current.avatarData && !avatarFailed" :src="current.avatarData" mode="aspectFill" class="profile-avatar" @error="avatarFailed=true" />
        <view v-else class="profile-avatar avatar-default">{{ displayName.slice(0,1).toUpperCase() }}</view>
        <view class="heading">{{ displayName }}</view><view class="muted">登录账号：{{ current.login }}</view>
        <view class="line profile-actions">
          <button size="mini" type="primary" :disabled="busy" @tap="choose">上传头像</button>
          <button v-if="current.avatarData" size="mini" :disabled="busy" @tap="removeAvatar">恢复默认</button>
        </view>
        <view class="muted">PNG、JPEG，不超过2 MB，服务端统一裁剪为安全头像。</view>
      </view>
      <template v-if="current">
        <view class="card">
          <view class="heading">基本资料</view>
          <view>昵称</view><input v-model="form.displayName" :maxlength="48" :disabled="busy" placeholder="设置展示昵称" />
          <view>真实姓名</view><input v-model="form.realName" :maxlength="48" :disabled="busy" placeholder="可选，个人资料姓名" />
          <view>联系电话</view><input v-model="form.phone" :maxlength="32" :disabled="busy" placeholder="可选，手机号或电话" />
          <view>联系邮箱 {{ current.emailVerifiedAt ? ' · 已验证' : form.email ? ' · 未验证' : '' }}</view>
          <input v-model="form.email" :maxlength="254" :disabled="busy || current.emailVerificationEnabled" placeholder="可选，联系邮箱" />
          <view v-if="current.emailVerificationEnabled" class="muted">绑定或更换邮箱请使用下方邮箱验证。</view>
          <view>个人简介</view><textarea v-model="form.bio" :maxlength="500" :disabled="busy" placeholder="介绍岗位、专业方向或职责" />
          <view class="line"><button :disabled="busy" @tap="reset">重置</button><button type="primary" class="grow" :disabled="busy" @tap="save">保存资料</button></view>
        </view>
        <view class="card">
          <view class="heading">邮箱安全</view>
          <view v-if="!current.emailVerificationEnabled" class="warning">邮箱验证服务尚未启用。联系邮箱仅为联系方式，不能用于身份认证或找回密码。</view>
          <template v-else>
            <view :class="current.emailVerifiedAt ? 'muted' : 'warning'">{{ current.emailVerifiedAt ? '当前邮箱已验证 · ' + new Date(current.emailVerifiedAt).toLocaleString() : '尚未验证邮箱' }}</view>
            <view>待验证邮箱</view><input v-model="candidate" :maxlength="254" :disabled="busy" placeholder="请输入可接收邮件的邮箱" />
            <view>邮箱验证码</view><input v-model="code" type="number" :maxlength="6" :disabled="busy" placeholder="6位数字验证码" />
            <button :disabled="busy || !canRequest" @tap="requestCode">{{ remaining ? remaining + '秒后可重发' : '获取验证码' }}</button>
            <view v-if="sentFor && expires" class="muted">验证码已发送至 {{ sentFor }} · 剩余 {{ expires }} 秒</view>
            <button type="primary" :disabled="busy || !canVerify" @tap="verify">验证并绑定邮箱</button>
          </template>
          <view class="muted">验证邮箱不会改变登录方式，不会自动开通邮箱登录或邮件找回密码。</view>
        </view>
      </template>
      <button v-else-if="!busy" @tap="reload">重新加载资料</button>
    </template>
  </view>
</template>

<style scoped>
.profile-overview{text-align:center}
.profile-avatar{width:176rpx;height:176rpx;border-radius:50%;margin:10rpx auto 14rpx;display:block}
.avatar-default{display:flex;align-items:center;justify-content:center;color:white;font-size:58rpx;background:#007c60}
.profile-actions{justify-content:center;margin:16rpx 0}
.profile-actions button{margin:0}
</style>
