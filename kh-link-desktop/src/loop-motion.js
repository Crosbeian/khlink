// A browser repaints the whole window on every display refresh for as long as one
// endless animation is running. On a 160 Hz screen a few breathing status dots kept
// more than two CPU cores busy, and about as much on a phone (2026-12-26). Endless animations are therefore paused and moved on
// from one shared clock, a few times a second, and not at all while the page is hidden.
// The desktop slows the clock further while its window is not the one in use, or
// nobody has touched it for a minute: each step still redraws the window.
// Entrances and other animations that end keep the display's own rate.
(function (root) {
  'use strict';
  const doc = root.document;
  if (!doc?.getAnimations) return;

  const TICK_MS = 1000 / 12;
  const RESTING_TICK_MS = 500;
  const REST_AFTER_MS = 60_000;
  const phone = () => doc.body?.classList.contains('mobile-wb');
  let usedAt = root.performance.now();
  let period = 0;
  const held = new Map(); // animation -> clock time at which its own time was 0
  let timer = 0;
  let found = false;

  const endless = (animation) => {
    try { return animation.effect?.getTiming().iterations === Infinity; } catch { return false; }
  };

  function collect(now) {
    found = false;
    for (const animation of doc.getAnimations()) {
      if (held.has(animation) || animation.playState !== 'running' || !endless(animation)) continue;
      held.set(animation, now - Number(animation.currentTime || 0));
      animation.pause();
    }
  }

  const wantedPeriod = () => phone() || (doc.hasFocus() && root.performance.now() - usedAt < REST_AFTER_MS) ? TICK_MS : RESTING_TICK_MS;

  function tick() {
    const now = root.performance.now();
    if (found) collect(now);
    for (const [animation, start] of held) {
      // Removed elements and dropped classes cancel their animation.
      if (animation.playState !== 'paused') held.delete(animation);
      else animation.currentTime = now - start;
    }
    if (!held.size) stop();
    else if (wantedPeriod() !== period) { stop(); run(); }
  }

  function stop() { root.clearInterval(timer); timer = 0; }
  function run() { if (!timer && !doc.hidden && (found || held.size)) { period = wantedPeriod(); timer = root.setInterval(tick, period); } }

  doc.addEventListener('animationstart', () => { found = true; run(); }, true);
  doc.addEventListener('visibilitychange', () => { if (doc.hidden) stop(); else { found = true; run(); } });
  // Back in use: move at the full rate at once, not with the next slow step.
  const used = () => { usedAt = root.performance.now(); if (period === RESTING_TICK_MS && timer && doc.hasFocus()) { stop(); run(); } };
  for (const type of ['pointermove', 'pointerdown', 'keydown', 'wheel']) doc.addEventListener(type, used, { passive: true, capture: true });
  root.addEventListener('focus', used);
  found = true;
  run();
})(window);
