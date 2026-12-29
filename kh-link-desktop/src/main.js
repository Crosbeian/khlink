const invoke = window.__TAURI__.core.invoke;
let desktopState = null;
let accountData = null;
window.khWorkbenchOwner = () => {
  if (!desktopState?.deviceId) return '';
  const account = desktopState.profile?.khQuantSubject || (desktopState.connectionMode === 'direct' ? 'direct' : '');
  return account ? JSON.stringify([desktopState.server, desktopState.deviceId, account]) : '';
};
let loginTimer = null;
let loginBusy = false;
let loginEpoch = 0;
let accountEpoch = 0;
let dashboardShown = false;
let accountConnectionBusy = false;
let pairingTimer = null;
let pairingPollBusy = false;
let connectorTimer = null;
let connectorPollBusy = false;
let accountLoadBusy = false;
let accountLoadAttempt = 0;
let accountRetryTimer = null;
let pairing = null;
let diagnosticsLoadBusy = false;
let usageLoadBusy = false;
let usageTimer = null;
let updateInfo = null;
let updateBusy = false;
let updateBusyKind = null;
let updateProgressText = '';
let updateCheckBusy = false;
let updateCheckStartedAt = 0;
let updateCheckFailed = false;
let deviceListMode = null;
const deviceRows = new Map();
const UPDATE_CHECK_INTERVAL_MS = 10 * 60 * 1000;
const UPDATE_FOCUS_CHECK_INTERVAL_MS = 60 * 1000;

const $ = (id) => document.getElementById(id);
const show = (id, visible = true) => $(id).classList.toggle('hidden', !visible);
const motion = window.gsap || null;
const motionMedia = motion ? motion.matchMedia() : null;
let reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches ?? false;

if (motion) {
  motion.defaults({ duration: 0.36, ease: 'power2.out' });
  motionMedia.add({ reduceMotion: '(prefers-reduced-motion: reduce)' }, (context) => {
    reduceMotion = Boolean(context.conditions.reduceMotion);
    return () => {};
  });
}

function animateReveal(id, selector = null) {
  if (!motion || reduceMotion) return;
  const root = $(id);
  if (!root) return;
  const target = selector ? root.querySelector(selector) : root;
  motion.fromTo(target, { autoAlpha: 0, y: 12 }, { autoAlpha: 1, y: 0, duration: 0.34, ease: 'power3.out', overwrite: 'auto' });
}

function animateDashboard() {
  if (!motion || reduceMotion) return;
  const timeline = motion.timeline({ defaults: { ease: 'power3.out' } });
  timeline
    .from('.app-header', { autoAlpha: 0, y: -10, duration: 0.35 })
    .from('.connection-strip', { autoAlpha: 0, y: 12, duration: 0.38 }, '-=0.16')
    .from('.dashboard-grid .panel', { autoAlpha: 0, y: 18, duration: 0.42, stagger: 0.07 }, '-=0.2')
    .from('.app-footer', { autoAlpha: 0, duration: 0.25 }, '-=0.12');
}

function animateStatusChange() {
  if (!motion || reduceMotion) return;
  motion.fromTo('.live-status', { scale: 0.96, autoAlpha: 0.7 }, { scale: 1, autoAlpha: 1, duration: 0.3, ease: 'back.out(1.5)', overwrite: 'auto' });
}

function toast(message) {
  const element = $('toast');
  element.textContent = message;
  show('toast');
  if (motion && !reduceMotion) motion.fromTo(element, { autoAlpha: 0, y: 12 }, { autoAlpha: 1, y: 0, duration: 0.25, overwrite: 'auto' });
  clearTimeout(element.timer);
  element.timer = setTimeout(() => {
    if (motion && !reduceMotion) motion.to(element, { autoAlpha: 0, y: 8, duration: 0.2, onComplete: () => show('toast', false) });
    else show('toast', false);
  }, 3200);
}

function initials(name) {
  const value = String(name || 'KH').trim();
  return /^[\x00-\xff]+$/.test(value) ? value.slice(0, 2).toUpperCase() : value.slice(-2);
}

function stateLabel(state) {
  return ({ active: 'Active', expiring: 'Expires soon', expired: 'Expired', payment_pending: 'Payment pending', account_exception: 'Account problem', unavailable: 'Unavailable' })[state] || 'Inactive';
}

function expiryLabel(value, fallback) {
  return value ? `Valid until ${new Date(value).toLocaleDateString('en-AU')}` : fallback;
}

async function load() {
  try {
    applyDesktopState(await invoke('get_state'));
    show('app-view');
    if (!dashboardShown) { dashboardShown = true; animateDashboard(); }
    startConnectorPolling();
    loadUsage();
    if (!usageTimer) usageTimer = setInterval(loadUsage, 30_000);
  } catch (error) { toast(String(error)); }
}

function applyDesktopState(next) {
  const previous = desktopState;
  const changed = previous && (KhConnection.view(previous).direct !== KhConnection.view(next).direct ||
    previous.authenticated !== next.authenticated || previous.profile?.khQuantSubject !== next.profile?.khQuantSubject);
  if (changed) { accountEpoch++; clearTimeout(accountRetryTimer); accountRetryTimer = null; accountLoadAttempt = 0; }
  if (!next.authenticated || previous?.profile?.khQuantSubject !== next.profile?.khQuantSubject) accountData = null;
  desktopState = next;
  renderConnector();
  renderAccount();
  const model = KhConnection.view(desktopState);
  if (model.authenticated && !model.direct && !accountData && !accountLoadBusy && !accountRetryTimer && accountLoadAttempt < 3) loadAccount();
}

