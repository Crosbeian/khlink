(function (root) {
  function view(state, now = Date.now()) {
    const connector = state?.connector || {};
    const direct = (state?.connectionMode || connector.connectionMode) === 'direct';
    const authenticated = state?.authenticated === true;
    const at = Number(connector.updatedAt || connector.updated_at || 0);
    const fresh = at > 0 && now - at <= 15_000;
    const running = fresh && !['stopped', 'stopping'].includes(connector.lifecycle);
    const matching = !connector.connectionMode || connector.connectionMode === (direct ? 'direct' : 'server');
    const online = fresh && matching && (direct ? connector.directConnected === true :
      connector.connected === true || connector.online === true || connector.state === 'online');
    const loginRequired = !direct && !authenticated;
    // Joined an account that already has another computer and waits for it
    // to hand over the shared account key.
    const waitingForKey = !direct && authenticated && !online && state?.awaitingSharedKey === true;
    return { direct, authenticated, fresh, running, online, loginRequired, waitingForKey,
      age: at > 0 ? Math.max(0, Math.floor((now - at) / 1000)) : null,
      title: direct ? (online ? 'Phone paired' : 'Phone disconnected') : online ? (authenticated ? 'Connected via account' : 'Background service online') : loginRequired ? 'Connect your phone' : waitingForKey ? 'Waiting for the key from another PC' : 'Account disconnected',
      action: direct ? (online ? 'View pairing' : 'Pair phone') : loginRequired ? 'Sign in' : 'Reconnect',
    };
  }
  root.KhConnection = { view };
  if (typeof module !== 'undefined' && module.exports) module.exports = root.KhConnection;
})(globalThis);
