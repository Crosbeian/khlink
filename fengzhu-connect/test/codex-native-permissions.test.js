const test = require('node:test');
const assert = require('node:assert/strict');
const { nativeCodexPolicy, nativePermissionParams } = require('../src/codex-native-permissions');

const CWD = 'I:\\work\\demo';
const EXTRA = 'C:\\Users\\me\\.codex\\visualizations\\2026\\12\\25\\thread';
const special = (kind, access) => ({ path: { type: 'special', value: { kind } }, access });
const dir = (path, access = 'write') => ({ path: { type: 'path', path }, access });
const guard = path => ({ ...dir(path, 'read'), missing_path_behavior: 'skip' });
const guards = root => ['.git', '.agents', '.codex', '.aws'].map(name => guard(`${root}\\${name}`));
const restore = (...more) => nativeCodexPolicy({ cwd: CWD, approvals_reviewer: 'user', permission_profile: {
  type: 'managed', network: 'restricted', file_system: { type: 'restricted', entries: [
    special('root', 'read'), dir(CWD), special('slash_tmp', 'write'), special('tmpdir', 'write'), ...guards(CWD), ...more] },
} }, null, false, false, 'untrusted');

test('a task whose guards also cover the visualizations folder can be sent to again', () => {
  const policy = restore(dir(EXTRA), ...guards(EXTRA));
  assert.equal(policy.unsupported, undefined);
  assert.deepEqual(nativePermissionParams(policy), { approvalPolicy: 'untrusted', approvalsReviewer: 'user', sandboxPolicy: {
    type: 'workspaceWrite', writableRoots: [EXTRA], networkAccess: false, excludeTmpdirEnvVar: false, excludeSlashTmp: false } });
  assert.deepEqual(nativePermissionParams(policy, true).config.sandbox_workspace_write.writable_roots, [EXTRA]);
});

test('the plain workspace profile still restores without extra folders', () => {
  assert.deepEqual(nativePermissionParams(restore()).sandboxPolicy.writableRoots, []);
});

test('restrictions Codex does not add by itself are never dropped', () => {
  for (const entry of [guard('D:\\elsewhere\\.git'), guard(`${CWD}\\private`), guard(`${CWD}\\src\\.git`), dir(`${CWD}\\.git`, 'none')]) {
    const policy = restore(dir(EXTRA), ...guards(EXTRA), entry);
    assert.equal(policy.unsupported, true);
    assert.throws(() => nativePermissionParams(policy), error => error.delivery === 'not_sent');
  }
});