function renderAccount() {
  const model = KhConnection.view(desktopState);
  const profile = accountData?.profile || desktopState?.profile || {};
  const name = model.authenticated ? profile.displayName || 'khLink user' : 'Signed out';
  $('avatar').textContent = model.authenticated ? initials(name) : 'KH';
  $('sheet-avatar').textContent = $('avatar').textContent;
  $('account-name').textContent = name;
  $('nav-account-name').textContent = name;
  $('account-summary-name').textContent = name;
  $('settings-account-name').textContent = name;
  $('settings-avatar').textContent = $('avatar').textContent;
  $('account-subject').textContent = model.authenticated ? `Account ID ${profile.khQuantSubject || ''}` : 'Sign in to use an account connection';
  const detail = model.direct ? (model.authenticated ? 'You are still signed in. Account sync is paused while paired directly.' : 'Paired directly without an account.') :
    model.authenticated ? 'Sign in to the same khLink account on your phone.' : model.online ? 'The background service is still connected. Sign in to manage devices.' : 'Sign in for an account connection or pair directly without signing in.';
  $('account-summary-detail').textContent = detail;
  $('sheet-account-status').textContent = detail;
  $('settings-account-detail').textContent = detail;
  show('header-login-button', !model.authenticated || model.loginRequired);
  show('sheet-login-button', !model.authenticated || model.loginRequired);
  show('logout-button', model.authenticated);
  show('logout-note', model.authenticated);
  $('logout-note').textContent = model.direct ? 'Signing out clears your desktop sign-in details. Your direct connection stays active.' : 'After you sign out here, the background connection to paired phones stays active.';
  show('sheet-account-connect', model.direct && model.authenticated);
  show('account-connect-button', !model.authenticated || model.direct || model.loginRequired);
  $('account-connect-button').textContent = model.authenticated && model.direct ? 'Reconnect account' : 'Sign in to khLink';
  show('membership-details', model.authenticated && !model.direct && Boolean(accountData));
  show('effective-badge', model.authenticated && !model.direct);
}

// A computer that joined an account waits for one of the account's other
// computers to hand it the key. Name them, and say what to do when that
// computer is gone (reinstalled, replaced, a throwaway sandbox).
function waitingForKeyDetail() {
  const names = (desktopState?.keyHolders || []).filter(Boolean);
  const which = names.length ? `“${names.join('”, “')}”` : 'another PC on this account';
  return `Waiting for khLink on ${which} to come online and send the account key. If you no longer use that PC, unpair it under Account devices. This PC will take over.`;
}

function renderConnector() {
  const connector = desktopState?.connector || {};
  const model = KhConnection.view(desktopState);
  const { direct, online } = model;
  const version = String(connector.version || 'unknown');
  const refreshError = connector.desktopRefresh?.lastError;
  const strip = $('connection-strip');
  const wasOnline = strip.classList.contains('online');
  strip.classList.toggle('online', online);
  $('connection-heading').textContent = model.title;
  $('connection-mode-label').textContent = direct ? 'Direct pairing' : 'Account connection';
  $('transport-diagnostic').textContent = direct ? 'Direct pairing' : 'Account connection';
  $('server-label').textContent = direct ? 'Direct connection' : 'Account service';
  $('refresh-button').textContent = model.action;
  $('connector-detail').textContent = direct ? (online ? 'Your messages, history and files use an encrypted connection between devices.' : model.running ? 'The service is ready. Select Pair phone to connect.' : 'Select Pair phone to start the local service.') :
    model.loginRequired ? (online ? 'The phone service is still connected. Sign in here to manage your devices.' : 'Sign in to the same khLink account on your PC and phone.') : online ? (refreshError ? `Could not refresh the desktop. ${refreshError}` : 'Connected. Your phone can sync and control this workspace.') : model.waitingForKey ? waitingForKeyDetail() : 'Select Reconnect to restore your account connection.';
  $('connector-diagnostic').textContent = model.running
    ? (desktopState?.engineMode === 'bundled' ? `Running · built-in v${version}` : `Running · v${version}`)
    : 'Stopped';
  $('settings-engine-status').textContent = $('connector-diagnostic').textContent;
  $('relay-diagnostic').textContent = direct ? 'Off while paired directly' : online ? 'Connected' : model.loginRequired ? 'Sign-in required' : 'Waiting';
  $('account-mode-button').setAttribute('aria-pressed', String(!direct));
  $('direct-button').setAttribute('aria-pressed', String(direct));
  $('devices-heading').textContent = direct ? 'Paired phone' : 'Account devices';
  $('device-hint').textContent = direct ? 'Scan the QR code with khLink on your phone.' : 'Sign in to the same account on your phone or use the pairing code below.';
  show('account-pairing-action', !direct && model.authenticated && !model.loginRequired);
  show('direct-device-actions', direct);
  $('direct-repair-button').textContent = online ? 'View pairing' : 'Pair phone';
  $('direct-server-button').textContent = model.authenticated ? 'Reconnect account' : 'Use account';
  $('autostart-toggle').checked = desktopState?.autostart || false;
  $('sheet-autostart-toggle').checked = desktopState?.autostart || false;
  const notifyOn = desktopState?.desktopNotifications !== false;
  $('notifications-toggle').checked = notifyOn;
  $('sheet-notifications-toggle').checked = notifyOn;
  if (direct) {
    setDeviceText($('device-count'), online ? '1 phone' : 'Waiting for phone');
    showDeviceMessage(online ? 'To share this screen, select Skydive on your paired phone and check the code on this PC.' : 'Generate a QR code to connect your phone.');
  } else if (accountData) {
    renderDevices(accountData.devices || []);
  } else {
    setDeviceText($('device-count'), model.authenticated ? 'Loading…' : 'Signed out');
    showDeviceMessage(model.authenticated ? 'Loading account devices…' : 'Sign in to see paired phones.');
  }
  if (wasOnline !== online) animateStatusChange();
}

