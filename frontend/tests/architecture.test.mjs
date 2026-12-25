import test from 'node:test'
import assert from 'node:assert/strict'
import { readdirSync, readFileSync, existsSync, statSync } from 'node:fs'
import { dirname, join, relative, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const src = fileURLToPath(new URL('../src/', import.meta.url))
const list = dir => readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
  const path = join(dir, entry.name)
  return entry.isDirectory() ? list(path) : [path]
})
const sourceFiles = list(src).filter(file => /\.(ts|vue|css)$/.test(file))
const rootDir = path => relative(src, path).split(sep)[0]
const resolveImport = (source, specifier) => {
  const base = specifier.startsWith('@/') ? resolve(src, specifier.slice(2)) : resolve(dirname(source), specifier)
  return [base, base + '.ts', base + '.vue', base + '.css', join(base, 'index.ts')].find(p => existsSync(p) && statSync(p).isFile())
}
const edges = sourceFiles.flatMap(source => {
  const code = readFileSync(source, 'utf8')
  const matches = code.matchAll(/(?:\bfrom\s+|\bimport\s*\(\s*|\bimport\s+|@import\s+)["']((?:\.|@\/)[^"'\n]+)["']/g)
  return [...matches].map(m => ({ source, specifier: m[1], target: resolveImport(source, m[1]) }))
})

test('all relative and source-alias imports resolve, including lazy route and shared cross-client imports', () => {
  const unresolved = edges.filter(e => !e.target).map(e => `${relative(src, e.source)} -> ${e.specifier}`)
  assert.deepEqual(unresolved, [])
})

test('live modules do not depend on the visual prototype or legacy workspace directory', () => {
  assert.equal(existsSync(join(src, 'workspace')), false)
  assert.equal(existsSync(join(src, 'views')), false)
  const liveModules = new Set(['features', 'layouts', 'stores', 'api', 'types', 'shared'])
  assert.deepEqual(edges.filter(e => liveModules.has(rootDir(e.source)) && e.target && rootDir(e.target) === 'prototype'), [])
})

test('shared and lower-level code does not import business features or layouts', () => {
  const lower = new Set(['shared', 'api', 'types', 'stores'])
  assert.deepEqual(edges.filter(e => lower.has(rootDir(e.source)) && e.target && ['features','layouts','pages'].includes(rootDir(e.target))), [])
})

test('all app modal entrypoints share the fullscreen header (dialogs, drawers and message boxes)', () => {
  const base = join(src, 'shared', 'components', 'overlay') + sep
  const bypass = sourceFiles.filter(file => !file.startsWith(base) && /\b(?:ElDialog|ElDrawer|ElMessageBox)\b|<el-(?:dialog|drawer)\b|\$confirm\s*\(|\$prompt\s*\(/.test(readFileSync(file, 'utf8')))
  assert.deepEqual(bypass.map(file => relative(src, file)), [])
  const code = sourceFiles.filter(file => !file.startsWith(base)).map(file => readFileSync(file, 'utf8')).join('\n')
  // Guard against accidental removal of existing business coverage.
  assert.ok((code.match(/<MzDialog\b/g) || []).length >= 13)
  assert.ok((code.match(/<MzDrawer\b/g) || []).length >= 26)
  assert.ok((code.match(/MzMessageBox\.(confirm|prompt)\(/g) || []).length >= 12)
})
