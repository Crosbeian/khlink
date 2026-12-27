// How often an unchanged presence still says "here" (see Connector.publishPresence).
// The callers tick every second, so a late tick must not cost a whole one more.
const PRESENCE_BEAT_MS = 5_000;
const presenceBeatDue = (last, now) => !last || now < last || now - last >= PRESENCE_BEAT_MS - 300;
module.exports = { PRESENCE_BEAT_MS, presenceBeatDue };