// Unified update flow: when a newer desktop installer is available (even if
// the bundled engine also moved ahead), offer ONE combined update because the
// installer already ships the latest embedded engine. When only the bundled
// engine has a hotfix, apply it seamlessly in-app without reinstalling.
function renderUpdate() {
  const connector = Boolean(updateInfo?.bundled && updateInfo.available);
  const desktop = Boolean(updateInfo?.desktop?.available && updateInfo.desktop.url);
  show('update-row', Boolean(connector || desktop || updateBusy));
  // What the offered version changes, from the signed manifest.
  const notes = desktop && connector
    ? mergeUpdateNotes(updateInfo.desktop.notes, updateInfo.notes)
    : updateNotes(desktop ? updateInfo.desktop.notes : connector ? updateInfo.notes : '');
  // Several versions: each starts with a "【version】" line, shown as a heading.
  $('update-notes').replaceChildren(...notes.map((line) => {
    const version = line.match(/^【(.+)】$/);
    return Object.assign(document.createElement('li'), version ? { textContent: version[1], className: 'update-version' } : { textContent: line });
  }));
  show('update-notes', !updateBusy && notes.length > 0);
  show('update-details', !updateBusy && notes.length > 0);
  if (updateBusy) {
    $('update-label').textContent = updateBusyKind === 'desktop'
      ? (updateProgressText || 'Downloading and verifying desktop update…')
      : 'Updating built-in service…';
    $('update-button').disabled = true;
    return;
  }
  $('update-button').disabled = false;
  if (desktop && connector) {
    $('update-label').textContent = updateInfo.desktop.current
      ? `khLink update · ${updateInfo.desktop.current} → ${updateInfo.desktop.latest} with service ${updateInfo.latest}`
      : `khLink ${updateInfo.desktop.latest} available`;
    $('update-button').textContent = 'Update';
  } else if (desktop) {
    $('update-label').textContent = updateInfo.desktop.current
      ? `Desktop update · ${updateInfo.desktop.current} → ${updateInfo.desktop.latest}`
      : `Desktop ${updateInfo.desktop.latest} available`;
    $('update-button').textContent = 'Update';
  } else if (connector) {
    $('update-label').textContent = `Service update · ${updateInfo.installed} → ${updateInfo.latest}`;
    $('update-button').textContent = 'Update';
  }
  if (updateCheckFailed && (connector || desktop)) $('update-label').textContent += ' (last result, check failed)';
}

function updateNotes(text) {
  return String(text || '').split(/\r?\n/).map((line) => line.trim()).filter(Boolean).slice(0, 120);
}

function mergeUpdateNotes(primary, secondary) {
  const seen = new Set();
  const merged = [];
  for (const line of [...updateNotes(primary), ...updateNotes(secondary)]) {
    if (seen.has(line)) continue;
    seen.add(line);
    merged.push(line);
    if (merged.length >= 120) break;
  }
  return merged;
}

async function checkUpdates(manual = false) {
  if (updateCheckBusy) {
    if (manual) toast('Checking for updates…');
    return;
  }
  updateCheckBusy = true;
  updateCheckStartedAt = Date.now();
  const controls = ['check-updates-button', 'settings-check-updates'].map($);
  for (const button of controls) {
    button.disabled = true;
    button.textContent = 'Checking…';
  }
  try {
    updateInfo = await invoke('connector_update_check');
    updateCheckFailed = false;
    if (manual) toast((updateInfo?.bundled && updateInfo.available) || (updateInfo?.desktop?.available && updateInfo.desktop.url) ? 'Update available' : 'Up to date');
  } catch {
    // A transient outage must not silently discard an already found update.
    updateCheckFailed = true;
    if (manual) toast('Update check failed. Check your network and try again.');
  } finally {
    updateCheckBusy = false;
    for (const button of controls) {
      button.disabled = false;
      button.textContent = 'Check for updates';
    }
    renderUpdate();
  }
}

function handleDesktopUpdateProgress(payload) {
  if (!updateBusy || updateBusyKind !== 'desktop' || !payload) return;
  if (payload.stage === 'downloading') {
    updateProgressText = typeof payload.percent === 'number'
      ? `Downloading desktop update… ${payload.percent}%`
      : 'Downloading and verifying desktop update…';
  } else if (payload.stage === 'launching') {
    updateProgressText = 'Update verified. Starting installation…';
  }
  renderUpdate();
}

window.__TAURI__?.event?.listen?.('desktop-update-progress', (event) => {
  handleDesktopUpdateProgress(event?.payload);
});

window.__TAURI__?.event?.listen?.('engine-ready', async () => {
  try {
    applyDesktopState(await invoke('get_state'));
  } catch { /* next poll will recover */ }
});

