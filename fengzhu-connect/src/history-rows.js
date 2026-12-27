'use strict';

// The stored rows of one conversation, as a file that only grows.
//
// Each conversation used to be one JSON array that was written again in full
// for every new item: a running 241 MB conversation meant 241 MB of text built
// in memory and written to disk every few seconds, and a file could not grow
// past the 512 MB Node allows for one string (2026-12-27: one was at 507 MB).
//
// Now a line is added per changed row and only an index (where each row is) is
// kept in memory. A line is `[id,order,savedAt,createdAt]<tab><row>`, or
// `[id]` for a removed row; the last line of an id counts. The space of
// replaced rows is recovered once they take more than the live ones.

const fs = require('node:fs');
const path = require('node:path');

const READ_BYTES = 4 * 1024 * 1024;
const COPY_BYTES = 8 * 1024 * 1024;
const COMPACT_MIN_BYTES = 16 * 1024 * 1024;
const SYNC_DELAY_MS = 1_000;

const legacyFile = (file) => file.replace(/\.rows$/, '.json');
const exists = (file) => fs.promises.access(file).then(() => true, () => false);

function lineOf(row) {
  return Buffer.from(`${JSON.stringify([row.id, row.itemOrder, row.savedAt ?? null, row.createdAt ?? null])}\t${JSON.stringify(row)}\n`);
}

/** Every line of a file as { at, bytes } (without its newline); `open` marks a last line without one. */
async function* readLines(handle, chunkBytes = READ_BYTES) {
  let at = 0; let parts = []; let held = 0; let position = 0;
  while (true) {
    const chunk = Buffer.allocUnsafe(chunkBytes);
    const { bytesRead } = await handle.read(chunk, 0, chunkBytes, position);
    if (!bytesRead) break;
    position += bytesRead;
    const data = chunk.subarray(0, bytesRead);
    let from = 0;
    for (let end = data.indexOf(10); end >= 0; end = data.indexOf(10, from)) {
      const piece = data.subarray(from, end);
      const bytes = parts.length ? Buffer.concat([...parts, piece]) : piece;
      yield { at, bytes };
      at += bytes.length + 1; from = end + 1; parts = []; held = 0;
    }
    if (from < data.length) { parts.push(data.subarray(from)); held += data.length - from; }
  }
  if (held) yield { at, bytes: Buffer.concat(parts), open: true };
}

/** { id, order, savedAt, createdAt, from } of a line; `from` is where the row starts, absent for a removal. */
function parseHead(bytes) {
  const tab = bytes.indexOf(9);
  const head = JSON.parse(bytes.toString('utf8', 0, tab < 0 ? bytes.length : tab));
  if (!Array.isArray(head) || typeof head[0] !== 'string') throw new Error('Unknown history line');
  if (tab < 0) { if (head.length !== 1) throw new Error('Incomplete history line'); return { id: head[0] }; }
  // A row is one flat object; a line cut short and continued does not end so.
  if (bytes[tab + 1] !== 123 || bytes[bytes.length - 1] !== 125) throw new Error('Incomplete history line');
  return { id: head[0], order: head[1] ?? undefined, savedAt: head[2] ?? undefined, createdAt: head[3] ?? undefined, from: tab + 1 };
}

/**
 * Rows of the former JSON array, one at a time, whatever its size. Rows are
 * flat objects, and a quote inside a JSON string is escaped, so `},{"` only
 * occurs between two rows.
 */
