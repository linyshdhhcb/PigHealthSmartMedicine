<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, ref } from 'vue'
import {
  ElCard,
  ElButton,
  ElTag,
  ElInput,
  ElAlert,
  ElForm,
  ElFormItem,
  ElMessage,
  ElTable,
  ElTableColumn,
  ElSteps,
  ElStep,
} from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import Add01Icon from '@hugeicons/core-free-icons/Add01Icon'
import Search01Icon from '@hugeicons/core-free-icons/Search01Icon'
import { type Role, type Page, type Doc, useDemo } from './model'

const props = defineProps<{ role: Role; page: Page }>()
const demo = useDemo()
const title =
  props.role === 'vet' ? '我的专业复核' : props.role === 'admin' ? '公共知识库' : '猪场私有知识库'
const scope = props.role === 'admin' ? '公共库' : '场内私有库'
const term = ref('')
const opened = ref(false)
const selected = ref<Doc>()
const creating = ref(false)
const testing = ref(false)
const name = ref('')
const input = ref('')
const reason = ref('')
const query = ref('')
const result = ref<Doc[]>()
const docs = computed(() =>
  demo.docs.filter((d) =>
    props.role === 'vet' ? d.status === '待复核' && d.reviewer !== '赵明' : d.scope === scope,
  ),
)
function inspect(d: Doc) {
  selected.value = d
  reason.value = ''
  opened.value = true
}
function create() {
  if (!name.value.trim() || !input.value.trim()) return ElMessage.warning('请填写文档名称与样例正文')
  if (docs.value.some((d) => d.name === name.value.trim())) return ElMessage.warning('同名资料已存在')
  demo.docs.unshift({
    name: name.value.trim(),
    scope,
    version: 'v1',
    text: input.value.trim(),
    status: '待复核',
    reviewer: '周雨晴',
    position: '正文块 1',
  })
  if (props.role === 'admin') demo.logs.unshift('公共库 · 新增复核任务')
  creating.value = false
  name.value = ''
  input.value = ''
  ElMessage.success('已模拟解析并指派周雨晴复核')
}
function update(state: string) {
  const d = selected.value!
  if (['已退回', '已撤回'].includes(state) && !reason.value.trim()) return ElMessage.warning('请填写原因')
  d.status = state
  d.reason = reason.value
  if (d.scope === '公共库') demo.logs.unshift('公共库 · 版本状态变更为' + state)
  opened.value = false
  ElMessage.success('文档' + state)
}
function search() {
  if (!query.value.trim()) return ElMessage.warning('请输入检索词')
  result.value = docs.value.filter(
    (d) => d.status === '已发布' && (d.name + d.text).includes(query.value.trim()),
  )
}
function openTest() {
  testing.value = true
  result.value = undefined
  query.value = ''
}
</script>