async function runUpdate() {
  if (updateBusy || !updateInfo) return;
  const desktopAvailable = Boolean(updateInfo.desktop?.available && updateInfo.desktop?.url);
  if (desktopAvailable || !(updateInfo.bundled && updateInfo.available)) {
    if (!updateInfo.desktop?.url) return;
    updateBusy = true;
    updateBusyKind = 'desktop';
    updateProgressText = 'Downloading and verifying desktop update…';
    renderUpdate();
    let started = false;
    try {
      const result = await invoke('desktop_update_apply');
      if (result?.started) {
        started = true;
        updateProgressText = 'Installing update. khLink will restart automatically…';
        renderUpdate();
        toast(`Installing update ${result.version || updateInfo.desktop.latest}. khLink will restart automatically.`);
      } else {
        toast('khLink is up to date');
      }
    } catch (error) {
      toast(String(error));
    } finally {
      if (!started) {
        updateBusy = false;
        updateBusyKind = null;
        updateProgressText = '';
        renderUpdate();
      }
    }
    return;
  }
  updateBusy = true;
  updateBusyKind = 'connector';
  renderUpdate();
  try {
    const result = await invoke('connector_update_apply');
    toast(result.updated ? `Service updated to ${result.installed}` : 'Service is up to date');
  } catch (error) {
    toast(String(error));
  } finally {
    updateBusy = false;
    updateBusyKind = null;
    await checkUpdates();
  }
}

let sharedKeyCheckedAt = 0;
let pollConnectorNow = null;

function startConnectorPolling() {
  if (connectorTimer) return;
  const poll = async (force = false) => {
    if (connectorPollBusy) return;
    if (!force && document.hidden && !desktopState?.awaitingSharedKey) return;
    connectorPollBusy = true;
    try {
      applyDesktopState(await invoke('get_state'));
      // Polling only reflects the current state. Automatic recovery is
      // intentionally disabled; use the explicit "Reconnect" action when
      // the user wants to start the local connector. The one exception: a
      // computer that joined an account waits for its shared key and starts
      // its connector as soon as another computer has handed it over.
      if (desktopState?.awaitingSharedKey && Date.now() - sharedKeyCheckedAt > 15_000) {
        sharedKeyCheckedAt = Date.now();
        const result = await invoke('ensure_connector').catch(() => null);
        if (result && !result.keyPending) { toast('Account connected. Sync started on this PC.'); applyDesktopState(await invoke('get_state')); }
      }
    } catch {
      // Keep the last known state; the stale-heartbeat check will mark it offline.
      renderConnector();
    } finally {
      connectorPollBusy = false;
    }
  };
  pollConnectorNow = () => poll(true);
  connectorTimer = setInterval(poll, 4_000);
  poll(true);
}

async function refreshConnector() {
  const model = KhConnection.view(desktopState);
  if (model.direct) { await openDirect(); return; }
  if (model.loginRequired) { openLogin(); return; }
  const button = $('refresh-button');
  button.disabled = true;
  button.textContent = 'Connecting…';
  try {
    await invoke('ensure_connector');
    await new Promise((resolve) => setTimeout(resolve, 1_200));
    applyDesktopState(await invoke('get_state'));
  } catch (error) {
    if (/401|revoked|尚未登录/i.test(String(error))) { await load(); openLogin('Session expired. Authorise again.'); }
    else toast(`Could not start the service. ${error}`);
  } finally {
    button.disabled = false;
    renderConnector();
  }
}

let restartEngineBusy = false;

async function restartEngine() {
  if (restartEngineBusy) return;
  restartEngineBusy = true;
  const button = $('restart-engine-button');
  button.disabled = true;
  button.textContent = 'Restarting…';
  try {
    const result = await invoke('restart_engine');
    applyDesktopState(await invoke('get_state'));
    toast(result?.running ? 'Service restarted and online' : 'Restart requested. Waiting for service…');
  } catch (error) {
    toast(`Could not restart the service. ${error}`);
  } finally {
    restartEngineBusy = false;
    button.disabled = false;
    button.textContent = 'Restart service';
  }
}