async function* readLegacyRows(file) {
  const stream = fs.createReadStream(file, { encoding: 'utf8', highWaterMark: 1024 * 1024 });
  let tail = ''; let started = false;
  for await (const chunk of stream) {
    tail += chunk;
    if (!started) {
      if (!tail.trimStart()) continue;
      if (!tail.trimStart().startsWith('[')) throw new Error('Expected JSON array');
      tail = tail.trimStart().slice(1); started = true;
    }
    const split = /}\s*,\s*(?=\{\s*")/g;
    let from = 0; let boundary;
    while ((boundary = split.exec(tail))) { yield JSON.parse(tail.slice(from, boundary.index + 1)); from = split.lastIndex; }
    tail = tail.slice(from);
  }
  const last = tail.trimEnd();
  if (!started || !last.endsWith(']')) throw new Error('Incomplete JSON array');
  if (last.slice(0, -1).trim()) yield JSON.parse(last.slice(0, -1));
}

class HistoryRows {
  constructor(file, { onDamage = () => {}, compactMinBytes = COMPACT_MIN_BYTES, onError = () => {} } = {}) {
    this.file = file; this.onDamage = onDamage; this.onError = onError; this.compactMinBytes = compactMinBytes;
    this.index = new Map(); this.byOrder = new Map();
    this.handle = null; this.size = 0; this.live = 0;
    this.tail = Promise.resolve(); this.busy = 0; this.syncTimer = null; this.unsynced = false;
  }

  // One operation at a time: a read never sees a file being replaced.
  run(work) {
    this.busy += 1;
    const result = this.tail.then(async () => {
      if (!this.handle) await this.load();
      return work();
    });
    this.tail = result.catch(() => {}).finally(() => { this.busy -= 1; });
    return result;
  }

  async load() {
    const legacy = legacyFile(this.file);
    await fs.promises.rm(`${this.file}.tmp`, { force: true }).catch(() => {});
    const converted = await exists(this.file);
    const hasLegacy = await exists(legacy);
    if (!converted && hasLegacy && !await this.convert(legacy)) this.onDamage(legacy);
    this.index = new Map(); this.byOrder = new Map(); this.live = 0; this.size = 0;
    const handle = await fs.promises.open(this.file, 'a+', 0o600);
    try {
      let damaged = 0;
      for await (const line of readLines(handle)) {
        // Writing was cut short here (the connector was stopped): that row was
        // never confirmed, so its sender sends it again.
        // (By path: Windows does not let an append handle shorten its file.)
        if (line.open) { await fs.promises.truncate(this.file, line.at); break; }
        this.size = line.at + line.bytes.length + 1;
        if (!line.bytes.length) continue;
        try { this.place(parseHead(line.bytes), line.at, line.bytes.length); } catch { damaged += 1; }
      }
      this.handle = handle;
      if (damaged) this.onDamage(this.file, damaged);
    } catch (error) { await handle.close().catch(() => {}); throw error; }
    // An older version ran in between and started a new array: take its rows.
    if (converted && hasLegacy) await this.merge(legacy);
  }

  place(head, at, length) {
    const old = this.index.get(head.id);
    if (old) {
      this.live -= old.lineBytes; this.index.delete(head.id);
      if (this.byOrder.get(old.order) === head.id) this.byOrder.delete(old.order);
    }
    if (head.from === undefined) return;
    this.index.set(head.id, { id: head.id, order: head.order, savedAt: head.savedAt, createdAt: head.createdAt,
      at: at + head.from, length: length - head.from, lineAt: at, lineBytes: length + 1 });
    this.byOrder.set(head.order, head.id); this.live += length + 1;
  }

  /** Writes the former array in the new form; false when it is damaged (it is then set aside). */
  async convert(legacy) {
    const temporary = `${this.file}.tmp`;
    const out = await fs.promises.open(temporary, 'w', 0o600);
    let ok = true;
    try {
      let batch = []; let bytes = 0;
      const flush = async () => { if (bytes) await out.appendFile(Buffer.concat(batch)); batch = []; bytes = 0; };
      try {
        for await (const row of readLegacyRows(legacy)) {
          const line = lineOf(row); batch.push(line); bytes += line.length;
          if (bytes >= COPY_BYTES) await flush();
        }
      } catch (error) { if (error.code) throw error; ok = false; }
      if (ok) { await flush(); await out.datasync(); }
    } finally { await out.close(); }
    if (!ok) {
      await fs.promises.rm(temporary, { force: true });
      await fs.promises.rename(legacy, `${legacy}.damaged-${Date.now()}`);
      return false;
    }
    await this.replace(temporary);
    await fs.promises.rm(legacy, { force: true }).catch(this.onError);
    return true;
  }

  async merge(legacy) {
    const newer = [];
    try {
      for await (const row of readLegacyRows(legacy)) {
        const known = this.index.get(row.id);
        if (!known || (row.savedAt || 0) > (known.savedAt || 0)) newer.push(row);
      }
    } catch (error) { if (error.code) throw error; this.onDamage(legacy); }
    if (newer.length) await this.append(newer);
    await this.handle.datasync();
    await fs.promises.rm(legacy, { force: true }).catch(this.onError);
  }

  // Windows refuses to replace a file while a search or a virus scan has it open.
  async replace(temporary) {
    for (let attempt = 0; ; attempt += 1) {
      try { await fs.promises.rename(temporary, this.file); return; } catch (error) {
        if (!['EPERM', 'EACCES', 'EBUSY'].includes(error.code) || attempt >= 6) throw error;
        await new Promise((resolve) => setTimeout(resolve, 50 * (attempt + 1)));
      }
    }
  }

  /** Stores rows; one that takes another row's place in the order replaces it. */
  put(rows) {
    return this.run(async () => { await this.append(rows); await this.compactIfDue(); });
  }

  async append(rows) {
    const lines = []; const placed = []; let at = this.size;
    const orders = new Map();
    const add = (head, line) => { lines.push(line); placed.push([head, at, line.length - 1]); at += line.length; };
    for (const row of rows) {
      const other = orders.has(row.itemOrder) ? orders.get(row.itemOrder) : this.byOrder.get(row.itemOrder);
      if (other !== undefined && other !== row.id) add({ id: other }, Buffer.from(`${JSON.stringify([other])}\n`));
      const line = lineOf(row);
      add(parseHead(line.subarray(0, -1)), line);
      orders.set(row.itemOrder, row.id);
    }
    if (!lines.length) return;
    const data = Buffer.concat(lines);
    try { await this.handle.appendFile(data); }
    catch (error) {
      // Part of it may be on disk: read the file again before the next use.
      const { handle } = this; this.handle = null; await handle.close().catch(() => {});
      throw error;
    }
    this.size += data.length;
    for (const [head, from, length] of placed) this.place(head, from, length);
    this.syncSoon();
  }

  syncSoon() {
    this.unsynced = true;
    if (this.syncTimer) return;
    this.syncTimer = setTimeout(() => { this.syncTimer = null; this.sync().catch(this.onError); }, SYNC_DELAY_MS);
    this.syncTimer.unref?.();
  }

  async sync() {
    if (!this.unsynced || !this.handle) return;
    this.unsynced = false; await this.handle.datasync();
  }

  async compactIfDue() {
    const dead = this.size - this.live;
    if (dead <= Math.max(this.compactMinBytes, this.live)) return;
    const temporary = `${this.file}.tmp`;
    try {
      const out = await fs.promises.open(temporary, 'w', 0o600);
      try {
        // Rows next to each other are copied in one go.
        let from = -1; let end = -1;
        const copy = async () => {
          for (let at = from; at < end;) {
            const { bytesRead, buffer } = await this.handle.read(Buffer.allocUnsafe(Math.min(COPY_BYTES, end - at)), 0, Math.min(COPY_BYTES, end - at), at);
            if (!bytesRead) throw new Error('History file is shorter than its index');
            await out.appendFile(buffer.subarray(0, bytesRead)); at += bytesRead;
          }
        };
        for (const entry of [...this.index.values()].sort((a, b) => a.lineAt - b.lineAt)) {
          if (entry.lineAt === end) { end += entry.lineBytes; continue; }
          if (from >= 0) await copy();
          from = entry.lineAt; end = entry.lineAt + entry.lineBytes;
        }
        if (from >= 0) await copy();
        await out.datasync();
      } finally { await out.close(); }
      const { handle } = this; this.handle = null; await handle.close();
      await this.replace(temporary);
    } catch (error) {
      // Only space is lost; the rows stay where they are.
      this.compactMinBytes *= 2; this.onError(error);
      await fs.promises.rm(temporary, { force: true }).catch(() => {});
    }
    if (!this.handle) await this.load();
  }

  /**
   * Runs `use(entries, load)`: every index entry, and a way to read the rows of
   * some of them. An entry object stands for one version of a row, so callers
   * may remember things by it. Nothing is stored while `use` runs.
   */
  view(use) {
    return this.run(() => use([...this.index.values()], (wanted) => this.loadRows(wanted)));
  }

  async loadRows(wanted) {
    const rows = [];
    for (let start = 0; start < wanted.length; start += 32) {
      rows.push(...await Promise.all(wanted.slice(start, start + 32).map(async (entry) => {
        const buffer = Buffer.allocUnsafe(entry.length);
        const { bytesRead } = await this.handle.read(buffer, 0, entry.length, entry.at);
        if (bytesRead !== entry.length) throw new Error('History file is shorter than its index');
        return JSON.parse(buffer.toString('utf8'));
      })));
    }
    return rows;
  }

  /** The rows of the index entries `pick` returns, in that order. */
  read(pick) { return this.view((entries, load) => load(pick(entries))); }

  close() {
    this.busy += 1;
    this.tail = this.tail.then(async () => {
      clearTimeout(this.syncTimer); this.syncTimer = null;
      if (!this.handle) return;
      await this.sync().catch(this.onError);
      const { handle } = this; this.handle = null; await handle.close();
    }).catch(this.onError).finally(() => { this.busy -= 1; });
    return this.tail;
  }
}

module.exports = { HistoryRows, legacyFile, readLines, readLegacyRows, parseHead };