<template>
  <ElCard shadow="never">
    <div class="section-title wrap">
      <h2>{{ title }}</h2>
      <div class="actions">
        <ElInput v-model="term" clearable placeholder="搜索文档名称" style="width: 190px">
          <template #prefix><HugeiconsIcon :icon="Search01Icon" :size="16" /></template>
        </ElInput>
        <template v-if="role !== 'vet'">
          <ElButton :icon="actionIcon.search"
            @click="openTest"
            >检索测试</ElButton
          >
          <ElButton type="primary" @click="creating = true"
            ><HugeiconsIcon :icon="Add01Icon" :size="16" />录入文档</ElButton
          >
        </template>
      </div>
    </div>
    <ElTable
      :row-style="{ height: '49px' }"
      class="records"
      :data="docs.filter((d) => d.name.includes(term.trim()))"
      empty-text="暂无匹配的文档"
    >
      <ElTableColumn label="文档名称" min-width="225"
        ><template #default="{ row }"
          ><div class="file-name">
            <img src="/icons/document.svg" width="40" height="40" alt="" />{{ row.name }}
          </div></template
        ></ElTableColumn
      >
      <ElTableColumn prop="scope" label="知识库" min-width="125" />
      <ElTableColumn prop="version" label="版本" width="95" />
      <ElTableColumn label="复核人" width="105"
        ><template #default="{ row }">{{ row.reviewer || '周雨晴' }}</template></ElTableColumn
      >
      <ElTableColumn label="状态" width="110"
        ><template #default="{ row }"
          ><ElTag
            :type="row.status === '已发布' ? 'success' : row.status === '待复核' ? 'warning' : 'info'"
            >{{ row.status }}</ElTag
          ></template
        ></ElTableColumn
      >
      <ElTableColumn label="操作" fixed="right" align="right" width="104"
        ><template #default="{ row }"
          ><ElButton :icon="role === 'vet' ? actionIcon.review : actionIcon.view" type="primary" link @click="inspect(row as Doc)">{{
            role === 'vet' ? '开始复核' : '查看详情'
          }}</ElButton></template
        ></ElTableColumn
      >
    </ElTable>
  </ElCard>
  <MzDialog v-model="creating" title="录入演示文档" width="min(520px,94vw)">
    <ElForm label-position="top">
      <ElFormItem label="文档名称"
        ><ElInput v-model="name" maxlength="48" placeholder="输入资料标题"
      /></ElFormItem>
      <ElFormItem label="样例正文"
        ><ElInput
          v-model="input"
          type="textarea"
          :rows="5"
          placeholder="仅填写虚构内容，本地模拟单块解析"
          maxlength="1600"
      /></ElFormItem>
      <ElAlert title="演示复核人：周雨晴。复核通过后仍需管理者发布。" :closable="false" />
    </ElForm>
    <template #footer
      ><ElButton :icon="actionIcon.cancel" @click="creating = false">取消</ElButton
      ><ElButton :icon="actionIcon.send" type="primary" @click="create">提交复核</ElButton></template
    >
  </MzDialog>
  <MzDrawer v-model="opened" title="版本详情" size="min(530px,100%)">
    <section v-if="selected" class="stack">
      <h2>{{ selected.name }} · {{ selected.version }}</h2>
      <ElSteps
        v-if="!['已撤回', '已退回'].includes(selected.status)"
        :active="selected.status === '已发布' ? 3 : selected.status === '待发布' ? 2 : 1"
        finish-status="success"
        simple
      >
        <ElStep title="解析" /><ElStep title="复核" /><ElStep title="发布" />
      </ElSteps>
      <p class="subtle">{{ selected.scope }} · {{ selected.position }} · {{ selected.status }}</p>
      <p>{{ selected.text }}</p>
      <p v-if="selected.reason">记录：{{ selected.reason }}</p>
      <template v-if="role === 'vet'">
        <ElAlert title="请核对内容完整性及引用位置。此处仅展示样例片段。" type="info" :closable="false" />
        <ElInput type="textarea" v-model="reason" placeholder="复核意见，退回时必填" />
        <div class="actions">
          <ElButton :icon="actionIcon.returnEdit" @click="update('已退回')">退回修订</ElButton
          ><ElButton :icon="actionIcon.check" type="primary" @click="update('待发布')">复核通过</ElButton>
        </div>
      </template>
      <ElButton :icon="actionIcon.publish" v-else-if="selected.status === '待发布'" type="primary" @click="update('已发布')"
        >确认发布</ElButton
      >
      <template v-else-if="selected.status === '已发布'">
        <ElInput v-model="reason" placeholder="撤回原因" /><ElButton :icon="actionIcon.undo"
          type="danger"
          plain
          @click="update('已撤回')"
          >撤回该版本</ElButton
        >
      </template>
    </section>
  </MzDrawer>
  <MzDrawer v-model="testing" title="检索测试" size="min(500px,100%)">
    <div class="stack">
      <p class="subtle">仅匹配{{ scope }}已发布的样例正文与标题，未连接向量服务。</p>
      <ElInput v-model="query" placeholder="例如：巡检" @keyup.enter="search"
        ><template #append><ElButton :icon="actionIcon.search" @click="search">检索</ElButton></template></ElInput
      >
      <p v-if="result">命中 {{ result.length }} 条</p>
      <ElCard shadow="never" v-for="d in result" :key="d.name"
        ><h3>{{ d.name }} · {{ d.version }}</h3>
        <p>{{ d.text }}</p></ElCard
      >
    </div>
  </MzDrawer>
</template>