async function loadAccount({ retry = true } = {}) {
  if (!desktopState?.authenticated || KhConnection.view(desktopState).direct) return;
  if (accountLoadBusy) return;
  accountLoadBusy = true;
  const epoch = accountEpoch;
  try {
    const result = await invoke('account');
    if (epoch !== accountEpoch) return;
    accountData = result;
    accountLoadAttempt = 0;
    const profile = accountData.profile || {};
    const name = profile.displayName || 'khLink user';
    $('avatar').textContent = initials(name);
    $('sheet-avatar').textContent = initials(name);
    $('account-name').textContent = name;
  $('nav-account-name').textContent = name;
    $('account-subject').textContent = `Account ID ${profile.khQuantSubject || ''}`;
    const entries = Object.fromEntries((accountData.entitlements || []).map((item) => [item.product, item]));
    const link = entries.kh_link || {};
    $('khlink-state').textContent = stateLabel(link.state === 'expired' && !link.expiresAt ? '' : link.state);
    $('khlink-expiry').textContent = expiryLabel(link.expiresAt, '');
    // khLink is free (2026-11-06) and its VIP is no longer sold: the row shows
    // only for an account that still holds one.
    $('khlink-row').classList.toggle('hidden', !link.state);
    const effective = accountData.effectiveEntitlement || {};
    $('effective-badge').textContent = effective.canWrite ? 'Available' : 'Read only';
    $('effective-badge').classList.toggle('inactive', !effective.canWrite);
    renderDevices(accountData.devices || []);
    renderAccount();
  } catch (error) {
    if (epoch !== accountEpoch) return;
    $('device-count').textContent = 'Unavailable';
    $('effective-badge').textContent = 'Account unavailable';
    $('effective-badge').classList.add('inactive');
    // A revoked/expired session cannot be fixed by "Reconnect" (that only restarts
    // the local connector). Drop back to the login screen so the user can sign in
    // again instead of staring at a dead dashboard.
    if (/\b401\b|revoked|unauthorized|尚未登录/i.test(String(error))) {
      clearTimeout(accountRetryTimer); accountRetryTimer = null;
      accountLoadAttempt = 0;
      await load();
      openLogin('Session expired. Sign in again.');
      return;
    }
    toast(`Could not check the account. ${String(error)}`);
    if (retry && accountLoadAttempt < 3) {
      accountLoadAttempt += 1;
      clearTimeout(accountRetryTimer);
      accountRetryTimer = setTimeout(() => {
        accountRetryTimer = null;
        loadAccount({ retry: true });
      }, 2_500);
    }
  } finally {
    accountLoadBusy = false;
  }
}

function setDeviceText(element, value) {
  const text = String(value ?? '');
  if (element.textContent !== text) element.textContent = text;
}

function showDeviceMessage(message) {
  const target = $('device-list');
  if (deviceListMode !== 'message' || target.textContent !== message) target.textContent = message;
  deviceListMode = 'message';
  deviceRows.clear();
}

function createDeviceRow(device, type) {
  const row = document.createElement('div');
  row.className = 'device-row weui-cell';
  const icon = document.createElement('div');
  icon.className = 'device-icon weui-cell__hd';
  const copy = document.createElement('div');
  copy.className = 'device-copy weui-cell__bd';
  const strong = document.createElement('strong');
  const detail = document.createElement('span');
  copy.append(strong, detail);
  row.append(icon, copy);
  const record = { row, icon, strong, detail, type, device };
  if (['android', 'desktop', 'connector'].includes(type)) {
    const revoke = document.createElement('button');
    revoke.className = 'text-button';
    revoke.textContent = 'Unpair';
    // Read the current device, not the object captured by an earlier poll.
    revoke.addEventListener('click', async () => {
      const current = record.device;
      const kind = type === 'android' ? 'phone' : 'PC';
      if (!confirm(`Unpair ${current.name}? This ${kind} will need to sign in or scan a code to reconnect.`)) return;
      try { await invoke('revoke_device', { deviceId: current.id }); await loadAccount(); } catch (error) { toast(String(error)); }
    });
    row.append(revoke);
  }
  return record;
}

function renderDevices(devices) {
  const target = $('device-list');
  const localDesktopId = String(desktopState?.deviceId || '');
  const localConnectorId = localDesktopId ? `${localDesktopId}.connector` : '';
  const active = devices
    .filter((device) => {
      const type = String(device.type || '').toLowerCase();
      const id = String(device.id || '');
      const local = device.local === true || id === localDesktopId || id === localConnectorId;
      return !device.revokedAt && !local && ['android', 'desktop', 'connector'].includes(type);
    });
  setDeviceText($('device-count'), `${active.length} ${active.length === 1 ? 'device' : 'devices'}`);
  if (!active.length) { showDeviceMessage('No paired devices yet'); return; }
  if (deviceListMode !== 'rows') { target.replaceChildren(); deviceRows.clear(); deviceListMode = 'rows'; }
  const previousOrder = new Map(Array.from(target.children, (row, index) => [row, index]));
  const occurrences = new Map();
  const keyed = active.map((device, index) => {
    const id = String(device.id || '');
    const base = id ? `id:${id}` : `missing:${index}`;
    const count = occurrences.get(base) || 0;
    occurrences.set(base, count + 1);
    return { device, key: `${base}:${count}`, index };
  });
  // Keep the existing order among devices with the same online state even if
  // the server returns them in a different order on the next refresh.
  keyed.sort((a, b) => Number(b.device.online === true) - Number(a.device.online === true) ||
    (previousOrder.get(deviceRows.get(a.key)?.row) ?? Infinity) - (previousOrder.get(deviceRows.get(b.key)?.row) ?? Infinity) || a.index - b.index);
  const wanted = new Set(keyed.map(({ key }) => key));
  for (const [key, record] of deviceRows) if (!wanted.has(key)) { record.row.remove(); deviceRows.delete(key); }
  keyed.forEach(({ device, key }, index) => {
    const type = String(device.type || '').toLowerCase();
    let record = deviceRows.get(key);
    if (record && record.type !== type) { record.row.remove(); deviceRows.delete(key); record = null; }
    if (!record) { record = createDeviceRow(device, type); deviceRows.set(key, record); }
    record.device = device;
    setDeviceText(record.icon, type === 'android' ? 'M' : 'C');
    setDeviceText(record.strong, device.name);
    const typeLabel = type === 'android' ? 'Android phone' : type === 'connector' ? 'PC (khLink)' : 'Desktop';
    const shortId = String(device.id || '').slice(-6);
    setDeviceText(record.detail, `${typeLabel} · ${device.online === true ? 'Online' : 'Paired'}${shortId ? ` · ${shortId}` : ''}`);
    if (target.children[index] !== record.row) target.insertBefore(record.row, target.children[index] || null);
  });
}

