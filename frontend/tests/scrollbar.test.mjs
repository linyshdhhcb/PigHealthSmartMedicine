import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createScrollbarActivity, SCROLLBAR_IDLE_MS } from '../src/shared/utils/scrollbar-activity.ts'

function fakeClock() {
  let now = 0
  let next = 0
  const timers = new Map()
  return {
    now: () => now,
    schedule(fn, delay) {
      const id = ++next
      timers.set(id, { at: now + delay, fn })
      return id
    },
    cancel(id) { timers.delete(id) },
    advance(ms) {
      const end = now + ms
      for (;;) {
        const due = [...timers.entries()].filter(([, t]) => t.at <= end).sort((a, b) => a[1].at - b[1].at)[0]
        if (!due) break
        const [id, timer] = due
        timers.delete(id)
        now = timer.at
        timer.fn()
      }
      now = end
    },
    pending: () => timers.size,
  }
}

function element() {
  const attrs = new Set()
  return {
    setAttribute(name) { attrs.add(name) },
    removeAttribute(name) { attrs.delete(name) },
    active: () => attrs.has('data-mz-scroll-active'),
    dragging: () => attrs.has('data-mz-scroll-dragging'),
  }
}

test('thumb hides at exactly 200 ms after the latest scroll, not the first scroll', () => {
  assert.equal(SCROLLBAR_IDLE_MS, 200)
  const clock = fakeClock()
  const controller = createScrollbarActivity(clock)
  const target = element()
  controller.activate(target)
  assert.equal(target.active(), true)
  clock.advance(150)
  controller.activate(target)
  clock.advance(199)
  assert.equal(target.active(), true)
  clock.advance(1)
  assert.equal(target.active(), false)
  assert.equal(clock.pending(), 0)
})

test('nested/different scroll targets have independent idle deadlines with one timer', () => {
  const clock = fakeClock()
  const controller = createScrollbarActivity(clock)
  const outer = element()
  const inner = element()
  controller.activate(outer)
  clock.advance(150)
  for (let n = 0; n < 100; n++) controller.activate(inner)
  assert.equal(clock.pending(), 1)
  clock.advance(50)
  assert.equal(outer.active(), false)
  assert.equal(inner.active(), true)
  assert.equal(clock.pending(), 1)
  clock.advance(150)
  assert.equal(inner.active(), false)
  assert.equal(clock.pending(), 0)
})

test('drag remains visible while held and starts a 200ms deadline on release', () => {
  const clock = fakeClock()
  const controller = createScrollbarActivity(clock)
  const target = element()
  controller.hold(target)
  clock.advance(500)
  controller.activate(target)
  assert.equal(target.active(), true)
  assert.equal(target.dragging(), true)
  controller.release(target)
  assert.equal(target.dragging(), false)
  clock.advance(199)
  assert.equal(target.active(), true)
  clock.advance(1)
  assert.equal(target.active(), false)
})

test('disposing cancels all outstanding timers and removes active and dragging markers', () => {
  const clock = fakeClock()
  const controller = createScrollbarActivity(clock)
  const native = element()
  const custom = element()
  controller.activate(native)
  controller.hold(custom)
  controller.dispose()
  assert.equal(clock.pending(), 0)
  assert.equal(native.active(), false)
  assert.equal(custom.active(), false)
  assert.equal(custom.dragging(), false)
  clock.advance(500)
  assert.equal(clock.pending(), 0)
})

test('global style keeps native gutters and hides custom bars by opacity, not width', () => {
  const css = readFileSync(new URL('../src/styles/scrollbars.css', import.meta.url), 'utf8')
  assert.match(css, /::-webkit-scrollbar-button\s*\{\s*display: none;\s*width: 0;\s*height: 0;/)
  assert.match(css, /::-webkit-scrollbar-corner\s*\{\s*background: transparent;/)
  assert.match(css, /\[data-mz-scroll-active\]::-webkit-scrollbar-thumb/)
  assert.match(css, /el-scrollbar > \.el-scrollbar__bar\s*\{[^}]*opacity: 0 !important;/)
  assert.match(css, /el-scrollbar\[data-mz-scroll-active\] > \.el-scrollbar__bar\s*\{[^}]*opacity: 1 !important;/)
  assert.match(css, /el-scrollbar__wrap--hidden-default::-webkit-scrollbar\s*\{\s*display: none;/)
})
