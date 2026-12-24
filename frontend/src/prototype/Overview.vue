<script setup lang="ts">
import { computed, defineAsyncComponent } from 'vue'
import { ElCard, ElButton, ElStatistic } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import ArrowRight01Icon from '@hugeicons/core-free-icons/ArrowRight01Icon'
import { useDemo, type Role, type Page } from './model'
const FarmCharts = defineAsyncComponent(() => import('./FarmCharts.vue'))

const props = defineProps<{ role: Role; stats: boolean }>()
defineEmits<{ navigate: [page: Page] }>()
const demo = useDemo()
type Metric = [string, string, number, string, Page]
const statsByRole = computed<Record<Role, Metric[]>>(() => {
  const vet = demo.reports.filter((r) => r.owner === '周雨晴')
  const worker = demo.reports.filter((r) => r.reporter === '陈小禾')
  const tasks = demo.checks.filter((t) => t.person === '陈小禾')
  const publicDocs = demo.docs.filter((d) => d.scope === '公共库')
  return {
    manager: [
      ['herd', '存栏总数', 1286, '头', 'farm'],
      ['inspection', '今日巡检', demo.checks.filter((c) => c.done).length, '/ 4 项', 'checks'],
      ['incident', '待分派异常', demo.reports.filter((r) => !r.owner).length, '条', 'reports'],
      ['members', '在岗人员', 6, '人', 'team'],
    ],
    worker: [
      ['inspection', '待巡检', tasks.filter((t) => !t.done).length, '项', 'checks'],
      ['assignment', '待执行', worker.filter((r) => r.state === '执行中').length, '项', 'reports'],
      ['incident', '我上报的异常', worker.length, '条', 'reports'],
      ['herd', '责任区存栏', 648, '头', 'farm'],
    ],
    vet: [
      ['triage', '待接诊', vet.filter((r) => r.state === '待接诊').length, '条', 'queue'],
      [
        'case',
        '在办病例',
        vet.filter((r) => ['执行中', '受阻', '待复查'].includes(r.state)).length,
        '例',
        'cases',
      ],
      ['followup', '待复查', vet.filter((r) => r.state === '待复查').length, '例', 'cases'],
      [
        'review',
        '待复核资料',
        demo.docs.filter((d) => d.status === '待复核' && d.reviewer !== '赵明').length,
        '份',
        'review',
      ],
    ],
    admin: [
      ['farm', '已开通猪场', 2, '家', 'access'],
      ['knowledge', '公共文档', publicDocs.length, '份', 'library'],
      ['review', '待专业复核', publicDocs.filter((d) => d.status === '待复核').length, '份', 'library'],
      ['model', '在线模型', 3, '个', 'models'],
    ],
  }
})
const shortcuts: Record<Role, [string, string, Page][]> = {
  manager: [],
  vet: [
    ['assistant', '智能问答', 'ai'],
    ['evidence', '专业复核', 'review'],
    ['case', '病例与复查', 'cases'],
  ],
  worker: [
    ['assistant', '智能问答', 'ai'],
    ['herd', '猪群档案', 'farm'],
    ['assignment', '处置反馈', 'reports'],
  ],
  admin: [
    ['knowledge', '公共知识库', 'library'],
    ['permission', '账号与猪场', 'access'],
    ['audit', '审计日志', 'logs'],
  ],
}
</script>

<template>
  <h1 v-if="stats">统计分析</h1>
  <section class="metrics" aria-label="今日概览">
    <ElCard
      v-for="[icon, label, value, unit, target] in statsByRole[role]"
      :key="label"
      shadow="never"
      :body-style="{ padding: '0' }"
    >
      <div class="metric-content">
        <div>
          <ElButton link @click="$emit('navigate', target)"
            >{{ label }}<HugeiconsIcon :icon="ArrowRight01Icon" :size="14"
          /></ElButton>
          <ElStatistic
            :value="value"
            group-separator=","
            :value-style="{ fontWeight: 700, fontSize: '30px', color: '#142f31' }"
            ><template #suffix
              ><span class="unit">{{ unit }}</span></template
            ></ElStatistic
          >
        </div>
        <img width="72" height="72" :src="'/icons/' + icon + '.svg'" alt="" />
      </div>
    </ElCard>
  </section>
  <FarmCharts v-if="role === 'manager'" :stats="stats" />
  <ElCard v-else shadow="never" :body-style="{ padding: '14px 22px' }">
    <div class="shortcuts">
      <h2>快捷入口</h2>
      <ElButton
        v-for="[icon, label, target] in shortcuts[role]"
        :key="icon"
        text
        size="large"
        @click="$emit('navigate', target)"
      >
        <img class="shortcut-image" width="40" height="40" :src="'/icons/' + icon + '.svg'" alt="" />{{
          label
        }}
      </ElButton>
    </div>
  </ElCard>
</template>