function formatTokens(value) {
  const number = Number(value || 0);
  return number.toLocaleString('en-AU');
}

function renderUsage(usageData) {
  const values = usageData || {};
  const total = formatTokens(values.totalTokens);
  const input = formatTokens(values.inputTokens);
  const output = formatTokens(values.outputTokens);
  const reasoning = formatTokens(values.reasoningOutputTokens);
  const cache = formatTokens(values.cachedInputTokens);
  $('usage-total').textContent = total;
  $('usage-input').textContent = input;
  $('usage-output').textContent = output;
  $('usage-reasoning').textContent = reasoning;
  $('usage-cache').textContent = cache;
  $('usage-sessions').textContent = `Chats · ${formatTokens(values.sessionCount)}`;
  // No Codex session on this PC (Codex not installed or never used): the
  // usage cards would only show zeros, so leave them out.
  const none = usageData && Number(values.updatedAt || 0) > 0 && !Number(values.sessionCount || 0);
  document.querySelectorAll('.usage-dashboard-panel, .usage-card, .usage-note').forEach((el) => el.classList.toggle('hidden', none));
}

// Returning from the tray or another window should not leave a six-hour-old
// release offer on screen. Coalesce focus/visibility events and limit retries.
function refreshWhenVisible() {
  if (document.hidden) return;
  if (Date.now() - updateCheckStartedAt >= UPDATE_FOCUS_CHECK_INTERVAL_MS) checkUpdates();
}
document.addEventListener('visibilitychange', () => { if (!document.hidden) { pollConnectorNow?.(); loadUsage(); refreshWhenVisible(); } });
window.addEventListener('focus', refreshWhenVisible);

async function loadUsage() {
  if (usageLoadBusy || !desktopState || document.hidden) return;
  usageLoadBusy = true;
  try { renderUsage(await invoke('usage')); }
  catch { renderUsage({}); }
  finally { usageLoadBusy = false; }
}

function renderDiagnostics(data) {
  const current = data?.current || {};
  const age = data?.heartbeatAgeMs == null ? 'unknown' : `${Math.max(0, Math.floor(Number(data.heartbeatAgeMs) / 1000))} s ago`;
  const currentOnline = Boolean(current.connected || current.online) && Number(data?.heartbeatAgeMs ?? Number.MAX_SAFE_INTEGER) <= 15_000;
  $('diagnostic-current').textContent = currentOnline ? `Online · ${age}` : `Check connection · ${age}`;
  $('diagnostic-version').textContent = `v${current.version || 'unknown'} · ${current.lifecycle || 'unknown'}`;
  $('diagnostic-threads').textContent = `Active tasks · ${Array.isArray(current.activeThreads) ? current.activeThreads.length : 0}`;
  const checks = $('diagnostic-checks');
  checks.replaceChildren();
  (data?.checks || []).forEach((check) => {
    const row = document.createElement('div');
    row.className = `diagnostic-check ${check.ok ? 'ok' : 'bad'}`;
    const icon = document.createElement('span');
    icon.textContent = check.ok ? '✓' : '!';
    const body = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = String(check.name ?? '');
    const msg = document.createElement('small');
    msg.textContent = String(check.message ?? '');
    body.append(title, msg);
    row.append(icon, body);
    checks.append(row);
  });
  const entries = $('diagnostic-log');
  entries.replaceChildren();
  const list = (data?.entries || []).slice().reverse();
  if (!list.length) entries.textContent = 'No recent errors';
  list.forEach((entry) => {
    const row = document.createElement('div');
    const level = ['info', 'warn', 'error'].includes(entry.level) ? entry.level : 'info';
    row.className = `diagnostic-entry ${level}`;
    const at = entry.at ? new Date(Number(entry.at)).toLocaleString('en-AU', { hour12: false }) : '';
    const timeEl = document.createElement('time');
    timeEl.textContent = at;
    const textEl = document.createElement('span');
    textEl.textContent = String(entry.message || entry.kind || 'Connection changed');
    row.append(timeEl, textEl);
    entries.append(row);
  });
}

async function loadDiagnostics() {
  if (diagnosticsLoadBusy) return;
  diagnosticsLoadBusy = true;
  $('diagnostic-refresh').disabled = true;
  try {
    const [diagnosticsResult, usageResult] = await Promise.allSettled([invoke('diagnostics'), invoke('usage')]);
    if (diagnosticsResult.status !== 'fulfilled') throw diagnosticsResult.reason;
    renderDiagnostics(diagnosticsResult.value);
    if (usageResult.status === 'fulfilled') renderUsage(usageResult.value);
    else { renderUsage({}); toast('Usage unavailable. You can still view diagnostics.'); }
    show('diagnostics-dialog');
    animateReveal('diagnostics-dialog', '.diagnostics-dialog');
  } catch (error) { toast(`Could not load diagnostics. ${error}`); }
  finally { diagnosticsLoadBusy = false; $('diagnostic-refresh').disabled = false; }
}

function openLogin(message = 'Only enter your account credentials on khsci.com.') {
  show('account-sheet', false);
  show('login-mode-note', KhConnection.view(desktopState).direct);
  if (!loginBusy) { $('login-status').textContent = message; $('login-button').disabled = false; }
  show('login-view');
  animateReveal('login-view', '.login-panel');
}

