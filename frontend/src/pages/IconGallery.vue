<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref } from 'vue'
import { ElLink, ElButton, ElSegmented, ElSwitch } from 'element-plus'
import { useRouter } from 'vue-router'
import { iconGroups } from '@/prototype/icons'

const router = useRouter()
const size = ref(72)
const dark = ref(false)
</script>

<template>
  <main
    class="gallery"
    :class="{ night: dark, expanded: size === 192 }"
    :style="{ '--art-size': size + 'px' }"
  >
    <header>
      <h1>牧知 · 功能图标</h1>
      <div class="actions">
        <ElSegmented
          v-model="size"
          aria-label="图标尺寸"
          :options="[40, 72, 192].map((value) => ({ label: value + ' px', value }))"
        >
          <template #default="{ item }">
            <span class="mz-option-label"><component :is="actionIcon.fit" />{{ typeof item === 'object' ? item.label : item }}</span>
          </template>
        </ElSegmented>
        <ElSwitch v-model="dark" aria-label="深色背景" active-text="深色背景" />
        <ElButton :icon="actionIcon.back" @click="router.push('/')">返回工作台</ElButton>
      </div>
    </header>
    <section v-for="group in iconGroups" :key="group.title">
      <h2>{{ group.title }}</h2>
      <div class="art-grid">
        <figure v-for="(label, key) in group.items" :key="key">
          <img :src="'/icons/' + key + '.svg'" alt="" :width="size" :height="size" />
          <figcaption>{{ label }}</figcaption>
          <ElLink
            :icon="actionIcon.download"
            :href="'/icons/' + key + '.svg'"
            :download="key + '.svg'"
            :aria-label="'下载' + label + ' SVG'"
            >{{ key }}.svg</ElLink
          >
        </figure>
      </div>
    </section>
  </main>
</template>

<style scoped>
.gallery {
  min-height: 100vh;
  padding: 30px 4%;
  background: #fff;
  color: #183639;
}
.night {
  background: #10232c;
  color: #f0f8fa;
  --el-text-color-primary: #e4f5ee;
}
header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
h1 {
  font-size: 24px;
  font-weight: 700;
}
h2 {
  font-size: 17px;
  font-weight: 600;
  margin: 24px 0 8px;
  border-bottom: 1px solid #87969140;
  padding-bottom: 10px;
}
.art-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(max(124px, calc(var(--art-size) + 36px)), 1fr));
}
figure {
  display: grid;
  justify-items: center;
  padding: 10px 0;
  gap: 4px;
  font-size: 14px;
}
a.el-link {
  font-size: 12px;
  color: #547177;
}
.night a.el-link {
  color: #b9d6db;
}
.night {
  --el-color-primary: #72dfc4;
  --el-switch-on-color: #007c60;
}
@media (min-width: 825px) and (max-width: 1618px) {
  .gallery:not(.expanded) .art-grid {
    grid-template-columns: repeat(5, 1fr);
  }
  .gallery:not(.expanded) section:last-child .art-grid {
    grid-template-columns: repeat(6, 1fr);
  }
}
</style>
