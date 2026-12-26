<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, ref } from 'vue'
import {
  ElButton,
  ElCard,
  ElForm,
  ElFormItem,
  ElInput,
  ElOption,
  ElSelect,
  ElTable,
  ElTableColumn,
  ElTag,
  ElMessage,
  ElDescriptions,
  ElDescriptionsItem,
  ElSegmented,
  ElRadioGroup,
  ElRadio,
  ElInputNumber,
  ElCheckbox,
  ElAlert,
} from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import Add01Icon from '@hugeicons/core-free-icons/Add01Icon'
import ArrowRight01Icon from '@hugeicons/core-free-icons/ArrowRight01Icon'
import { areas, batches, reviewers, useDemo, type Incident, type Role, type Page } from './model'

const props = defineProps<{ role: Role; page: Page }>()
defineEmits<{ navigate: [page: Page] }>()
const demo = useDemo()
const worker = props.role === 'worker'
const vet = props.role === 'vet'
const home = props.page === 'home'
const checks = computed(() => demo.checks.filter((c) => !worker || c.person === '陈小禾'))
const selected = ref<Incident>()
const opened = ref(false)
const owner = ref('')
const response = ref('')
const filter = ref('全部')
const statusOptions = vet
  ? ['全部', '待接诊', '接诊中', '待复查']
  : worker
    ? ['全部', '执行中', '待补充', '已结案']
    : ['全部', '待分派', '待接诊', '接诊中']
const rows = computed(() =>
  demo.reports.filter((r) => {
    if (worker && r.reporter !== '陈小禾') return false
    if (vet && r.owner !== '周雨晴') return false
    if (props.page === 'cases' && !r.plan) return false
    if (vet && props.page !== 'cases' && r.state === '已结案') return false
    return filter.value === '全部' || r.state === filter.value
  }),
)
const title =
  props.page === 'cases'
    ? '病例与复查'
    : vet
      ? '接诊队列'
      : worker
        ? '我的异常与处置'
        : home
          ? '异常动态'
          : '异常管理'
const reportDialog = ref(false)
const task = ref<number>()
const area = ref(0)
const desc = ref('')
const outcome = ref('发现异常')
const urgent = ref('普通')
const unknown = ref(false)
const count = ref(1)
function prepare(i?: number) {
  task.value = i
  area.value = i ?? 0
  desc.value = ''
  outcome.value = i === undefined ? '发现异常' : '正常'
  urgent.value = '普通'
  unknown.value = false
  count.value = 1
  reportDialog.value = true
}
function submit() {
  const problem = outcome.value === '发现异常'
  if (!desc.value.trim() || (problem && !unknown.value && !count.value))
    return ElMessage.warning('请填写完整的现场记录')
  if (problem) {
    demo.reports.unshift({
      id: 'YC-' + String(19 + demo.reports.length).padStart(3, '0'),
      area: area.value,
      summary: desc.value.trim(),
      reporter: '陈小禾',
      time: '09:45',
      owner: '',
      state: '待分派',
      priority: urgent.value,
      count: unknown.value ? '待核实' : String(count.value),
    })
  }
  if (task.value !== undefined) {
    const t = demo.checks[task.value]
    t.done = true
    t.result = desc.value.trim()
  }
  reportDialog.value = false
  ElMessage.success(problem ? '已上报，等待管理者分派' : '巡检记录已提交')
}
function action(r: Incident) {
  if (worker) return r.state === '执行中' ? '执行反馈' : r.state === '待补充' ? '补充材料' : '查看进度'
  if (vet)
    return (
      (
        { 待接诊: '接诊', 接诊中: '制定方案', 待复查: '复查', 受阻: '调整方案' } as Record<string, string>
      )[r.state] || '查看详情'
    )
  return !r.owner ? '分派' : r.state === '待接诊' ? '改派' : '查看详情'
}
function detail(r: Incident) {
  selected.value = r
  owner.value = r.owner
  response.value = ''
  opened.value = true
}
function transition(next: string, kind: 'note' | 'feedback' | 'plan' | 'assign' | 'claim') {
  const r = selected.value!
  if (kind === 'assign') {
    if (!owner.value || owner.value === r.owner) return ElMessage.warning('请选择新的接诊兽医')
    r.owner = owner.value
  } else if (kind !== 'claim') {
    if (!response.value.trim()) return ElMessage.warning('请填写办理意见或结果')
    r[kind] = response.value.trim()
  }
  r.state = next
  opened.value = false
  ElMessage.success('状态已更新为“' + next + '”')
}
</script>

