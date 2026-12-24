import { defineStore } from 'pinia'
import { ref } from 'vue'
import DashboardSquare02Icon from '@hugeicons/core-free-icons/DashboardSquare02Icon'
import BarnsIcon from '@hugeicons/core-free-icons/BarnsIcon'
import Task01Icon from '@hugeicons/core-free-icons/Task01Icon'
import Alert02Icon from '@hugeicons/core-free-icons/Alert02Icon'
import AiChat02Icon from '@hugeicons/core-free-icons/AiChat02Icon'
import UserGroupIcon from '@hugeicons/core-free-icons/UserGroupIcon'
import BookOpen01Icon from '@hugeicons/core-free-icons/BookOpen01Icon'
import StethoscopeIcon from '@hugeicons/core-free-icons/StethoscopeIcon'
import File02Icon from '@hugeicons/core-free-icons/File02Icon'
import ChartLineData01Icon from '@hugeicons/core-free-icons/ChartLineData01Icon'
import UserShield01Icon from '@hugeicons/core-free-icons/UserShield01Icon'
import Database01Icon from '@hugeicons/core-free-icons/Database01Icon'
import FileValidationIcon from '@hugeicons/core-free-icons/FileValidationIcon'
import Activity01Icon from '@hugeicons/core-free-icons/Activity01Icon'

export const roles = {
  manager: { role: '猪场管理者', name: '林知远', greeting: '林场长' },
  worker: { role: '养殖人员', name: '陈小禾', greeting: '小禾' },
  vet: { role: '兽医', name: '周雨晴', greeting: '周医生' },
  admin: { role: '系统管理员', name: '许晨', greeting: '许晨' },
}
export type Role = keyof typeof roles
export const nav = {
  home: ['工作台', DashboardSquare02Icon],
  farm: ['猪群档案', BarnsIcon],
  checks: ['健康巡检', Task01Icon],
  reports: ['异常管理', Alert02Icon],
  team: ['成员与分工', UserGroupIcon],
  stats: ['统计分析', ChartLineData01Icon],
  queue: ['接诊队列', StethoscopeIcon],
  cases: ['病例与复查', File02Icon],
  ai: ['智能问答', AiChat02Icon],
  library: ['知识库管理', BookOpen01Icon],
  review: ['专业复核', FileValidationIcon],
  models: ['模型管理', Database01Icon],
  access: ['账号与猪场', UserShield01Icon],
  logs: ['审计日志', Activity01Icon],
} as const
export type Page = keyof typeof nav
export const menus: Record<Role, Page[]> = {
  manager: ['home', 'farm', 'checks', 'reports', 'stats', 'team', 'ai', 'library'],
  worker: ['home', 'checks', 'reports', 'farm', 'ai'],
  vet: ['home', 'queue', 'cases', 'farm', 'ai', 'review'],
  admin: ['home', 'access', 'library', 'models', 'logs'],
}
export const areas = ['1 号舍 · A 栏', '1 号舍 · B 栏', '2 号舍 · A 栏', '3 号舍 · C 栏']
export const batches = ['QH-2612-01', 'QH-2612-02', 'QH-2611-08', 'QH-2611-09']
export const reviewers = ['周雨晴', '赵明']
export const sampleDocs = [
  {
    name: '猪舍日常巡检规范',
    version: 'v3',
    scope: '公共库',
    text: '每次巡检需核对猪舍、栏位与批次。登记观察时间、数量及结果，发现异常时保留现场描述。',
    position: '第 2 页 · 巡检记录',
    status: '已发布',
  },
  {
    name: '异常上报与交接指引',
    version: 'v2',
    scope: '公共库',
    text: '现场无法确认数量时，标为待核实。提交后由值班兽医接手，退回补充时需注明缺失信息。',
    position: '第 4 页 · 现场上报',
    status: '已发布',
  },
  {
    name: '批次转栏核对清单',
    version: 'v1',
    scope: '公共库',
    text: '核对原栏位和目标栏位，记录移动数量、经办人和发生时间。已生成的任务需要重新核对位置。',
    position: '第 1 页 · 转栏',
    status: '待复核',
  },
  {
    name: '青禾一场交班记录规范',
    version: 'v2',
    scope: '场内私有库',
    text: '交接时列出尚未完成的任务、责任人和原定期限。',
    position: '正文块 2',
    status: '已发布',
  },
]
export type Doc = (typeof sampleDocs)[number] & { reviewer?: string; reason?: string }
export type Incident = {
  id: string
  area: number
  summary: string
  time: string
  reporter: string
  owner: string
  state: string
  priority: string
  count: string
  note?: string
  plan?: string
  feedback?: string
}
export const useDemo = defineStore('prototype', () => {
  const docs = ref<Doc[]>(structuredClone(sampleDocs))
  const reports = ref<Incident[]>([
    {
      id: 'YC-024',
      area: 0,
      summary: '采食量较昨日减少',
      time: '09:32',
      reporter: '陈小禾',
      owner: '',
      state: '待分派',
      priority: '紧急',
      count: '3',
    },
    {
      id: 'YC-023',
      area: 2,
      summary: '饮水设备流量偏低',
      time: '09:15',
      reporter: '郑凯',
      owner: '',
      state: '待分派',
      priority: '普通',
      count: '待核实',
    },
    {
      id: 'YC-022',
      area: 1,
      summary: '栏内活动量下降',
      time: '08:56',
      reporter: '陈小禾',
      owner: '周雨晴',
      state: '待接诊',
      priority: '紧急',
      count: '2',
    },
    {
      id: 'YC-021',
      area: 3,
      summary: '舍内温度波动',
      time: '08:23',
      reporter: '孙涛',
      owner: '赵明',
      state: '接诊中',
      priority: '普通',
      count: '待核实',
    },
    {
      id: 'YC-020',
      area: 0,
      summary: '晨间观察记录待补充',
      time: '08:10',
      reporter: '陈小禾',
      owner: '周雨晴',
      state: '待复查',
      priority: '普通',
      count: '1',
      plan: '补录晨间观察时间和现场描述',
      feedback: '已于 09:10 完成记录。',
    },
    {
      id: 'YC-019',
      area: 1,
      summary: '夜间巡查发现围栏松动',
      time: '07:48',
      reporter: '陈小禾',
      owner: '周雨晴',
      state: '执行中',
      priority: '普通',
      count: '待核实',
      plan: '核对围栏维修情况并反馈现场结果',
    },
  ])
  const checks = ref(
    areas.map((area, i) => ({
      area,
      batch: batches[i],
      name: ['早间环境巡检', '日常健康巡检', '设施安全巡检', '通风设备巡检'][i],
      person: ['陈小禾', '陈小禾', '郑凯', '孙涛'][i],
      deadline: ['10:00', '11:00', '10:30', '09:00'][i],
      done: i === 3,
      result: '',
    })),
  )
  const logs = ref([
    '公共库 · 巡检规范 v3 发布',
    '模型服务 · 可用性检测完成',
    '青禾一场 · 管理者任命已确认',
  ])
  return { docs, reports, checks, logs }
})
