"""Run against the local Vite overlay fixture. No business APIs or credentials."""
import os
import re
from playwright.sync_api import expect, sync_playwright

origin = os.environ.get('PIGHEALTH_WEB_URL', 'http://127.0.0.1:5173').rstrip('/')
if not re.fullmatch(r'http://(?:127\.0\.0\.1|localhost):\d+', origin):
    raise ValueError('Expected a loopback Vite URL')

# Measure the browser's actual CSS transitions, independent of render speed.
observe = """() => {
    window.runs = []
    document.addEventListener('transitionrun', e => {
        const el = e.target, prop = e.propertyName
        if (!el.matches('.el-overlay, .mz-overlay-dialog, .mz-overlay-drawer')) return
        if (prop !== 'transform' && prop !== 'opacity') return
        const track = el.getAnimations().find(a => a.transitionProperty === prop)
        const frames = track.effect.getKeyframes().map(frame => {
            if (prop === 'opacity') return Number(frame.opacity)
            const m = new DOMMatrixReadOnly(frame.transform)
            return [Math.sign(m.m41), Math.sign(m.m42)]
        })
        runs.push([prop, el.matches('.el-overlay'), track.effect.getTiming().duration, ...frames])
        if (window.interrupt && el.matches('.mz-overlay-drawer') && prop === 'transform') {
            window.interrupt = false
            el.querySelector('.el-drawer__close-btn').click()
        }
    })
}"""


def collect(page):
    return page.evaluate("""async () => {
        // Vue applies its transition classes over two animation frames.
        for (let i = 0; i < 4; i++) await new Promise(requestAnimationFrame)
        await Promise.allSettled(document.getAnimations()
            .filter(a => a.transitionProperty === 'opacity' || a.transitionProperty === 'transform')
            .map(a => a.finished))
        return runs.splice(0)
    }""")


def check_motion(runs, direction, opening):
    tracks = {prop: values for prop, *values in runs}
    assert set(tracks) == {'opacity', 'transform'}, runs
    mask, fade, start, end = tracks['opacity']
    assert mask and not tracks['transform'][0], runs
    assert 0 < fade < 300 and (start < end if opening else start > end), runs
    _, duration, first, last = tracks['transform']
    offset, rest = (first, last) if opening else (last, first)
    assert tuple(offset) == direction and rest == [0, 0] and 0 < duration < 300, runs
    return duration, fade


def check(browser, width):
    page = browser.new_page(viewport={'width': width, 'height': 844}, service_workers='block')
    errors = []
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.route(re.compile(r'^(?!' + re.escape(origin) + r'/(?!api/))https?://'), lambda route: route.abort())
    page.goto(origin + '/tests/overlay-browser.html')
    page.evaluate(observe)
    panel = page.locator('.mz-overlay-dialog:visible, .mz-overlay-drawer:visible')
    button = lambda name: page.get_by_role('button', name=name, exact=True)
    for reduced in (False, True):
        page.emulate_media(reduced_motion='reduce' if reduced else 'no-preference')
        for label, direction in [('dialog', (0, 1)), ('drawer', (1, 0)), ('left', (-1, 0)),
                                 ('top', (0, -1)), ('bottom', (0, 1)), ('confirm', (0, 1)), ('prompt', (0, 1))]:
            button('open ' + label).click()
            expect(panel).to_be_visible()
            incoming = collect(page)
            if label == 'prompt':
                expect(panel.get_by_role('textbox')).to_be_focused()
                button('取消').click()
            elif label == 'confirm':
                button('接受').click()
            else:
                panel.locator('.el-dialog__headerbtn, .el-drawer__close-btn').click()
            expect(panel).to_have_count(0)
            outgoing = collect(page)
            if reduced:
                assert not incoming and not outgoing, (label, incoming, outgoing)
            else:
                enter = check_motion(incoming, direction, True)
                leave = check_motion(outgoing, direction, False)
                assert leave[0] < enter[0] and leave[1] < enter[1], (label, enter, leave)
            assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')

    page.emulate_media(reduced_motion='no-preference')
    # Close at the very first moving frame, then reopen the same drawer via keyboard.
    page.evaluate('window.interrupt = true')
    button('open drawer').click()
    page.wait_for_function('!window.interrupt')
    expect(panel).to_have_count(0)
    collect(page)
    for label in ('drawer', 'dialog', 'prompt'):
        trigger = button('open ' + label)
        trigger.press('Enter')
        expect(panel).to_be_visible()
        assert not collect(page)
        page.keyboard.press('Escape')
        expect(panel).to_have_count(0)
        expect(trigger).to_be_focused()
        assert not collect(page)
    assert not errors, errors
    page.close()
    print(f'Overlay motion passed at {width}px', flush=True)


with sync_playwright() as pw:
    chrome = pw.chromium.launch(channel='chrome', headless=True)
    for width in (1366, 390):
        check(chrome, width)
    chrome.close()
