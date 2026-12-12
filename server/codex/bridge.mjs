import { spawn } from 'node:child_process';
import { createInterface } from 'node:readline';
import { realpath, readFile } from 'node:fs/promises';
import { isAbsolute, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const unknown = () => new Error('Codex operation unavailable');
const validAlias = value => /^[a-zA-Z0-9][a-zA-Z0-9 _.-]{0,39}$/.test(value);
const requiredEnv = value => /^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}$/.test(value);
const MAX_AGE = 5 * 60_000;
const profileEnv = home => {
  // Prevent inherited bearer/key credentials or endpoint overrides from selecting another account.
  const inherited = /^(PATH|PATHEXT|SystemRoot|WINDIR|TEMP|TMP|TMPDIR|LANG|LC_[A-Z_]+)$/i;
  const env = Object.fromEntries(Object.entries(process.env).filter(([key]) => inherited.test(key)));
  env.HOME = home;
  env.USERPROFILE = home;
  return { ...env, CODEX_HOME: home };
};

export function makeClient(home, { executable = 'codex', timeout = 10_000 } = {}) {
  const child = spawn(executable, ['app-server', '--listen', 'stdio://'], {
    env: profileEnv(home), stdio: ['pipe', 'pipe', 'ignore'],
  });
  const pending = new Map();
  const notifications = new Set();
  const closures = new Set();
  let nextId = 1;
  let closed = false;
  function stop() {
    if (closed) return;
    closed = true;
    for (const p of pending.values()) { clearTimeout(p.timer); p.reject(unknown()); }
    pending.clear();
    for (const listener of closures) listener();
    child.kill();
  }
  child.on('error', stop);
  child.on('exit', stop);
  child.stdin.on('error', stop);
  const lines = createInterface({ input: child.stdout });
  lines.on('line', line => {
    let msg;
    try { msg = JSON.parse(line); } catch { return; }
    if (!msg) return;
    if (msg.id === undefined && typeof msg.method === 'string') {
      for (const listener of notifications) listener(msg);
      return;
    }
    if (!pending.has(msg.id)) return;
    const p = pending.get(msg.id);
    pending.delete(msg.id);
    clearTimeout(p.timer);
    if (msg.error || !('result' in msg)) p.reject(unknown());
    else p.resolve(msg.result);
  });
  const send = body => child.stdin.write(JSON.stringify(body) + '\n');
  return {
    async ready() {
      await this.call('initialize', {
        clientInfo: { name: 'miono_status_bridge', title: 'Miono Status Bridge', version: '0.1.0' },
      });
      send({ method: 'initialized', params: {} });
    },
    call(method, params = {}) {
      if (closed) return Promise.reject(unknown());
      const id = nextId++;
      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => stop(), timeout);
        pending.set(id, { resolve, reject, timer });
        send({ id, method, params });
      });
    },
    onNotification(listener) { notifications.add(listener); },
    onClose(listener) { closures.add(listener); },
    close: stop,
  };
}

export function readMeters(result, observedAt, { requireComplete = false } = {}) {
  // Use the exact Codex bucket only, not API spend, alternate named products or custom gateways.
  const bucket = result?.rateLimitsByLimitId?.codex ??
    (result?.rateLimits?.limitId === 'codex' ? result.rateLimits : null);
  if (result?.ordinaryUsageAllowed === false || !bucket) return [];
  const windows = new Map();
  const duplicated = new Set();
  for (const meter of [bucket.primary, bucket.secondary]) {
    if (!meter) continue;
    const { usedPercent, windowDurationMins, resetsAt } = meter;
    const cutoff = Number.isSafeInteger(resetsAt) && resetsAt < 8_640_000_000_000 ? resetsAt * 1000 : 0;
    if (!Number.isFinite(usedPercent) || usedPercent < 0 || !Number.isSafeInteger(windowDurationMins) ||
        windowDurationMins <= 0 || cutoff <= observedAt) {
      if (requireComplete) return [];
      continue;
    }
    if (windows.has(windowDurationMins) || duplicated.has(windowDurationMins)) {
      if (requireComplete) return [];
      windows.delete(windowDurationMins);
      duplicated.add(windowDurationMins);
      continue;
    }
    windows.set(windowDurationMins, { period: windowDurationMins, remainingPercent: Math.floor(Math.max(0, 100 - usedPercent)),
      resetsAt: new Date(cutoff).toISOString() });
  }
  return [...windows.values()].sort((a, b) => a.period - b.period);
}
const preferred = meters => [...meters].sort((a,b) => a.remainingPercent - b.remainingPercent || a.period - b.period)[0];
function duration(minutes) {
  if (minutes % 1440 === 0) return `${minutes / 1440} day${minutes === 1440 ? '' : 's'}`;
  if (minutes % 60 === 0) return `${minutes / 60} hour${minutes === 60 ? '' : 's'}`;
  return `${minutes} minute${minutes === 1 ? '' : 's'}`;
}

