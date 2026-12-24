<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElCard, ElTable, ElTableColumn, ElInput } from 'element-plus'
import { nav, useDemo, areas, batches, type Page, type Role } from './model'
const props = defineProps<{ role: Role; page: Page }>()
const demo = useDemo()
const search = ref('')
const directory = computed<Record<string, string[][]>>(() => ({
  farm: [
    ['批次编号', '栏位', '存栏数量', '责任人员'],
    ...areas
      .slice(0, props.role === 'worker' ? 2 : 4)
      .map((a, i) => [batches[i], a, [320, 328, 298, 340][i] + ' 头', demo.checks[i].person]),
  ],
  team: [
    ['姓名', '角色', '责任范围'],
    ['陈小禾', '养殖人员', '1 号舍'],
    ['郑凯', '养殖人员', '2 号舍'],
    ['孙涛', '养殖人员', '3 号舍'],
    ['周雨晴', '兽医', '全场'],
    ['赵明', '兽医', '全场'],
    ['林知远', '猪场管理者', '全场'],
  ],
  access: [
    ['猪场', '管理账号', '状态'],
    ['青禾示范猪场', '林知远', '已开通'],
    ['云岭第二猪场', '方佳', '已开通'],
  ],
  models: [
    ['配置名称', '用途', '允许范围', '演示状态'],
    ['本地对话模型', '问答', '已授权资料', '在线'],
    ['中文向量模型', '文档向量化', '已复核资料', '在线'],
    ['本地重排模型', '检索重排', '已授权片段', '在线'],
  ],
  logs: [['事件编号', '平台事件'], ...demo.logs.map((t, i) => ['EV-' + (demo.logs.length - i), t])],
}))
const list = computed(() => directory.value[props.page])
</script>
<template>
  <ElCard shadow="never">
    <div class="section-title wrap">
      <h2>{{ nav[page][0] }}</h2>
      <ElInput v-model="search" clearable placeholder="搜索当前列表" style="width: 200px" />
    </div>
    <ElTable
      :row-style="{ height: '49px' }"
      class="records"
      :data="list.slice(1).filter((row) => row.join(' ').includes(search.trim()))"
    >
      <ElTableColumn v-for="(title, i) in list[0]" :label="title" :key="title" min-width="150"
        ><template #default="{ row }">{{ row[i] }}</template></ElTableColumn
      >
    </ElTable>
  </ElCard>
</template>
