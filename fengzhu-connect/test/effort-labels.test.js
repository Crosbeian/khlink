const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const root = path.join(__dirname, '..', '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const jsLabels = (text, id) => [...text.matchAll(new RegExp(`\\b${id}:\\s*'([^']+)'`, 'g'))].map(m => m[1]);

// "超高" once meant xhigh on the computer and ultra on the phone.
test('an effort level has the same name on the phone, the computer and the connector', () => {
  const kotlin = read('android/app/src/main/java/vip/fengzhu/bridge/Models.kt');
  const connector = read('fengzhu-connect/src/workbench-api.js').match(/EFFORT_LABELS = .*/)[0];
  const page = read('kh-link-desktop/src/workbench.js').match(/function effortLabel\(id\) \{[\s\S]*?\n  \}/)[0];
  for (const id of ['low', 'medium', 'high', 'xhigh', 'max', 'ultra', 'persistent']) {
    const phone = kotlin.match(new RegExp(`"${id}"[^\\n]*-> "([^"]+)"`))[1];
    assert.deepEqual([jsLabels(connector, id), jsLabels(page, id)], [[phone], [phone]], id);
  }
});
