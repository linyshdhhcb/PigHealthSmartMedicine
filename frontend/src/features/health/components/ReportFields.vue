<script setup lang="ts">
import { Alert02Icon, Clock01Icon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import * as actionIcon from '@/shared/utils/action-icons'
import {
  ElFormItem,
  ElCheckbox,
  ElInputNumber,
  ElInput,
  ElSegmented,
  ElUpload,
  ElButton,
  ElAlert,
  ElTag,
  type UploadRawFile,
} from 'element-plus'
import { ref } from 'vue'
import { useSession } from '@/stores/session'
import { err } from '@/shared/utils/format'
import { type ReportDraft } from '@/features/health/model'
const props = defineProps<{ busy: boolean; stock?: number; supplement: boolean }>()
const data = defineModel<ReportDraft>({ required: true })
const emit = defineEmits<{ busy: [flag: boolean] }>()
const error = ref(''),
  uploading = ref(false)
const s = useSession()
async function upload(file: UploadRawFile) {
  if (props.busy || uploading.value) return false
  error.value = ''
  uploading.value = true
  emit('busy', true)
  try {
    if (file.size > 8388608) throw new Error('单张图片不能超过 8 MB')
    const form = new FormData()
    form.append('file', file)
    const result = await s.api<{ id: string }>(s.base + '/files', 'POST', form)
    data.value.attachmentIds.push(result.id)
  } catch (e) {
    error.value = err(e)
    data.value.attachmentPending = true
  } finally {
    uploading.value = false
    emit('busy', false)
  }
  return false
}
</script>
<template>
  <template v-if="!supplement">
    <ElFormItem label="紧急程度"
      ><ElSegmented
        v-model="data.priority"
        :options="[
          { value: 'NORMAL', label: '普通', icon: Clock01Icon },
          { value: 'HIGH', label: '紧急', icon: Alert02Icon },
        ]">
        <template #default="{ item }">
          <span class="mz-option-label"><HugeiconsIcon :icon="item.icon" :size="16" aria-hidden="true" />{{ item.label }}</span>
        </template>
      </ElSegmented></ElFormItem>
    <ElFormItem label="受影响数量（头）">
      <div class="mz-action-group">
        <ElInputNumber v-if="!data.countUnknown" v-model="data.affectedCount" :min="1" :precision="0" />
        <ElCheckbox v-model="data.countUnknown">数量待核实</ElCheckbox>
      </div>
    </ElFormItem>
    <ElFormItem
      v-if="!data.countUnknown"
      :label="
        data.affectedCount > (props.stock ?? Infinity)
          ? '超出当前存栏，请说明差异'
          : '数量差异说明（超过事发时存栏需填写）'
      "
      ><ElInput v-model.trim="data.discrepancy" maxlength="240"
    /></ElFormItem>
  </template>
  <ElFormItem label="现场描述"
    ><ElInput
      type="textarea"
      v-model="data.description"
      :rows="3"
      maxlength="2000"
      show-word-limit
      placeholder="记录实际观察情况、持续时间及变化"
  /></ElFormItem>
  <ElFormItem label="现场图片（选填，每张不超过 8 MB）">
    <div class="mz-action-group">
      <ElUpload
        :show-file-list="false"
        :before-upload="upload"
        accept="image/jpeg,image/png"
        :disabled="busy || uploading || data.attachmentIds.length >= 6"
      >
        <ElButton :icon="actionIcon.uploadImage" :loading="uploading" :disabled="data.attachmentIds.length >= 6">添加图片</ElButton>
      </ElUpload>
      <ElCheckbox v-model="data.attachmentPending">附件待补</ElCheckbox>
      <ElTag
        v-for="(id, i) in data.attachmentIds"
        :key="id"
        :closable="!busy && !uploading"
        :disable-transitions="true"
        @close="data.attachmentIds.splice(i, 1)"
      >图片 {{ i + 1 }} · {{ id.slice(0, 8) }}</ElTag>
      <ElAlert v-if="error" type="warning" :title="error + '。可先提交文字。'" :closable="false" />
    </div>
  </ElFormItem>
</template>
<style scoped>
@media (max-width: 760px) {
  .el-segmented, .el-checkbox { min-height: 44px; }
}
</style>
