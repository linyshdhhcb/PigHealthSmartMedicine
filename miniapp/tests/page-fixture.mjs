import * as medicineLots from '../../shared/medicine-lots.ts'
import * as medicineStock from '../../shared/medicine-stock.ts'
import * as articles from '../src/core/article-content.ts'
import * as profiles from '../src/core/profile.ts'
import * as reminders from '../src/core/reminder-channels.ts'
import * as notices from '../../shared/clinical-notices.ts'
import { readFile } from 'node:fs/promises'
import { parse, compileScript } from 'vue/compiler-sfc'
import ts from 'typescript'
import { consultationGuard } from '../../shared/consultation.ts'
import * as vue from 'vue'
import { compileFunction } from 'node:vm'

// Exercise the actual setup script with delayed network replies and WeChat lifecycle hooks.
export async function compilePage(name, overrides = {}) {
  const filename = 'src/pages/' + name + '/index.vue'
  const { descriptor } = parse(await readFile(filename, 'utf8'), { filename })
  const script = compileScript(descriptor, { id: name })
  const hooks = {},
    mock = {}
  const modules = {
    '../../../../shared/medicine-lots': medicineLots,
    '../../../../shared/medicine-stock': medicineStock,
    '../../core/article-content': articles,
    '../../core/profile': profiles,
    '../../core/reminder-channels': reminders,
    '../../../../shared/clinical-notices': notices,
    vue,
    '../../../../shared/consultation': { consultationGuard },
    '@dcloudio/uni-app': {
      onShow: (f) => (hooks.show = f),
      onHide: (f) => (hooks.hide = f),
      onLoad: (f) => (hooks.load = f),
      onUnload: (f) => (hooks.unload = f),
    },
    '../../core/session': {
      farm: { value: {} },
      scope: { value: 'F' },
      describe: String,
      refresh: async () => {},
      field: (...args) => mock.request(...args),
    },
    ...overrides,
  }
  const code = ts.transpileModule(script.content, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  }).outputText
  const exports = {}
  compileFunction(code, ['exports', 'require'], { filename })(exports, (id) => modules[id])
  return { page: exports.default, hooks, mock }
}