// Account/read provides email, not an account username. Use a conservative ASCII
// address subset for display; omit invalid values rather than printing them.
export function verifiedAccountEmail(response) {
  const raw = response?.account?.email;
  if (response?.account?.type !== 'chatgpt' || typeof raw !== 'string' || raw.length > 254 ||
      raw !== raw.trim()) return null;
  const parts = raw.split('@');
  if (parts.length !== 2) return null;
  const [mailbox,domain] = parts;
  if (!mailbox || mailbox.length > 64 ||
      !/^[a-zA-Z0-9!#$%&'*+\/=?^_`{|}~.-]+$/.test(mailbox) ||
      mailbox.startsWith('.') || mailbox.endsWith('.') || mailbox.includes('..')) return null;
  const labels = domain.split('.');
  if (labels.length < 2 || labels.some(label =>
      !/^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$/.test(label))) return null;
  return raw;
}

export async function readProfile(profile, { clientFactory = makeClient, now = Date.now } = {}) {
  const client = clientFactory(profile.home);
  try {
    await client.ready();
    const state = await client.call('account/read', { refreshToken: false });
    const accountEmail = verifiedAccountEmail(state);
    if (!accountEmail) return null;
    const identity = accountEmail.toLowerCase();
    const result = await client.call('account/rateLimits/read');
    const observedAt = now();
    const meters = readMeters(result, observedAt);
    return meters.length ? { profile, identity, accountEmail, observedAt, meters,
      complete: readMeters(result, observedAt, { requireComplete:true }).length === meters.length } : null;
  } catch {
    return null;
  } finally { client.close(); }
}

export function selectProfiles(readings, now, { requireComparable = true } = {}) {
  const fresh = readings.filter(r => r && r.observedAt <= now && now - r.observedAt <= MAX_AGE)
    .flatMap(r => {
      const meters = r.meters.filter(m => Date.parse(m.resetsAt) > now);
      return meters.length && (!requireComparable || (r.complete !== false && meters.length === r.meters.length))
        ? [{ ...r, meters }] : [];
    });
  const distinct = fresh.filter((r,i) => !fresh.slice(0,i).some(x => x.identity === r.identity));
  // Match window cadence, not time-to-reset; these windows can have different start times.
  if (requireComparable && distinct.length > 1 && distinct.some(r => r.meters.map(m => m.period).join(',') !==
      distinct[0].meters.map(m => m.period).join(','))) return [];
  return distinct.sort((a,b) => preferred(b.meters).remainingPercent - preferred(a.meters).remainingPercent
    || a.profile.label.localeCompare(b.profile.label));
}

export function statusOutput(readings, now, { includeAccountEmail = false, includeSlot = false } = {}) {
  const rows = selectProfiles(readings, now, { requireComparable:false });
  return { codex: { observedAt: new Date(rows.length ? Math.min(...rows.map(x => x.observedAt)) : now).toISOString(),
    accounts: rows.map(row => {
      const { remainingPercent, period, resetsAt } = preferred(row.meters);
      const windows = row.meters
        .filter(meter => meter.period === 300 || meter.period === 10080)
        .map(({ period, remainingPercent, resetsAt }) => ({ durationMinutes: period, remainingPercent, resetsAt }));
      return { label: row.profile.label, remainingPercent, window: duration(period), resetsAt, windows,
        ...(includeAccountEmail && row.accountEmail ? { accountEmail:row.accountEmail } : {}),
        ...(includeSlot && row.profile.slot ? { slot:row.profile.slot } : {}) };
    }) } };
}

