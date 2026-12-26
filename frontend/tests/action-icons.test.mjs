import assert from 'node:assert/strict'
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { parse } from 'vue/compiler-sfc'

const root = fileURLToPath(new URL('../src/', import.meta.url))
const controls = new Set([
  'ElButton', 'ElLink', 'ElMenuItem', 'ElDropdownItem', 'ElRadioButton', 'ElSegmented', 'ElTabPane',
])

function hasProp(node, name) {
  return node.props.some(p => p.name === name || (p.name === 'bind' && p.arg?.content === name))
}

function slot(node, name) {
  return node.children.find(c =>
    c.tag === 'template' && c.props.some(p => p.name === 'slot' && p.arg?.content === name)
  )
}

function hasGraphic(node) {
  if (['HugeiconsIcon', 'ElIcon', 'img', 'svg', 'ElAvatar'].includes(node.tag)) return true
  if (node.tag === 'component' && node.props.some(p => p.exp?.content.includes('actionIcon.'))) return true
  if (node.tag === 'template' && node.props.some(p => p.arg?.content === 'icon')) return true
  return node.children?.some(hasGraphic) ?? false
}

function hasText(node) {
  // Vue template text and interpolation nodes, including text wrapped in a label.
  if (node.type === 2) return !!node.content.trim()
  return node.type === 5 || !!node.children?.some(hasText)
}

test('Web 操作使用图标，纯图标按钮具备可访问名称，确认浮层提供带图标的操作区', () => {
  const issues = []
  for (const file of readdirSync(root, { recursive: true })) {
    if (!file.endsWith('.vue')) continue
    const { descriptor, errors } = parse(readFileSync(join(root, file), 'utf8'), { filename: file })
    assert.deepEqual(errors, [])
    function visit(node) {
      const where = () => `${file}:${node.loc.start.line} <${node.tag}>`
      if (node.tag === 'button') issues.push(where() + ' 请使用 Element Plus 的 ElButton')
      if (controls.has(node.tag)) {
        const icon = hasProp(node, 'icon')
        // A tab's content can have its own toolbar even when the label lacks an icon.
        const graphic = node.tag === 'ElTabPane' ? slot(node, 'label')?.children.some(hasGraphic) : hasGraphic(node)
        if (!icon && !graphic) issues.push(where() + ' 缺少图标')
        if (node.tag === 'ElButton') {
          if (icon && graphic) issues.push(where() + ' 重复指定图标')
          if (!hasText(node) && !hasProp(node, 'aria-label')) issues.push(where() + ' 缺少 aria-label')
        }
      }
      if (node.tag === 'ElPopconfirm') {
        const actions = slot(node, 'actions')?.children.filter(c => c.tag === 'ElButton')
        if (!actions || actions.length < 2) issues.push(where() + ' 缺少确认和取消操作')
      }
      node.children?.forEach(visit)
    }
    if (descriptor.template) visit(descriptor.template.ast)
  }
  assert.deepEqual(issues, [])
})
