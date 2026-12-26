<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import { BookOpen01Icon, FileCodeIcon } from '@hugeicons/core-free-icons'
import { ElAlert, ElButton, ElEmpty, ElImage, ElOption, ElPagination, ElSelect, ElSkeleton, ElTable, ElTableColumn, ElTabPane, ElTabs } from 'element-plus'
import { decodeText, type PreviewKind } from './attachment'
import { docxText, epub, odt, rasterUrls, readArchive, readDelimited, rtfText, slides, spreadsheet, workbook, type Archive, type Grid, type Section } from './structured'
const props = defineProps<{ file: Blob; kind: PreviewKind; extension: string }>()
const emit = defineEmits<{ error: [error: Error] }>()
const loading = ref(true), selected = ref(0), rowPage = ref(1), colPage = ref(1), textPage = ref(1), tab = ref('read')
const sheets = ref<{title:string;path:string}[]>([]), sections=ref<Section[]>([])
const grid = shallowRef<Grid>()
const rawRtf = ref('')
const images = ref<{url:string;alt:string}[]>([])
const selectedSection = computed(()=>sections.value[selected.value])
const currentText = computed(()=>selectedSection.value?.lines.join('\n\n') ?? '')
const textCount = computed(()=>Math.max(1,Math.ceil(currentText.value.length/25000)))
const readingText = computed(()=>currentText.value.slice((textPage.value-1)*25000,textPage.value*25000))
const columns = computed(()=>grid.value?.headers.slice((colPage.value-1)*24,colPage.value*24)??[])
const rowData = computed(()=>grid.value?.rows.slice((rowPage.value-1)*50,rowPage.value*50).map((row,i)=>({...row,__row:row.__row??String((rowPage.value-1)*50+i+1)}))??[])
const columnCount = computed(()=>Math.ceil((grid.value?.headers.length??0)/24))
let files:Archive|undefined, alive=true, ticket=0
function revoke(){for(const x of images.value)URL.revokeObjectURL(x.url);images.value=[]}
async function change(){
  rowPage.value=colPage.value=textPage.value=1
  const thisTicket=++ticket
  revoke()
  try{
    if(files&&props.kind==='xlsx')grid.value=spreadsheet(files,sheets.value[selected.value]!.path)
    if(files&&selectedSection.value){
      const next=await rasterUrls(files,selectedSection.value.images)
      if(alive&&thisTicket===ticket)images.value=next
      else for(const x of next)URL.revokeObjectURL(x.url)
    }
  }catch(e){if(alive&&thisTicket===ticket)emit('error',new Error(e instanceof Error?e.message:'结构化原件无法读取'))}
}
onMounted(async()=>{
  try{
    if(props.kind==='csv')grid.value=await readDelimited(props.file,props.extension)
    else if(props.kind==='rtf'){
      rawRtf.value=await decodeText(props.file)
      sections.value=[{title:'RTF 原文内容',lines:[rtfText(rawRtf.value)],images:[]}]
    }else{
      files=await readArchive(props.file)
      if(!alive)return
      switch(props.kind){
        case 'xlsx': sheets.value=workbook(files);if(!sheets.value.length)throw new Error('原件没有可读取的工作表');break
        case 'pptx': sections.value=slides(files);break
        case 'epub': sections.value=epub(files);break
        case 'odt': sections.value=odt(files);break
        case 'docx': sections.value=docxText(files);break
      }
      if(props.kind!=='xlsx'&&!sections.value.length)throw new Error('原件没有可读取的章节')
      await change()
    }
  }catch(e){if(alive)emit('error',new Error(e instanceof Error?e.message:'结构化原件无法读取'))}
  finally{if(alive)loading.value=false}
})
watch(selected,()=>{void change()})
onBeforeUnmount(()=>{alive=false;++ticket;revoke();files=undefined;grid.value=undefined;sections.value=[];rawRtf.value=''})
</script>
<template>
  <ElSkeleton v-if="loading" animated :rows="5"/>
  <section v-else class="structured-preview">
    <ElAlert type="info" :closable="false" show-icon
      :title="kind === 'csv' ? '原始表格数据（不执行公式）' : '从原件直接提取的结构化预览 · 不保证原始版式、动画或公式计算结果'"/>
    <div v-if="sheets.length || sections.length > 1" class="structured-controls">
      <ElSelect v-model="selected" :aria-label="sheets.length ? '工作表' : '原件章节'" style="width: min(100%, 320px)">
        <ElOption v-for="(item,i) in sheets.length?sheets:sections" :key="i" :value="i" :label="item.title"/>
      </ElSelect>
      <span>{{ selected + 1 }} / {{ sheets.length || sections.length }}</span>
      <ElButton :icon="actionIcon.prev" :disabled="selected===0" @click="selected--">上一项</ElButton>
      <ElButton :icon="actionIcon.next" :disabled="selected+1>=(sheets.length||sections.length)" @click="selected++">下一项</ElButton>
    </div>
    <template v-if="grid">
      <div class="structured-controls">
        <span>{{ grid.rows.length }} 行 · {{ grid.headers.length }} 列</span>
        <template v-if="columnCount>1">
          <ElButton :icon="actionIcon.prev" :disabled="colPage<=1" @click="colPage--">上一组列</ElButton>
          <span>{{colPage}} / {{columnCount}}</span>
          <ElButton :icon="actionIcon.next" :disabled="colPage>=columnCount" @click="colPage++">下一组列</ElButton>
        </template>
      </div>
      <ElTable :data="rowData" border max-height="440" empty-text="原件为空表">
        <ElTableColumn prop="__row" label="行" width="65" fixed/>
        <ElTableColumn v-for="col in columns" :key="col" :prop="col" :label="col" min-width="140" show-overflow-tooltip/>
      </ElTable>
      <ElPagination v-model:current-page="rowPage" :page-size="50" :total="grid.rows.length" small layout="prev,pager,next" :pager-count="5"/>
    </template>
    <template v-else-if="selectedSection">
      <h3>{{selectedSection.title}}</h3>
      <ElTabs v-if="kind==='rtf'" v-model="tab">
        <ElTabPane label="原件阅读" name="read">
          <template #label><span class="mz-option-label"><HugeiconsIcon :icon="BookOpen01Icon" :size="16" aria-hidden="true" />原件阅读</span></template>
          <pre>{{readingText}}</pre>
        </ElTabPane>
        <ElTabPane label="RTF 源文" name="source">
          <template #label><span class="mz-option-label"><HugeiconsIcon :icon="FileCodeIcon" :size="16" aria-hidden="true" />RTF 源文</span></template>
          <pre>{{rawRtf.slice((textPage-1)*25000,textPage*25000)}}</pre>
        </ElTabPane>
      </ElTabs>
      <pre v-else>{{readingText}}</pre>
      <ElPagination v-if="textCount>1 || (kind==='rtf' && tab==='source' && rawRtf.length>25000)" v-model:current-page="textPage"
        :page-size="1" :total="kind==='rtf'&&tab==='source'?Math.max(1,Math.ceil(rawRtf.length/25000)):textCount" small layout="prev,pager,next" :pager-count="5"/>
      <ElEmpty v-if="!readingText.trim()&&!images.length" description="该页无可提取文字或栅格图片"/>
      <ElImage v-for="im in images" :key="im.url" :src="im.url" :alt="im.alt" fit="contain" class="section-image"/>
    </template>
  </section>
</template>
<style scoped>
.structured-preview { display:grid;gap:12px;min-width:0; }
.structured-controls { display:flex;flex-wrap:wrap;align-items:center;gap:8px; }
.structured-controls :deep(.el-button){margin-left:0}
.structured-preview pre {white-space:pre-wrap;overflow-wrap:anywhere;font-size:14px;line-height:1.8;padding:12px;margin:0;background:var(--el-fill-color-lighter);border-radius:6px;}
.section-image {max-width:100%;max-height:400px}
.structured-preview :deep(.el-table){max-width:100%}
</style>
