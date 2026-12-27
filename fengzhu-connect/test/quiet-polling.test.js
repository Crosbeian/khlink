'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { Connector } = require('../src/connector');

test('Antigravity conversations quiet for an hour are looked at every fourth poll; a resumed one at once', async (t) => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'khlink-quiet-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const home = path.join(root, 'a'); const second = path.join(root, 'b');
  const id = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
  const old = new Date(Date.now() - 5 * 3_600_000);
  for (const dir of [home, second]) {
    for (const name of ['conversations', 'annotations']) fs.mkdirSync(path.join(dir, name), { recursive: true });
    for (let n = 0; n < 10; n += 1) { const file = path.join(dir, 'conversations', `${id(n)}.db`); fs.writeFileSync(file, 'x'); if (n) fs.utimesSync(file, old, old); }
  }
  let sizes = {};
  const c = Object.assign(Object.create(Connector.prototype), { config: { accountKey: 'k' }, antigravityHomeDir: home, antigravityAcpHomeDir: second,
    antigravityThreads: new Map(), recoverInterruptedAntigravityAcpTurns() {}, async drainAntigravityQueues() {}, emit() {}, saveAntigravityThreads() {}, log(error) { throw error; },
    async syncAntigravityConversation(dir, name, key, a, b, d, source) { sizes[key] = source.stats.get(`${key}.db-wal`)?.size; return false; } });
  const real = fs.promises.stat; let asked = [];
  fs.promises.stat = (file, ...rest) => { asked.push(path.relative(root, String(file))); return real(file, ...rest); };
  try {
    await c.pollAntigravity();
    assert.equal(asked.length, 10, 'the second folder holds the same conversations');
    asked = []; await c.pollAntigravity();
    assert.deepEqual(asked, [path.join('a', 'conversations', `${id(0)}.db`)]);
    fs.writeFileSync(path.join(home, 'conversations', `${id(5)}.db-wal`), 'new'); sizes = {};
    await c.pollAntigravity();
    assert.equal(sizes[id(5)], 3); assert.equal(Object.keys(sizes).length, 10);
    await c.pollAntigravity(); asked = []; await c.pollAntigravity();
    assert.equal(asked.length, 11);
  } finally { fs.promises.stat = real; }
});

test('a quiet PI WEB is asked every 20 s, a busy or unreachable one every poll', () => {
  const now = 1_000_000_000;
  const pi = (meta, more) => Object.assign(Object.create(Connector.prototype), { piOnline: true, _piPolledAt: now - 5_000, piThreads: new Map([['a', { updatedAt: 0, ...meta }]]), ...more });
  assert.equal(pi({}).piPollDue(now), false);
  assert.equal(pi({}, { _piPolledAt: now - 20_000 }).piPollDue(now), true);
  assert.equal(pi({ running: true }).piPollDue(now), true);
  assert.equal(pi({ updatedAt: now - 60_000 }).piPollDue(now), true);
  assert.equal(pi({}, { piOnline: false }).piPollDue(now), true);
});