<template>
  <ElCard v-if="page === 'checks' || (worker && home)" shadow="never">
    <div class="section-title">
      <h2>{{ worker ? '我的巡检任务' : '今日巡检进度' }}</h2>
      <ElButton v-if="worker" type="primary" @click="prepare()"
        ><HugeiconsIcon :icon="Add01Icon" :size="17" />临时上报</ElButton
      >
    </div>
    <ElTable :row-style="{ height: '49px' }" :data="checks" class="records">
      <ElTableColumn prop="name" label="巡检项目" min-width="140" />
      <ElTableColumn prop="area" label="位置" min-width="115" />
      <ElTableColumn prop="batch" label="批次" min-width="130" />
      <ElTableColumn prop="person" label="执行人" width="95" />
      <ElTableColumn prop="deadline" label="截止时间" width="100" />
      <ElTableColumn label="进度" min-width="110"
        ><template #default="{ row }"
          ><ElTag :type="row.done ? 'success' : 'warning'">{{
            row.done ? '已完成' : '待执行'
          }}</ElTag></template
        ></ElTableColumn
      >
      <ElTableColumn v-if="worker" label="操作" fixed="right" width="106"
        ><template #default="{ row }"
          ><ElButton :icon="actionIcon.edit" v-if="!row.done" link type="primary" @click="prepare(areas.indexOf(row.area))"
            >填写巡检</ElButton
          ><span v-else>已提交</span></template
        ></ElTableColumn
      >
    </ElTable>
  </ElCard>
  <ElCard v-if="page !== 'checks'" shadow="never">
    <div class="section-title wrap">
      <h2>{{ title }}</h2>
      <ElButton v-if="home" link type="primary" @click="$emit('navigate', vet ? 'queue' : 'reports')"
        >查看全部<HugeiconsIcon :icon="ArrowRight01Icon" :size="15"
      /></ElButton>
      <div v-else class="actions">
        <ElSegmented
          v-if="page !== 'cases'"
          v-model="filter"
          :options="statusOptions"
          aria-label="流程状态"
        >
          <template #default="{ item }">
            <span class="mz-option-label"><component :is="actionIcon.byLabel(String(item))" />{{ item }}</span>
          </template>
        </ElSegmented>
        <ElButton :icon="actionIcon.report" v-if="worker" type="primary" @click="prepare()">临时上报</ElButton>
      </div>
    </div>
    <ElTable
      :row-style="{ height: '49px' }"
      :data="home ? rows.slice(0, 5) : rows"
      class="records"
      empty-text="当前筛选下暂无记录"
    >
      <ElTableColumn prop="id" label="编号" width="100" />
      <ElTableColumn label="猪舍 / 栏位" min-width="120"
        ><template #default="{ row }">{{ areas[row.area] }}</template></ElTableColumn
      >
      <ElTableColumn prop="summary" label="异常描述" min-width="190" show-overflow-tooltip />
      <ElTableColumn label="优先级" width="96"
        ><template #default="{ row }"
          ><ElTag :type="row.priority === '紧急' ? 'danger' : 'info'" effect="light" size="small">{{
            row.priority
          }}</ElTag></template
        ></ElTableColumn
      >
      <ElTableColumn prop="reporter" label="上报人" width="96" />
      <ElTableColumn prop="time" label="上报时间" width="102" />
      <ElTableColumn label="状态" width="110"
        ><template #default="{ row }"
          ><ElTag
            :type="row.state === '待分派' ? 'warning' : row.state === '已结案' ? 'success' : 'primary'"
            effect="plain"
            >{{ row.state }}</ElTag
          ></template
        ></ElTableColumn
      >
      <ElTableColumn label="操作" width="100" fixed="right" align="right"
        ><template #default="{ row }"
          ><ElButton :icon="actionIcon.byLabel(action(row as Incident))" link type="primary" @click="detail(row as Incident)">{{
            action(row as Incident)
          }}</ElButton></template
        ></ElTableColumn
      >
    </ElTable>
  </ElCard>

  <MzDialog
    v-model="reportDialog"
    :title="task === undefined ? '临时异常上报' : '填写巡检记录'"
    width="min(500px,94vw)"
  >
    <ElForm label-position="top">
      <ElFormItem label="责任区域">
        <ElSelect v-model="area" :disabled="task !== undefined">
          <ElOption
            v-for="(a, i) in areas.slice(0, 2)"
            :key="a"
            :value="i"
            :label="a + ' · ' + batches[i]"
          />
        </ElSelect>
      </ElFormItem>
      <ElFormItem v-if="task !== undefined" label="巡检结果"
        ><ElRadioGroup v-model="outcome"
          ><ElRadio value="正常" /><ElRadio value="发现异常" /></ElRadioGroup
      ></ElFormItem>
      <template v-if="outcome === '发现异常'">
        <ElFormItem label="受影响数量（头）"
          ><div class="actions">
            <ElInputNumber
              v-model="count"
              :min="1"
              :max="area === 0 ? 320 : 328"
              :precision="0"
              :disabled="unknown"
            /><ElCheckbox v-model="unknown">待核实</ElCheckbox>
          </div></ElFormItem
        >
        <ElFormItem label="优先级"
          ><ElRadioGroup v-model="urgent"><ElRadio value="普通" /><ElRadio value="紧急" /></ElRadioGroup
        ></ElFormItem>
      </template>
      <ElFormItem label="现场记录" required
        ><ElInput
          v-model="desc"
          type="textarea"
          :rows="3"
          placeholder="描述现场观察到的情况"
          :maxlength="160"
          show-word-limit
      /></ElFormItem>
    </ElForm>
    <template #footer
      ><ElButton :icon="actionIcon.cancel" @click="reportDialog = false">取消</ElButton
      ><ElButton :icon="actionIcon.send" type="primary" @click="submit">提交记录</ElButton></template
    >
  </MzDialog>

  <MzDrawer v-model="opened" size="min(480px,100%)" :title="selected?.id + ' · ' + title">
    <section v-if="selected" class="stack">
      <h2>{{ selected.summary }}</h2>
      <ElDescriptions :column="1" border>
        <ElDescriptionsItem label="处理状态">{{ selected.state }}</ElDescriptionsItem>
        <ElDescriptionsItem label="位置与批次"
          >{{ areas[selected.area] }} · {{ batches[selected.area] }}</ElDescriptionsItem
        >
        <ElDescriptionsItem label="上报人"
          >{{ selected.reporter }} · {{ selected.time }}</ElDescriptionsItem
        >
        <ElDescriptionsItem label="受影响数量">{{ selected.count }}</ElDescriptionsItem>
        <ElDescriptionsItem label="责任兽医">{{ selected.owner || '等待分派' }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="selected.plan && role !== 'manager'" label="现场任务">{{
          selected.plan
        }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="selected.feedback && role !== 'manager'" label="执行反馈">{{
          selected.feedback
        }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="selected.note && role !== 'manager'" label="办理意见">{{
          selected.note
        }}</ElDescriptionsItem>
      </ElDescriptions>
      <template v-if="role === 'manager' && ['待分派', '待接诊'].includes(selected.state)">
        <ElSelect v-model="owner" placeholder="选择值班兽医" aria-label="选择值班兽医"
          ><ElOption v-for="o in reviewers" :label="o" :value="o" :key="o"
        /></ElSelect>
        <ElButton :icon="actionIcon.check" type="primary" @click="transition('待接诊', 'assign')">确认分派</ElButton>
      </template>
      <ElButton :icon="actionIcon.enter"
        v-else-if="vet && selected.state === '待接诊'"
        type="primary"
        @click="transition('接诊中', 'claim')"
        >确认接诊</ElButton
      >
      <template
        v-else-if="
          (vet && ['接诊中', '待复查', '受阻'].includes(selected.state)) ||
          (worker && ['待补充', '执行中'].includes(selected.state))
        "
      >
        <ElAlert v-if="vet" title="仅用于普通现场处置，不签发用药指令。" type="info" :closable="false" />
        <ElInput
          v-model="response"
          type="textarea"
          :rows="4"
          :placeholder="worker ? '记录执行结果或补充情况' : '填写办理意见、现场任务或复查结论'"
        />
        <div class="actions">
          <template v-if="vet && selected.state === '待复查'"
            ><ElButton :icon="actionIcon.tracking" @click="transition('接诊中', 'note')">继续跟进</ElButton
            ><ElButton :icon="actionIcon.check" type="primary" @click="transition('已结案', 'note')">确认结案</ElButton></template
          >
          <template v-else-if="vet"
            ><ElButton :icon="actionIcon.returnEdit" @click="transition('待补充', 'note')">退回补充</ElButton
            ><ElButton :icon="actionIcon.task" type="primary" @click="transition('执行中', 'plan')"
              >签发现场任务</ElButton
            ></template
          >
          <ElButton :icon="actionIcon.send"
            v-else-if="selected.state === '待补充'"
            type="primary"
            @click="transition('接诊中', 'feedback')"
            >提交补充</ElButton
          >
          <template v-else
            ><ElButton :icon="actionIcon.report" @click="transition('受阻', 'feedback')">报告受阻</ElButton
            ><ElButton :icon="actionIcon.send" type="primary" @click="transition('待复查', 'feedback')"
              >提交执行结果</ElButton
            ></template
          >
        </div>
      </template>
    </section>
  </MzDrawer>
</template>
