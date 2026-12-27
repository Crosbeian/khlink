'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { HistoryRows, legacyFile } = require('../src/history-rows');

const row = (order, text, savedAt = 1000 + order, id = `i${order}`) => ({ id, itemOrder: order, order, createdAt: order, savedAt, ciphertext: text });
const texts = async (rows) => (await rows.read((entries) => entries.sort((a, b) => a.order - b.order))).map((value) => value.ciphertext);
function setup(t, options) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'khlink-rows-'));
  const file = path.join(dir, 'c.rows'); const opened = [];
  const open = (more) => { const rows = new HistoryRows(file, { ...options, ...more }); opened.push(rows); return rows; };
  t.after(async () => { for (const rows of opened) await rows.close(); fs.rmSync(dir, { recursive: true, force: true }); });
  return { dir, file, open };
}

test('adding a row to a long conversation writes that row only', async (t) => {
  const { file, open } = setup(t); const rows = open();
  await rows.put(Array.from({ length: 200 }, (_, i) => row(i, '历史'.repeat(5000))));
  const before = fs.statSync(file).size;
  await rows.put([row(200, '新消息')]);
  assert.ok(fs.statSync(file).size - before < 300);
  await rows.close();
  assert.equal((await texts(open())).length, 201);
});

test('the newest version of a row counts, and a row that takes its place in the order replaces it', async (t) => {
  const { open } = setup(t); const rows = open();
  await rows.put([row(1, '一'), row(2, '二')]);
  await rows.put([row(1, '一改'), row(2, '占位', 5, 'other')]);
  assert.deepEqual(await texts(rows), ['一改', '占位']);
  await rows.close();
  const again = open();
  assert.deepEqual(await texts(again), ['一改', '占位']);
  assert.deepEqual((await again.read((entries) => entries)).map((value) => value.id).sort(), ['i1', 'other']);
});

test('the former array is converted once, and an older version that ran in between loses nothing', async (t) => {
  const { file, open } = setup(t); const legacy = legacyFile(file);
  fs.writeFileSync(legacy, JSON.stringify([row(1, '引号"}, {"和\\反斜杠'), row(2, '二')]));
  let rows = open();
  assert.deepEqual(await texts(rows), ['引号"}, {"和\\反斜杠', '二']);
  assert.equal(fs.existsSync(legacy), false);
  await rows.close();
  fs.writeFileSync(legacy, JSON.stringify([row(2, '更旧', 1), row(3, '三')]));
  rows = open();
  assert.deepEqual(await texts(rows), ['引号"}, {"和\\反斜杠', '二', '三']);
  assert.equal(fs.existsSync(legacy), false);
});

test('a damaged array is set aside and reported', async (t) => {
  const { dir, file, open } = setup(t); let damaged = 0;
  fs.writeFileSync(legacyFile(file), '[{"id":"a"},{"id":');
  assert.deepEqual(await texts(open({ onDamage: () => { damaged += 1; } })), []);
  assert.equal(damaged, 1);
  assert.ok(fs.readdirSync(dir).some((name) => name.includes('.json.damaged-')));
});

test('a write cut short loses only itself; an unreadable line is reported', async (t) => {
  const { file, open } = setup(t); let damaged = 0; const onDamage = () => { damaged += 1; };
  let rows = open({ onDamage });
  await rows.put([row(1, '一'), row(2, '二')]); await rows.close();
  fs.appendFileSync(file, '["i3",3,1,1]\t{"id":"i3","ciph');
  rows = open({ onDamage });
  assert.deepEqual(await texts(rows), ['一', '二']);
  assert.equal(damaged, 0);
  await rows.put([row(3, '三')]); await rows.close();
  fs.appendFileSync(file, `${'\0'.repeat(40)}\n`);
  rows = open({ onDamage });
  assert.deepEqual(await texts(rows), ['一', '二', '三']);
  assert.equal(damaged, 1);
});

test('replaced rows do not pile up, and rows stay readable while that is cleaned up', async (t) => {
  const { file, open } = setup(t, { compactMinBytes: 20_000 }); const rows = open();
  await rows.put([row(0, '开头')]);
  await Promise.all(Array.from({ length: 100 }, (_, i) => rows.put([row(1, `${i}:${'x'.repeat(2000)}`)])));
  assert.ok(fs.statSync(file).size < 60_000, `${fs.statSync(file).size}`);
  await rows.put([row(2, '结尾')]);
  assert.deepEqual((await texts(rows)).map((value) => value.slice(0, 3)), ['开头', '99:', '结尾']);
  await rows.close();
  assert.equal((await texts(open())).length, 3);
});
