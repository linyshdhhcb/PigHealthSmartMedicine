<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, ref, watch } from 'vue'
import { EditorContent, useEditor } from '@tiptap/vue-3'
import StarterKit from '@tiptap/starter-kit'
import { Markdown } from '@tiptap/markdown'
import { TableKit } from '@tiptap/extension-table'
import { ElButton, ElMessage } from 'element-plus'
import { richHtml } from './richText'
import { trustedImageHtml, trustedPasteHtml, imageAlt, imageIdPattern, type TrustedImages } from './trustedImages'
import { TrustedImageNodeExtension } from './trustedImageNode'

const props = withDefaults(defineProps<{
  modelValue: string
  maxlength: number
  label?: string
  placeholder?: string
  disabled?: boolean
  compact?: boolean
  trustedImages?: TrustedImages
}>(), { label: '正文', placeholder: '输入正文，可使用工具栏排版', disabled: false, compact: false })
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()
const tick = ref(0)
const focused = ref(false)
let lastEmitted = props.modelValue
const safeHtml = (value: string) => props.trustedImages ? trustedImageHtml(value, props.trustedImages, true) : richHtml(value)
const editor = useEditor({
  // Rendering input first escapes all embedded HTML and omits network-loading
  // elements before Tiptap's restricted schema sees the result.
  content: safeHtml(props.modelValue),
  contentType: 'html',
  editable: !props.disabled,
  extensions: [
    StarterKit.configure({
      link: false, underline: false, horizontalRule: false, codeBlock: false, code: false,
      heading: { levels: [1, 2, 3] },
    }),
    TableKit.configure({ table: { resizable: false } }),
    Markdown,
    ...(props.trustedImages ? [TrustedImageNodeExtension(props.trustedImages)] : []),
  ],
  editorProps: {
    ...(props.trustedImages ? { transformPastedHTML: (html: string) => trustedPasteHtml(html, props.trustedImages!) } : {}),
    attributes: { class: 'mz-rich-content mz-rich-input', role: 'textbox', 'aria-multiline': 'true', 'aria-label': props.label },
  },
  onUpdate({ editor }) {
    tick.value++
    // Leave an unmodified legacy string exactly as it was. Once the user edits,
    // serialize visual formatting as Markdown, not raw HTML or editor JSON.
    const value = props.trustedImages || editor.getText().trim() ? editor.getMarkdown().trim() : ''
    lastEmitted = value
    emit('update:modelValue', value)
  },
  onSelectionUpdate() { tick.value++ },
  onTransaction() { tick.value++ },
})
watch(() => props.modelValue, (value) => {
  if (value === lastEmitted) return
  lastEmitted = value
  editor.value?.commands.setContent(safeHtml(value), { contentType: 'html', emitUpdate: false })
  tick.value++
})
watch(() => props.disabled, value => editor.value?.setEditable(!value))
const count = computed(() => props.modelValue.length)
function active(name: string, attrs?: Record<string, unknown>) {
  void tick.value
  return editor.value?.isActive(name, attrs) ?? false
}
const empty = computed(() => { void tick.value; return editor.value?.isEmpty ?? true })
const inTable = computed(() => { void tick.value; return !!editor.value?.isActive('table') })
function click(action: string) {
  const instance = editor.value
  if (!instance || props.disabled) return
  const chain = instance.chain().focus()
  switch (action) {
    case 'paragraph': chain.setParagraph().run(); break
    case 'h2': chain.toggleHeading({ level: 2 }).run(); break
    case 'h3': chain.toggleHeading({ level: 3 }).run(); break
    case 'bold': chain.toggleBold().run(); break
    case 'italic': chain.toggleItalic().run(); break
    case 'strike': chain.toggleStrike().run(); break
    case 'bullet': chain.toggleBulletList().run(); break
    case 'ordered': chain.toggleOrderedList().run(); break
    case 'quote': chain.toggleBlockquote().run(); break
    case 'table':
      if (inTable.value) ElMessage.info('光标已在表格中，请使用表格行列操作')
      else chain.insertTable({ rows: 2, cols: 2, withHeaderRow: true }).run()
      break
    case 'row': chain.addRowAfter().run(); break
    case 'col': chain.addColumnAfter().run(); break
    case 'remove-row': chain.deleteRow().run(); break
    case 'remove-col': chain.deleteColumn().run(); break
    case 'remove-table': chain.deleteTable().run(); break
    case 'undo': chain.undo().run(); break
    case 'redo': chain.redo().run(); break
  }
}
function insertTrustedImage(id: string, alt: string) {
  if (!props.disabled && imageIdPattern.test(id) && props.trustedImages?.allowed(id)) {
    return editor.value?.chain().focus().insertContent({ type: 'trustedArticleImage', attrs: { id, alt: imageAlt(alt) } }).run() ?? false
  }
  return false
}
defineExpose({ insertTrustedImage })
const tools = [
  { action: 'paragraph', label: '正文', mark: 'paragraph' },
  { action: 'h2', label: '标题 2', mark: 'heading', attrs: { level: 2 } },
  { action: 'h3', label: '标题 3', mark: 'heading', attrs: { level: 3 } },
  { action: 'bold', label: '加粗', mark: 'bold' },
  { action: 'italic', label: '斜体', mark: 'italic' },
  { action: 'strike', label: '删除线', mark: 'strike' },
  { action: 'bullet', label: '项目列表', mark: 'bulletList' },
  { action: 'ordered', label: '编号列表', mark: 'orderedList' },
  { action: 'quote', label: '引用块', mark: 'blockquote' },
  { action: 'table', label: '插入表格', mark: 'table' },
  { action: 'undo', label: '撤销', mark: '' },
  { action: 'redo', label: '重做', mark: '' },
]
</script>
<template>
  <section class="mz-rich-editor" :class="{ 'is-compact': compact, 'is-focused': focused, 'is-over': count > maxlength }"
    @focusin="focused = true" @focusout="focused = false">
    <div class="mz-rich-toolbar" role="toolbar" :aria-label="label + '排版工具'">
      <ElButton :icon="actionIcon.editor[tool.action]" v-for="tool in tools" :key="tool.action" size="small"
        :type="tool.mark && active(tool.mark, tool.attrs) ? 'primary' : 'default'"
        :plain="!!tool.mark && active(tool.mark, tool.attrs)"
        :aria-pressed="tool.mark ? active(tool.mark, tool.attrs) : undefined"
        :disabled="disabled || !editor" @mousedown.prevent @click="click(tool.action)">{{ tool.label }}</ElButton>
    </div>
    <div v-if="inTable" class="mz-rich-toolbar mz-rich-table-toolbar" role="toolbar" aria-label="表格编辑">
      <ElButton :icon="actionIcon.rowAdd" size="small" :disabled="disabled" @mousedown.prevent @click="click('row')">添加行</ElButton>
      <ElButton :icon="actionIcon.colAdd" size="small" :disabled="disabled" @mousedown.prevent @click="click('col')">添加列</ElButton>
      <ElButton :icon="actionIcon.rowDelete" size="small" :disabled="disabled" @mousedown.prevent @click="click('remove-row')">删除行</ElButton>
      <ElButton :icon="actionIcon.colDelete" size="small" :disabled="disabled" @mousedown.prevent @click="click('remove-col')">删除列</ElButton>
      <ElButton :icon="actionIcon.tableDelete" size="small" :disabled="disabled" @mousedown.prevent @click="click('remove-table')">删除表格</ElButton>
    </div>
    <div class="mz-rich-surface">
      <span v-if="empty" class="mz-rich-placeholder" aria-hidden="true">{{ placeholder }}</span>
      <EditorContent :editor="editor" />
    </div>
    <footer class="mz-rich-footer">
      <span>{{ count > maxlength ? '超出长度限制，请删减内容后保存' : trustedImages ? '支持标题、列表、引用、表格和授权文章配图' : '支持标题、列表、引用、表格；自动保留排版' }}</span>
      <span :class="{ 'is-over': count > maxlength }" aria-live="polite">{{ count }}/{{ maxlength }}</span>
    </footer>
  </section>
