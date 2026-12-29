const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const read = name => fs.readFileSync(path.resolve(__dirname, '../..', name), 'utf8');
const android = name => read('android/app/src/main/java/vip/fengzhu/bridge/' + name + '.kt');
const keys = android('SkyStrings');
const catalog = android('SkyMessages');

test('All Skydive UI references resolve to a single English catalog entry', () => {
  const names = Array.from(keys.matchAll(/\b(?:const val|fun) (\w+)/g), m => m[1]);
  assert.equal(names.length, new Set(names).size);
  const screens = ['SkyControls', 'SkydiveDialog', 'SkyQuota', 'SkydiveLink'].map(android).join('\n');
  const used = new Set(Array.from(screens.matchAll(/\bSkyStrings\.(\w+)/g), m => m[1]));
  assert.ok(used.size > 100);
  for (const key of used) assert.ok(names.includes(key), key);
  assert.doesNotMatch(keys, /\p{Script=Han}/u);
});

test('Public connector errors have English display text without rewriting retry tokens', () => {
  const mappings = Array.from(catalog.matchAll(/^\s*"([^"]+)" -> "([^"]+)"/gm), m => [m[1], m[2]]);
  const messages = new Map(mappings);
  assert.equal(mappings.length, messages.size);
  const connector = ['account', 'share'].map(name =>
    read('fengzhu-connect/src/skydive-' + name + '.js')).join('\n');
  const errors = new Set(Array.from(connector.matchAll(/['"]([^'"\n]*\p{Script=Han}[^'"\n]*)['"]/gu), m => m[1]));
  assert.ok(errors.size >= 30);
  for (const error of errors) {
    assert.ok(messages.has(error), error);
    assert.doesNotMatch(messages.get(error), /\p{Script=Han}/u);
  }
  const retries = Array.from(android('SkydiveLink').matchAll(/"([^"\n]*\p{Script=Han}[^"\n]*)"/gu), m => m[1]);
  assert.equal(retries.length, 5);
  for (const reason of retries) assert.ok(errors.has(reason), reason);
  assert.match(catalog, /else -> message/);
  assert.match(android('SkydiveDialog'), /skyDisplayMessage/);
});

test('Pairing, consent and microphone controls match the English setup instructions', () => {
  const guide = read('README.en.md');
  const panel = read('fengzhu-connect/scripts/SkydivePanel.cs');
  for (const [screen, words] of [
    [read('kh-link-desktop/src/index.html'), ['Direct pairing', 'Generate QR code']],
    [android('MainActivity'), ['Scan PC QR code']],
    [panel, ['Share screen', 'Remember this phone', 'Mic helper']],
    [keys, ['Start voice', 'Listening']]
  ]) {
    for (const label of words) {
      assert.ok(screen.includes(label), label);
      assert.ok(guide.includes('**' + label + '**'), label);
    }
  }
});
