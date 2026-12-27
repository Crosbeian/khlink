'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { Connector } = require('../src/connector');

test('a turn that ended with the previous host stays interrupted when startup reads its log again; the next turn runs', async (t) => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'khlink-interrupted-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const id = '019f191a-2ed0-7cf1-9f33-92e3bf5871df';
  const file = path.join(root, `rollout-${id}.jsonl`);
  const line = (at, ordinal, payload) => `${JSON.stringify({ timestamp: new Date(at).toISOString(), ordinal, type: 'event_msg', payload })}\n`;
  fs.writeFileSync(file, line(Date.now() - 60_000, 1, { type: 'task_started', turn_id: 'old' }));
  const c = Object.create(Connector.prototype);
  Object.assign(c, { rolloutFilesByThread: new Map(), hiddenRollouts: new Set(), desktopStatuses: new Map(), threadState: new Map(),
    reconcileStartedFollowups() {}, async syncDesktopRollout() {}, publishCodexQuestionState() {}, log() {}, emit() {}, releaseThreadOwner() {},
    codex: { host: { state: { pid: 2 } } }, threadOwnership: { get: () => ({ owner: 'khlink', hostPid: 1 }) },
    publishThreadStatus(threadId, status) { this.desktopStatuses.set(threadId, status); } });
  await c.bootstrapRecentRolloutStatuses(root);
  assert.equal(c.desktopStatuses.get(id), 'desktop_running');
  c.reconcileLiveStatusesFromRollouts();
  assert.equal(c.desktopStatuses.get(id), 'cancelled');
  await c.bootstrapRecentRolloutStatuses(root);
  assert.equal(c.desktopStatuses.get(id), 'cancelled');
  fs.appendFileSync(file, line(Date.now(), 2, { type: 'task_started', turn_id: 'new' }));
  await c.bootstrapRecentRolloutStatuses(root);
  assert.equal(c.desktopStatuses.get(id), 'desktop_running');
});

test('opening a conversation whose turn was cut off long ago does not show it as running; a recent or known one does', async (t) => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'khlink-abandoned-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const id = '019f191a-2ed0-7cf1-9f33-92e3bf5871d0';
  const open = async (age, extra = {}) => {
    const file = path.join(root, `rollout-${age}-${id}.jsonl`);
    fs.writeFileSync(file, [{ type: 'task_started', turn_id: 'old' }, { type: 'token_count' }].map((payload, i) =>
      `${JSON.stringify({ timestamp: new Date(Date.now() - age + i).toISOString(), ordinal: i + 1, type: 'event_msg', payload })}\n`).join(''));
    const c = Object.create(Connector.prototype);
    Object.assign(c, { rolloutFilesByThread: new Map(), rolloutOffsets: new Map(), desktopStatuses: new Map(), threadState: new Map(), config: {},
      publishCodexQuestionState() {}, log() {}, emit() {}, retirePrebootCodexStatus: () => false, followups: { matchStarted: () => null },
      publishThreadStatus(threadId, status) { this.desktopStatuses.set(threadId, status); } }, extra);
    await c.syncDesktopRolloutStreaming(id, file);
    return c.desktopStatuses.get(id);
  };
  assert.equal(await open(2 * 60 * 60_000), undefined);
  assert.match(await open(60_000), /running/);
  assert.match(await open(2 * 60 * 60_000 + 1, { desktopActiveThreads: new Set([id]) }), /running/);
});