</template>
<style scoped>
.mz-rich-editor { min-width: 0; width: 100%; border: 1px solid var(--mz-control-line, var(--el-border-color)); border-radius: 8px; background: var(--mz-surface, var(--el-bg-color)); overflow: hidden; }
.mz-rich-editor.is-focused { border-color: var(--mz-primary, var(--el-color-primary)); box-shadow: 0 0 0 1px var(--mz-primary, var(--el-color-primary)); }
.mz-rich-editor.is-over { border-color: var(--el-color-danger); }
.mz-rich-editor { container-type:inline-size; }
.mz-rich-toolbar { display:grid; grid-template-columns:repeat(6, minmax(0, 1fr)); gap:8px; padding:8px; border-bottom:1px solid var(--el-border-color-lighter); background:var(--mz-page, var(--el-fill-color-light)); }
.mz-rich-toolbar .el-button { min-height:32px; font-size:13px; padding-inline:4px; }
.mz-rich-toolbar .el-button + .el-button { margin-left: 0; }
.mz-rich-table-toolbar { grid-template-columns:repeat(5, minmax(0, 1fr)); }
@container (max-width:600px) {
  .mz-rich-toolbar { grid-template-columns:repeat(4, minmax(0, 1fr)); }
  .mz-rich-table-toolbar { grid-template-columns:repeat(auto-fit, minmax(84px, 1fr)); }
}
@container (max-width:399px) {
  .mz-rich-toolbar { grid-template-columns:repeat(3, minmax(0, 1fr)); gap:6px; }
}
@container (max-width:279px) {
  .mz-rich-toolbar { grid-template-columns:repeat(2, minmax(0, 1fr)); }
}
.mz-rich-surface { position: relative; padding: 0; }
.mz-rich-placeholder { position:absolute; top:12px; left:12px; color:var(--el-text-color-placeholder); pointer-events:none; }
.mz-rich-surface :deep(.mz-rich-input) { min-height: 240px; padding:12px; outline: none; overflow: auto; }
.is-compact .mz-rich-surface :deep(.mz-rich-input) { min-height: 124px; }
.mz-rich-surface :deep(.selectedCell) { background:var(--mz-row-selected, var(--el-color-primary-light-9)); }
.mz-rich-footer { display:flex; justify-content:space-between; align-items:center; padding:8px 12px; gap:8px; border-top:1px solid var(--el-border-color-lighter); color:var(--mz-muted, var(--el-text-color-secondary)); font-size:12px; line-height:18px; }
.mz-rich-footer .is-over { color:var(--el-color-danger); }
@media(max-width:760px) { .mz-rich-toolbar .el-button { min-height:44px; } .mz-rich-footer { flex-wrap:wrap; } }
</style>
