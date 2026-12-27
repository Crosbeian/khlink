"""Endless animations share one low-rate clock and stop while the window is hidden."""
from pathlib import Path
import sys
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'android/test'))
from workbench_ai_group import DESKTOP

FIXTURE = r"""
const threads = Array.from({ length: 12 }, (_, i) => ({ id: 't' + i, title: '对话 ' + i, backend: 'claude', cwd: 'C:/lab', updatedAt: Date.now() - i * 60000, status: i < 4 ? 'running' : 'idle' }));
window.testRequest = async (method, path) => {
  if (path === '/workbench/bootstrap') return { storageScope: 'pc', workspace: 'C:/lab', threads, groups: [], seq: 1 };
  if (path === '/workbench/threads') return { threads };
  if (path === '/workbench/groups') return { storageScope: 'pc', groups: [] };
  if (path.startsWith('/workbench/events')) return new Promise(() => {});
  return { items: [{ id: 'm1', order: 1, createdAt: 1, type: 'agentMessage', text: '你好' }] };
};
window.loops = () => document.getAnimations().filter((a) => a.effect.getTiming().iterations === Infinity);
window.times = () => loops().map((a) => Math.round(a.currentTime));
"""

with sync_playwright() as p:
    browser = p.chromium.launch(channel='msedge')
    page = browser.new_page(viewport={'width': 1240, 'height': 780})
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.add_init_script(FIXTURE + DESKTOP)
    page.goto((ROOT / 'kh-link-desktop/src/index.html').as_uri())
    page.evaluate("KhProfiles.navigate('workbench')")
    page.evaluate("KhWorkbench.reloadIndex()")
    page.wait_for_selector('.wb-pulse-dot.running')
    page.wait_for_timeout(1000)

    # Nothing endless is left to the display's refresh rate, yet it all still moves.
    assert page.evaluate("loops().length") >= 4, 'the running rows still have their animation'
    assert page.evaluate("loops().every(a => a.playState === 'paused')")
    before = page.evaluate("times()")
    page.wait_for_timeout(1000)
    after = page.evaluate("times()")
    assert len(before) == len(after) and all(500 < b - a < 5000 for a, b in zip(before, after)), (before, after)

    # Window not in use: a few steps a second at most; back in use: at once at the full rate.
    page.evaluate("void (window.steps = () => new Promise(done => { let seen = new Set(), end = performance.now() + 1500; (function look() { seen.add(times()[0]); performance.now() < end ? setTimeout(look, 15) : done(seen.size); })(); }), document.hasFocus = () => !window.unused, window.dispatchEvent(new Event('focus')))")
    assert page.evaluate("steps()") >= 10
    page.evaluate("void (window.unused = true)")
    page.wait_for_timeout(700)
    assert 2 <= page.evaluate("steps()") <= 5
    page.evaluate("void (window.unused = false, window.dispatchEvent(new Event('focus')))")
    assert page.evaluate("steps()") >= 10

    # An animation that starts later joins, one that ends is let go.
    page.evaluate("void document.body.insertAdjacentHTML('beforeend', '<i id=late class=\"wb-pulse-dot running\"></i>')")
    page.wait_for_timeout(600)
    assert page.evaluate("late.getAnimations().map(a => a.playState).join()") == 'paused'
    page.evaluate("void (late.className = 'wb-pulse-dot')")
    page.wait_for_timeout(300)
    assert page.evaluate("late.getAnimations().length") == 0
    page.evaluate("void (late.className = 'wb-pulse-dot running')")
    page.wait_for_timeout(600)
    assert page.evaluate("late.getAnimations().map(a => a.playState).join()") == 'paused'

    # Animations that end by themselves keep the display's rate.
    assert page.evaluate("late.animate([{opacity:0},{opacity:1}], 60000).playState") == 'running'

    # Hidden window: no movement at all; shown again: it goes on.
    page.evaluate("void (Object.defineProperty(document, 'hidden', { configurable: true, get: () => window.away }), window.away = true, document.dispatchEvent(new Event('visibilitychange')))")
    still = page.evaluate("times()")
    page.wait_for_timeout(700)
    assert page.evaluate("times()") == still
    page.evaluate("void (window.away = false, document.dispatchEvent(new Event('visibilitychange')))")
    page.wait_for_timeout(700)
    assert page.evaluate("times()") != still
    assert not errors, errors

    # The phone's collaboration page loads the same clock before anything can move.
    mobile = (ROOT / 'android/app/src/main/assets/workbench/mobile.html').read_text(encoding='utf-8')
    assert '<script src="loop-motion.js">' in mobile and 'loop-motion.js' in (ROOT / 'android/app/build.gradle.kts').read_text(encoding='utf-8')
    phone = browser.new_page(viewport={'width': 480, 'height': 1000})
    phone.set_content('<body class="mobile-wb"><style>@keyframes b{50%{opacity:.3}} .d{animation:b 2s infinite}</style><i class=d>x</i>')
    phone.add_script_tag(path=str(ROOT / 'kh-link-desktop/src/loop-motion.js'))
    phone.wait_for_timeout(500)
    assert phone.evaluate("document.getAnimations().map(a => a.playState).join()") == 'paused'
    browser.close()
print('loop motion: ok')
