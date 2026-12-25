/** One idle scheduler for all visible native and Element Plus scrollbar thumbs. */
export const SCROLLBAR_IDLE_MS = 200
const ACTIVE_ATTRIBUTE = 'data-mz-scroll-active'
const DRAG_ATTRIBUTE = 'data-mz-scroll-dragging'

type Timer = ReturnType<typeof setTimeout>
type ScrollTarget = Pick<Element, 'setAttribute' | 'removeAttribute'>
interface Clock {
  now: () => number
  schedule: (callback: () => void, delay: number) => Timer
  cancel: (timer: Timer) => void
}

const systemClock: Clock = {
  now: () => performance.now(),
  schedule: (callback, delay) => setTimeout(callback, delay),
  cancel: (timer) => clearTimeout(timer),
}

export function createScrollbarActivity(clock: Clock = systemClock) {
  const deadlines = new Map<ScrollTarget, number>()
  const held = new Set<ScrollTarget>()
  let timer: Timer | undefined

  function tick() {
    timer = undefined
    const now = clock.now()
    for (const [target, deadline] of deadlines) {
      if (deadline <= now) {
        deadlines.delete(target)
        if (!held.has(target)) target.removeAttribute(ACTIVE_ATTRIBUTE)
      }
    }
    scheduleNext()
  }

  function scheduleNext() {
    // Extending a deadline while scrolling does not create another timer.
    if (timer !== undefined || deadlines.size === 0) return
    let earliest = Infinity
    for (const deadline of deadlines.values()) earliest = Math.min(earliest, deadline)
    timer = clock.schedule(tick, Math.max(0, earliest - clock.now()))
  }

  function activate(target: ScrollTarget) {
    if (!deadlines.has(target) && !held.has(target)) target.setAttribute(ACTIVE_ATTRIBUTE, '')
    if (!held.has(target)) deadlines.set(target, clock.now() + SCROLLBAR_IDLE_MS)
    scheduleNext()
  }

  function hold(target: ScrollTarget) {
    activate(target)
    held.add(target)
    deadlines.delete(target)
    target.setAttribute(DRAG_ATTRIBUTE, '')
  }

  function release(target: ScrollTarget) {
    if (!held.delete(target)) return
    target.removeAttribute(DRAG_ATTRIBUTE)
    activate(target)
  }

  function dispose() {
    if (timer !== undefined) clock.cancel(timer)
    timer = undefined
    for (const target of deadlines.keys()) target.removeAttribute(ACTIVE_ATTRIBUTE)
    for (const target of held) {
      target.removeAttribute(ACTIVE_ATTRIBUTE)
      target.removeAttribute(DRAG_ATTRIBUTE)
    }
    deadlines.clear()
    held.clear()
  }

  return { activate, hold, release, dispose }
}

function elementFromEvent(target: EventTarget | null): Element | null {
  return target instanceof Element ? target : null
}

function customScrollbarOwner(target: Element): Element | null {
  const parent = target.parentElement
  return parent?.classList.contains('el-scrollbar') ? parent : null
}

/**
 * A single delegated capture listener sees non-bubbling scroll events from
 * document, nested elements and dynamically mounted/teleported components.
 * We never intercept scroll behavior, add per-element listeners or resize a box.
 */
export function installScrollbarActivity(doc: Document = document): () => void {
  const activity = createScrollbarActivity()
  const root = doc.documentElement
  const pointers = new Map<number, Element>()
  const onScroll = (event: Event) => {
    if (event.target === doc) {
      activity.activate(doc.scrollingElement ?? root)
      return
    }
    const target = elementFromEvent(event.target)
    if (!target) return
    const owner = target.classList.contains('el-scrollbar__wrap--hidden-default')
      ? customScrollbarOwner(target) : null
    activity.activate(owner ?? target)
  }
  const thumbOwner = (target: EventTarget | null) => {
    const element = elementFromEvent(target)
    if (!element?.classList.contains('el-scrollbar__thumb')) return null
    const bar = element.parentElement
    return bar?.classList.contains('el-scrollbar__bar') ? customScrollbarOwner(bar) : null
  }
  const onPointerOver = (event: PointerEvent) => {
    // Reveal only when entering the actual scrollbar thumb, never merely
    // hovering the panel. This keeps a hidden thumb discoverable for dragging.
    const owner = thumbOwner(event.target)
    if (owner) activity.activate(owner)
  }
  const onPointerDown = (event: PointerEvent) => {
    const owner = thumbOwner(event.target)
    if (!owner || event.button !== 0) return
    pointers.set(event.pointerId, owner)
    activity.hold(owner)
  }
  const onPointerEnd = (event: PointerEvent) => {
    const owner = pointers.get(event.pointerId)
    if (!owner) return
    pointers.delete(event.pointerId)
    if (![...pointers.values()].includes(owner)) activity.release(owner)
  }
  const onBlur = () => {
    for (const owner of pointers.values()) activity.release(owner)
    pointers.clear()
  }
  root.classList.add('mz-auto-scrollbars')
  doc.addEventListener('scroll', onScroll, { capture: true, passive: true })
  doc.addEventListener('pointerover', onPointerOver, { capture: true, passive: true })
  doc.addEventListener('pointerdown', onPointerDown, { capture: true, passive: true })
  doc.addEventListener('pointerup', onPointerEnd, { capture: true, passive: true })
  doc.addEventListener('pointercancel', onPointerEnd, { capture: true, passive: true })
  doc.defaultView?.addEventListener('blur', onBlur)
  return () => {
    doc.removeEventListener('scroll', onScroll, true)
    doc.removeEventListener('pointerover', onPointerOver, true)
    doc.removeEventListener('pointerdown', onPointerDown, true)
    doc.removeEventListener('pointerup', onPointerEnd, true)
    doc.removeEventListener('pointercancel', onPointerEnd, true)
    doc.defaultView?.removeEventListener('blur', onBlur)
    pointers.clear()
    activity.dispose()
    root.classList.remove('mz-auto-scrollbars')
  }
}