async function closeLogin() {
  ++loginEpoch;
  clearTimeout(loginTimer); loginTimer = null; loginBusy = false;
  $('login-button').disabled = false;
  try { await invoke('cancel_login'); } catch (error) { toast(String(error)); }
  show('login-view', false);
}

async function useAccountConnection() {
  if (accountConnectionBusy) return;
  const model = KhConnection.view(desktopState);
  if (!model.authenticated || model.loginRequired) { openLogin(); return; }
  accountConnectionBusy = true;
  for (const id of ['account-mode-button', 'account-connect-button', 'sheet-account-connect', 'direct-server-button']) $(id).disabled = true;
  show('account-sheet', false);
  try {
    await invoke('ensure_connector');
    await load();
    if (!accountData) await loadAccount({ retry: false });
  } catch (error) {
    if (/401|revoked|尚未登录/i.test(String(error))) { await load(); openLogin('Session expired. Authorise again.'); }
    else toast(`Could not connect your account. ${error}`);
  } finally {
    accountConnectionBusy = false;
    for (const id of ['account-mode-button', 'account-connect-button', 'sheet-account-connect', 'direct-server-button']) $(id).disabled = false;
  }
}

async function beginLogin() {
  if (loginBusy) return;
  loginBusy = true;
  const epoch = ++loginEpoch;
  $('login-button').disabled = true;
  $('login-status').textContent = 'Opening sign-in page…';
  const fail = (error) => {
    if (epoch !== loginEpoch) return;
    clearTimeout(loginTimer); loginTimer = null; loginBusy = false;
    $('login-button').disabled = false; $('login-status').textContent = String(error);
  };
  try {
    await invoke('begin_login');
    if (epoch !== loginEpoch) { await invoke('cancel_login'); return; }
    $('login-status').textContent = 'Finish signing in via your browser, then return here.';
    const poll = async () => {
      if (epoch !== loginEpoch) return;
      try {
        const result = await invoke('poll_login');
        if (epoch !== loginEpoch) return;
        if (result.status === 'complete') {
          loginBusy = false; loginTimer = null; $('login-button').disabled = false;
          show('login-view', false);
          accountEpoch++; accountData = null; accountLoadAttempt = 0;
          await load();
          toast(result.connectorError ? `Signed in. Could not reconnect. ${result.connectorError}` : 'Signed in');
          return;
        }
        loginTimer = setTimeout(poll, 900);
      } catch (error) { fail(error); }
    };
    loginTimer = setTimeout(poll, 900);
  } catch (error) { fail(error); }
}

async function createPairing() {
  try {
    pairing = await invoke('create_pairing');
    $('qr-code').innerHTML = pairing.qrSvg;
    $('pairing-status').textContent = 'Waiting for scan…';
    $('confirm-pairing').disabled = false;
    show('pairing-request', false);
    show('pairing-dialog');
    animateReveal('pairing-dialog', '.pairing-dialog');
    if (motion && !reduceMotion) motion.from('#qr-code', { autoAlpha: 0, scale: 0.92, duration: 0.4, delay: 0.08, ease: 'back.out(1.4)' });
    clearInterval(pairingTimer);
    pairingTimer = setInterval(updatePairing, 900);
    updateCountdown();
  } catch (error) { toast(String(error)); }
}

function closePairingDialog() {
  clearInterval(pairingTimer);
  pairingTimer = null;
  pairingPollBusy = false;
  pairing = null;
  $('confirm-pairing').disabled = false;
  show('pairing-request', false);
  show('pairing-dialog', false);
}

async function updatePairing() {
  if (!pairing || pairingPollBusy) return;
  updateCountdown();
  if (Date.now() >= pairing.expiresAt) {
    clearInterval(pairingTimer);
    $('pairing-status').textContent = 'Code expired. Generate another code.';
    return;
  }
  const requestedId = pairing.id;
  pairingPollBusy = true;
  try {
    const status = await invoke('pairing_status', { id: requestedId });
    if (!pairing || pairing.id !== requestedId) return;
    if (status.status === 'pending') {
      $('pairing-device').textContent = status.deviceName || 'Android phone';
      const wasHidden = $('pairing-request').classList.contains('hidden');
      show('pairing-request');
      if (wasHidden) animateReveal('pairing-request');
      $('pairing-status').textContent = 'Check the device before confirming';
    } else if (status.status === 'confirmed' || status.status === 'consumed') {
      $('pairing-status').textContent = status.status === 'consumed' ? 'Phone paired' : 'Confirmed. Waiting for phone…';
      if (status.status === 'consumed') { closePairingDialog(); await loadAccount(); }
    }
  } catch (error) {
    if (pairing && pairing.id === requestedId) $('pairing-status').textContent = String(error);
  }
  finally { pairingPollBusy = false; }
}

function updateCountdown() {
  const seconds = Math.max(0, Math.ceil((pairing.expiresAt - Date.now()) / 1000));
  $('pairing-countdown').textContent = `Code expires in ${seconds} s`;
}

async function setAutostart(enabled) {
  try {
    const value = await invoke('set_autostart', { enabled });
    desktopState.autostart = value;
    $('autostart-toggle').checked = value;
    $('sheet-autostart-toggle').checked = value;
  } catch (error) {
    $('autostart-toggle').checked = desktopState?.autostart || false;
    $('sheet-autostart-toggle').checked = desktopState?.autostart || false;
    toast(String(error));
  }
}

