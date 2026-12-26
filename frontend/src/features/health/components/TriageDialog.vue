<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import { ref, computed } from 'vue'
import {
  ElForm,
  ElFormItem,
  ElButton,
  ElDescriptions,
  ElDescriptionsItem,
  ElInput,
  ElSelect,
  ElOption,
  ElAlert,
  ElMessage,
} from 'element-plus'
import { ClaimConflict } from '@/api/errors'
import { useSession } from '@/stores/session'
import { err } from '@/shared/utils/format'
import { type FieldRow, type Candidate } from '@/features/health/model'
const props = defineProps<{ rows: FieldRow[]; candidates: Candidate[] }>()
const emit = defineEmits<{ saved: [id?: string] }>()
const s = useSession()
const row = ref<FieldRow>(),
  action = ref(''),
  title = ref(''),
  reason = ref(''),
  feedback = ref(''),
  target = ref(''),
  error = ref(''),
  busy = ref(false),
  visible = ref(false)
const cases = ref<{ id: string; caseNo: string }[]>([])
const choices = computed(() => {
  if (action.value === 'link')
    return props.rows
      .filter(
        (r) =>
          r.canTriage &&
          r.id !== row.value?.id &&
          ['IN_CASE', 'IN_TRIAGE', 'NEEDS_INFO'].includes(r.status),
      )
      .map((r) => ({
        id: r.id,
        label: [r.id.slice(0, 8).toUpperCase(), r.pen, r.batch, r.reporter].join(' · '),
      }))
  if (action.value === 'info-reassign')
    return props.candidates
      .filter((c) => c.penId === row.value?.penId && c.role === 'WORKER')
      .map((c) => ({ id: c.memberId, label: c.login }))
  return cases.value.map((c) => ({ id: c.id, label: c.caseNo }))
})
const selector = computed(() =>
  action.value === 'link'
    ? '原始异常'
    : action.value === 'info-reassign'
      ? '代补人员'
      : title.value === '关联病例'
        ? '在办病例'
        : '',
)
async function show(r: FieldRow, label: string, code: string) {
  row.value = r
  title.value = label
  action.value = code
  reason.value = feedback.value = target.value = error.value = ''
  cases.value = []
  visible.value = true
  if (label === '关联病例') {
    try {
      cases.value = await s.api(s.base + '/cases')
    } catch (e) {
      error.value = err(e)
    }
  }
}
defineExpose({ show })
async function submit() {
  if (busy.value || !row.value) return
  busy.value = true
  try {
    await s.api(
      s.base + '/incidents/' + row.value.id + '/' + action.value,
      'POST',
      {
        reason: reason.value || undefined,
        feedback: feedback.value || undefined,
        targetIncidentId: action.value === 'link' ? target.value : undefined,
        caseId: title.value === '关联病例' ? target.value : undefined,
        memberId: action.value === 'info-reassign' ? target.value : undefined,
      },
      row.value.rowVersion,
    )
    visible.value = false
    ElMessage.success('已完成' + title.value)
    emit('saved', row.value.id)
  } catch (e) {
    if (e instanceof ClaimConflict) {
      visible.value = false
      ElMessage.warning({ message: e.message, duration: 6000, showClose: true })
      emit('saved')
      return
    }
    error.value = err(e) + '，请刷新核对当前进度'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <MzDialog
    v-model="visible"
    :title="title"
    width="min(460px,94vw)"
    append-to-body
    :close-on-click-modal="false"
  >
    <ElForm v-if="row" label-position="top" @submit.prevent="submit">
      <ElDescriptions class="mz-facts" border :column="1" label-width="96px" style="margin-bottom: 16px">
        <ElDescriptionsItem label="异常编号">{{ row.id.slice(0, 8).toUpperCase() }}</ElDescriptionsItem>
        <ElDescriptionsItem label="舍栏">{{ row.house }} / {{ row.pen }}</ElDescriptionsItem>
        <ElDescriptionsItem label="批次">{{ row.batch }}</ElDescriptionsItem>
      </ElDescriptions>
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
      <ElAlert
        v-if="action === 'claim'"
        title="确认承担接诊责任？原上报时限将继续计时。"
        type="info"
        :closable="false"
      />
      <ElAlert v-if="action === 'withdraw'" title="撤销后将取消接诊待办并通知相关人员。上报和原因会保留，操作不可恢复。" type="warning" :closable="false" />
      <ElFormItem v-if="selector" :label="selector" required
        ><ElSelect v-model="target" filterable no-data-text="没有符合条件的选项"
          ><ElOption v-for="c in choices" :key="c.id" :value="c.id" :label="c.label" /></ElSelect
      ></ElFormItem>
      <ElFormItem
        v-if="action !== 'claim'"
        :label="action === 'withdraw' ? '撤销原因' : action === 'request-info' ? '请列出需要补充的内容' : '处理原因'"
        required
        ><ElInput v-model.trim="reason" type="textarea" :rows="3" maxlength="240" show-word-limit
      /></ElFormItem>
      <ElFormItem v-if="action === 'close'" label="给上报人的反馈" required
        ><ElInput v-model.trim="feedback" type="textarea" maxlength="500" show-word-limit
      /></ElFormItem>
    </ElForm>
    <template #footer
      ><ElButton :icon="actionIcon.cancel" @click="visible = false">取消</ElButton
      ><ElButton :icon="actionIcon.check"
        :type="action === 'withdraw' ? 'danger' : 'primary'"
        :loading="busy"
        :disabled="
          !!(
            (selector && !target) ||
            (action !== 'claim' && !reason) ||
            (action === 'close' && !feedback)
          )
        "
        @click="submit"
        >确认{{ title }}</ElButton
      ></template
    >
  </MzDialog>
</template>
