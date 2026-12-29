// The phone returns its encrypted answer automatically after one scan.
let directView = null;
let directPoll = null;
let directPollBusy = false;
let directOperationBusy = false;
let directEpoch = 0;
let directQrId = null;

async function openDirect() {
  show('account-sheet', false); show('direct-dialog'); const epoch = ++directEpoch;
  $('direct-mode-note').textContent = KhConnection.view(desktopState).direct ?
    'Scan to pair. Scan again after disconnecting or switch back to your account.' : 'Your account connection stays active until the phone is verified. After pairing, account sync pauses. Sign in on your phone to switch back.';
  await pollDirect(true);
  if (epoch !== directEpoch) return;
  if (['idle', 'failed', 'expired'].includes(directView?.status)) await generateDirect();
  if (epoch !== directEpoch) return;
  if (!directPoll) directPoll = setInterval(pollDirect, 1000);
}

async function closeDirect() {
  ++directEpoch; clearInterval(directPoll); directPoll = null; show('direct-dialog', false);
  try {
    // The phone may finish between the last UI poll and closing the window.
    const current = await invoke('direct_status');
    if (!current.connected && current.status !== 'connecting') { await invoke('direct_cancel'); directQrId = null; }
  } catch { /* No pairing exists before the connector starts. */ }
  await load();
}

function renderDirect(value) {
  directView = value;
  const waiting = value.status === 'waiting';
  const connected = value.status === 'connected' && value.connected;
  const labels = { idle: 'Open khLink on your phone and scan the code.', gathering: 'Generating QR code…',
    waiting: 'Scan this code with khLink on your phone to connect.',
    connecting: 'Phone found. Establishing an encrypted connection…', connected: `Connected to ${value.phoneName || 'your phone'}. Messages and files go directly between devices.`,
    expired: 'Code expired. Generate another code.', failed: value.error || 'Could not pair. Scan again or use your account.' };
  $('direct-status').textContent = labels[value.status] || labels.idle;
  if (waiting && value.singleScan === false) $('direct-status').textContent = 'Update khLink on both devices and generate another code.';
  $('direct-dialog').querySelector('.direct-dialog').classList.toggle('connected', connected);
  $('direct-step-1').classList.toggle('active', waiting || value.status === 'gathering');
  $('direct-step-2').classList.toggle('active', value.status === 'connecting');
  $('direct-step-3').classList.toggle('active', connected);
  $('direct-copy').disabled = !waiting || !value.payload;
  $('direct-generate').disabled = directOperationBusy || value.status === 'connecting';
  $('direct-stun').disabled = directOperationBusy || value.status === 'connecting';
  $('direct-generate').textContent = waiting ? 'New QR code' : 'Generate QR code';
  show('direct-cancel', !connected); show('direct-done', connected); show('direct-disconnect', connected);
  if (value.qrSvg && waiting) { $('direct-qr').innerHTML = value.qrSvg; directQrId = value.id; }
  if (!waiting && value.status !== 'gathering') {
    directQrId = null; $('direct-qr').textContent = connected ? 'Connected' : 'Connecting to phone…';
  }
  $('direct-countdown').textContent = waiting ? `Code expires in ${Math.max(0, Math.ceil((value.expiresAt - Date.now()) / 1000))} s` : '';
}

async function pollDirect(qr = false) {
  if (directPollBusy || directOperationBusy) return;
  if (!qr && document.hidden) return;
  directPollBusy = true; const epoch = directEpoch;
  try {
    let value = await invoke('direct_status', { qr: qr === true });
    if (epoch !== directEpoch) return;
    if (value.status === 'waiting' && value.id !== directQrId && !value.qrSvg) value = await invoke('direct_status', { qr: true });
    if (epoch !== directEpoch || directOperationBusy) return;
    const changed = directView?.status !== value.status || value.mode !== desktopState?.connectionMode;
    renderDirect(value); if (changed) await load();
  } catch {
    if (epoch === directEpoch) { renderDirect({ status: 'idle' }); $('direct-status').textContent = 'Generating a code will start the local service.'; }
  } finally { directPollBusy = false; }
}

async function generateDirect() {
  if (directOperationBusy) return;
  directOperationBusy = true; const epoch = directEpoch; renderDirect({ status: 'gathering' });
  try {
    const value = await invoke('direct_begin', { stun: $('direct-stun').checked });
    if (epoch !== directEpoch) return;
    directOperationBusy = false; renderDirect(value); await load();
  } catch (error) {
    if (epoch === directEpoch) { directOperationBusy = false; renderDirect({ status: 'failed', error: String(error) }); }
  } finally { directOperationBusy = false; }
}

document.addEventListener('DOMContentLoaded', () => {
  for (const id of ['direct-button', 'direct-repair-button']) $(id).addEventListener('click', openDirect);
  $('direct-generate').addEventListener('click', generateDirect); $('direct-stun').addEventListener('change', generateDirect);
  for (const id of ['direct-close', 'direct-done']) $(id).addEventListener('click', closeDirect);
  $('direct-cancel').addEventListener('click', async () => {
    ++directEpoch; clearInterval(directPoll); directPoll = null;
    try { await invoke('direct_cancel'); show('direct-dialog', false); await load(); }
    catch (error) { $('direct-status').textContent = String(error); }
  });
  $('direct-copy').addEventListener('click', async () => {
    try { await navigator.clipboard.writeText(directView.payload); toast('Pairing details copied'); }
    catch { toast('Could not copy. Scan the code instead.'); }
  });
  $('direct-disconnect').addEventListener('click', async () => {
    if (directOperationBusy) return;
    try { renderDirect(await invoke('direct_cancel')); await load(); }
    catch (error) { $('direct-status').textContent = String(error); }
  });
});