async function setNotifications(enabled) {
  try {
    const value = await invoke('set_notifications', { enabled });
    if (desktopState) desktopState.desktopNotifications = value;
    $('notifications-toggle').checked = value;
    $('sheet-notifications-toggle').checked = value;
  } catch (error) {
    const fallback = desktopState?.desktopNotifications !== false;
    $('notifications-toggle').checked = fallback;
    $('sheet-notifications-toggle').checked = fallback;
    toast(String(error));
  }
}

document.addEventListener('DOMContentLoaded', () => {
  // The version comes from the app itself (tauri.conf.json), so it never goes stale.
  window.__TAURI__.app.getVersion().then((version) => {
    $('desktop-version').textContent = version;
    $('desktop-version-footer').textContent = version;
    $('settings-desktop-version').textContent = 'Version ' + version;
  }).catch(() => {});
  $('login-button').addEventListener('click', beginLogin);
  $('header-login-button').addEventListener('click', () => openLogin());
  $('sheet-login-button').addEventListener('click', () => openLogin());
  $('login-close').addEventListener('click', closeLogin);
  $('login-cancel').addEventListener('click', closeLogin);
  for (const id of ['account-mode-button', 'account-connect-button', 'sheet-account-connect', 'direct-server-button']) $(id).addEventListener('click', useAccountConnection);
  $('refresh-button').addEventListener('click', refreshConnector);
  $('diagnostics-button').addEventListener('click', loadDiagnostics);
  $('settings-diagnostics').addEventListener('click', loadDiagnostics);
  $('diagnostic-refresh').addEventListener('click', loadDiagnostics);
  $('diagnostic-clear').addEventListener('click', async () => {
    try { await invoke('clear_diagnostics'); await loadDiagnostics(); toast('Diagnostics log cleared'); }
    catch (error) { toast(String(error)); }
  });
  $('pair-button').addEventListener('click', createPairing);
  for (const id of ['account-button', 'settings-manage-account']) $(id).addEventListener('click', () => {
    show('account-sheet');
    animateReveal('account-sheet', '.sheet');
  });
  $('sheet-devices').addEventListener('click', () => {
    show('account-sheet', false);
    window.KhProfiles?.navigate('remote');
    $('devices-panel').scrollIntoView({ behavior: 'smooth', block: 'center' });
  });
  $('confirm-pairing').addEventListener('click', async () => {
    const button = $('confirm-pairing');
    button.disabled = true;
    $('pairing-status').textContent = 'Confirming device…';
    try { await invoke('confirm_pairing', { id: pairing.id }); show('pairing-request', false); $('pairing-status').textContent = 'Confirmed. Waiting for your phone to finish pairing…'; }
    catch (error) { toast(String(error)); }
    finally { button.disabled = false; }
  });
  $('logout-button').addEventListener('click', async () => {
    try { await closeLogin(); await invoke('logout'); accountEpoch++; accountData = null; show('account-sheet', false); await load(); }
    catch (error) { toast(String(error)); }
  });
  $('update-button').addEventListener('click', runUpdate);
  $('check-updates-button').addEventListener('click', () => checkUpdates(true));
  $('settings-check-updates').addEventListener('click', () => checkUpdates(true));
  $('restart-engine-button').addEventListener('click', restartEngine);
  $('autostart-toggle').addEventListener('change', (event) => setAutostart(event.target.checked));
  $('sheet-autostart-toggle').addEventListener('change', (event) => setAutostart(event.target.checked));
  $('notifications-toggle').addEventListener('change', (event) => setNotifications(event.target.checked));
  $('sheet-notifications-toggle').addEventListener('change', (event) => setNotifications(event.target.checked));
  document.querySelectorAll('[data-close]').forEach((button) => button.addEventListener('click', () => {
    if (button.dataset.close === 'pairing-dialog') closePairingDialog();
    else show(button.dataset.close, false);
  }));
  for (const id of ['account-sheet', 'diagnostics-dialog', 'chrome-help-dialog', 'phone-shell-sheet']) {
    const overlay = $(id);
    overlay?.addEventListener('click', (event) => {
      if (event.target === overlay) show(id, false);
    });
  }
  document.addEventListener('keydown', (event) => {
    if (event.key !== 'Escape' || event.isComposing) return;
    if (!$('login-view').classList.contains('hidden')) { event.stopImmediatePropagation?.(); closeLogin(); return; }
    if (!$('pairing-dialog').classList.contains('hidden')) { event.stopImmediatePropagation?.(); closePairingDialog(); return; }
    if (!$('direct-dialog').classList.contains('hidden')) { event.stopImmediatePropagation?.(); if (typeof closeDirect === 'function') closeDirect(); else show('direct-dialog', false); return; }
    for (const id of ['phone-shell-sheet', 'diagnostics-dialog', 'account-sheet', 'chrome-help-dialog']) {
      if (!$(id).classList.contains('hidden')) { event.stopImmediatePropagation?.(); show(id, false); return; }
    }
  });
  document.querySelectorAll('[data-url]').forEach((button) => button.addEventListener('click', () => invoke('open_external', { url: button.dataset.url }).catch((error) => toast(String(error)))));
  load();
  checkUpdates();
  setInterval(checkUpdates, UPDATE_CHECK_INTERVAL_MS);
});
