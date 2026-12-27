'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { latestRolloutStatusEvidence, readRolloutEvidence } = require('../src/connector');

const at = (n) => new Date(1_790_000_000_000 + n * 1000).toISOString();
const line = (n, type, payload) => `${JSON.stringify({ timestamp: at(n), ordinal: n, type, payload })}\n`;
const RECORDS = {
  start: (n) => line(n, 'event_msg', { type: 'task_started', turn_id: `t${n}` }),
  silent: (n) => line(n, 'event_msg', { type: 'task_started', turn_id: `t${n}`, turn_attribution: { turn_trigger: 'automation_heartbeat_scheduled' } }),
  end: (n) => line(n, 'event_msg', { type: 'task_complete', turn_id: `t${n}`, last_agent_message: '好了' }),
  user: (n) => line(n, 'response_item', { type: 'message', role: 'user', content: [{ type: 'input_text', text: `问题${n}` }] }),
  output: (n) => line(n, 'response_item', { type: 'custom_tool_call_output', output: '输出'.repeat(n % 7 * 200) }),
  text: (n) => line(n, 'response_item', { type: 'message', role: 'assistant', content: [{ type: 'output_text', text: '回答' }] }),
  ask: (n) => line(n, 'response_item', { type: 'function_call', name: 'request_user_input_async', call_id: `c${n}`, arguments: JSON.stringify({ questions: [{ title: '吃什么', options: ['面', '饭'] }] }) }),
};

test('reading only what was added gives the same status as reading the log from its end', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'khlink-scan-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  let seed = 7; const random = (n) => { seed = (seed * 48271) % 2147483647; return seed % n; };
  const kinds = Object.keys(RECORDS);
  for (let round = 0; round < 12; round += 1) {
    const file = path.join(dir, `live-${round}.jsonl`); fs.writeFileSync(file, '');
    let pending = '';
    for (let n = 1; n <= 60; n += 1) {
      pending += RECORDS[kinds[random(kinds.length)]](n);
      // Codex writes in pieces: sometimes a scan sees half a line, or a line without its newline.
      const cut = random(3) ? pending.length : random(2) ? pending.length - 1 : random(pending.length);
      fs.appendFileSync(file, pending.slice(0, cut)); pending = pending.slice(cut);
      const copy = path.join(dir, `copy-${round}-${n}.jsonl`); fs.copyFileSync(file, copy);
      for (const wholeTurn of [false, true]) {
        const size = fs.statSync(file).size;
        const live = latestRolloutStatusEvidence(file, size, 4 * 1024 * 1024, wholeTurn);
        const full = latestRolloutStatusEvidence(copy, size, 4 * 1024 * 1024, wholeTurn);
        // A full scan stops at whole chunks and may list questions of earlier turns as well.
        const events = (value) => { const list = value?.questionEvents || []; return list.slice(Math.max(0, list.findLastIndex((event) => event.type === 'start'))); };
        assert.deepEqual({ ...live, questionEvents: events(live) }, { ...full, questionEvents: events(full) }, `round ${round} record ${n}`);
      }
      fs.rmSync(copy);
    }
  }
});

test('a running conversation is not read again from the start of its turn', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'khlink-scan-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const file = path.join(dir, 'live.jsonl');
  fs.writeFileSync(file, RECORDS.start(1) + RECORDS.output(6).repeat(350));
  assert.equal(readRolloutEvidence(file).status, 'running');
  const real = fs.readSync; let bytes = 0;
  fs.readSync = (...args) => { const count = real(...args); bytes += count; return count; };
  try {
    fs.appendFileSync(file, RECORDS.output(9));
    const evidence = readRolloutEvidence(file);
    assert.equal(evidence.status, 'running'); assert.equal(evidence.turnStartTurnId, 't1');
    assert.ok(bytes < 200_000, `${bytes}`);
    fs.appendFileSync(file, RECORDS.end(10));
    assert.equal(readRolloutEvidence(file).status, 'completed');
    // Replaced by a shorter log: nothing remembered applies.
    fs.rmSync(file); fs.writeFileSync(file, RECORDS.start(20));
    assert.equal(readRolloutEvidence(file).turnStartTurnId, 't20');
  } finally { fs.readSync = real; }
});
