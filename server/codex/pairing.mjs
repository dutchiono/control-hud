import { createServer } from 'node:https';
import { createHash, randomBytes, timingSafeEqual } from 'node:crypto';
import { mkdir, readFile, readdir, realpath, rename, stat, writeFile } from 'node:fs/promises';
import { isAbsolute, join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { makeClient, readProfile, statusOutput, verifiedAccountEmail } from './bridge.mjs';

const legacySlots = ['slot1','slot2'];
const dynamicSlot = /^slot-[a-f0-9]{24}$/;
const labelFor = slot => ({slot1:'Slot 1',slot2:'Slot 2'})[slot] ?? 'Account';
export const deviceURL = 'https://auth.openai.com/codex/device';
const loginTTL = 300_000;
const requiredToken = value => typeof value === 'string' && /^[a-zA-Z0-9_~+/.=-]{32,256}$/.test(value);
const hash = value => createHash('sha256').update(value).digest();
const accountIdentity = row => verifiedAccountEmail(row)?.toLowerCase() ?? null;
const busy = () => ({state:'busy'});
const publicState = state => ({state});
export function createPairing({homes, registry, dotOwnerEmailSha256, maxSlots = 32,
    clientFactory = makeClient, now = Date.now, ttl = loginTTL, codexIdentity = accountIdentity}) {
  const profiles = new Map([...Object.entries(homes), ...Object.entries(registry?.homes ?? {})]);
  if (legacySlots.some(slot => !profiles.has(slot)) ||
    [...profiles.keys()].some(slot => !legacySlots.includes(slot) && !dynamicSlot.test(slot)) ||
    new Set(profiles.values()).size !== profiles.size ||
    !Number.isInteger(maxSlots) || maxSlots < 2 || maxSlots > 128 || profiles.size > maxSlots)
    throw new Error('Invalid slot directory configuration');
  if (dotOwnerEmailSha256 && !/^[a-f0-9]{64}$/i.test(dotOwnerEmailSha256)) throw new Error('Invalid linked Dot account hash');
  const dotHash = dotOwnerEmailSha256 ? Buffer.from(dotOwnerEmailSha256,'hex') : null;
  const isDot = accountEmail => Boolean(dotHash && accountEmail &&
    timingSafeEqual(dotHash, hash(accountEmail.toLowerCase())));
  const connectedState = row => {
    const accountEmail = verifiedAccountEmail(row);
    return {state:'connected', ...(accountEmail ? {accountEmail} : {}), ...(isDot(accountEmail) ? {dotSlot:true} : {})};
  };
  const ids = () => [...profiles.keys()];
  async function mapBounded(values, fn) {
    const out = [];
    for (let i=0; i<values.length; i+=4) out.push(...await Promise.all(values.slice(i,i+4).map(fn)));
    return out;
  }
  const active = new Map();
  const last = new Map();
  let operations = Promise.resolve();
  const queued = fn => {
    const result = operations.then(fn);
    operations = result.catch(() => {});
    return result;
  };
  async function withClient(slot, run) {
    const client = clientFactory(profiles.get(slot));
    try { await client.ready(); return await run(client); } finally { client.close(); }
  }
  async function state(slot, client) {
    const read = cl => cl.call('account/read',{refreshToken:false});
    return client ? read(client) : withClient(slot, read);
  }
  async function checkOtherSlots(slot, identity) {
    const states = await mapBounded(ids().filter(other => other !== slot), other =>
      state(other,active.get(other)?.client));
    if (states.some(row => codexIdentity(row) === identity)) return 'duplicate_account';
    if (states.some(row => row?.account !== null && !codexIdentity(row))) return 'unavailable';
    return 'connected';
  }
  async function revoke(client) {
    await client.call('account/logout');
    const after = await client.call('account/read',{refreshToken:false});
    if (after?.account !== null) throw new Error('Logout could not be verified');
  }
  function end(slot, attempt, outcome) {
    clearTimeout(attempt.timer);
    active.delete(slot);
    last.set(slot,outcome);
    attempt.client.close();
  }
  async function guardAndComplete(slot, attempt, message) {
    if (active.get(slot) !== attempt || message?.params?.loginId !== attempt.loginId) return;
    if (now() >= attempt.expiresAt) {
      try { await revoke(attempt.client); end(slot,attempt,'expired'); }
      catch { end(slot,attempt,'unavailable'); }
      return;
    }
    if (message?.params?.success !== true) { end(slot,attempt,'unavailable'); return; }
    try {
      const verified = codexIdentity(await state(slot,attempt.client));
      if (!verified) { await revoke(attempt.client); end(slot,attempt,'unavailable'); return; }
      const compared = await checkOtherSlots(slot,verified);
      if (compared !== 'connected') {
        await revoke(attempt.client);
        end(slot,attempt,compared);
        return;
      }
      end(slot,attempt,'connected');
    } catch {
      try { await revoke(attempt.client); } catch { /* meter read also checks identity */ }
      end(slot,attempt,'unavailable');
    }
  }
  function getStarted(attempt) {
    return { state:'awaiting_approval',verificationUrl:deviceURL,userCode:attempt.userCode,
      expiresAt:new Date(attempt.expiresAt).toISOString() };
  }
  async function revokeSlot(slot) {
    const attempt = active.get(slot);
    try {
      if (attempt) {
        try { await attempt.client.call('account/login/cancel',{loginId:attempt.loginId}); } catch {}
        await revoke(attempt.client);
        end(slot,attempt,'disconnected');
      } else await withClient(slot,revoke);
      last.delete(slot);
      return publicState('disconnected');
    } catch {
      if (attempt) end(slot,attempt,'unavailable');
      last.set(slot,'unavailable');
      return publicState('unavailable');
    }
  }
  let meterFlight;
  return {
    list() { return queued(() => ({slots:ids().map(slot => ({slot,label:labelFor(slot)}))})); },
    create() { return queued(async () => {
      if (!registry) return publicState('unavailable');
      if (profiles.size >= maxSlots) return publicState('capacity');
      const {slot,home} = await registry.create();
      if (!dynamicSlot.test(slot) || profiles.has(slot) || [...profiles.values()].includes(home))
        return publicState('unavailable');
      profiles.set(slot,home);
      return {slot,label:labelFor(slot)};
    }); },
    remove(slot) { return queued(async () => {
      if (!profiles.has(slot)) return publicState('not_found');
      if (!registry || !dynamicSlot.test(slot)) return publicState('unsupported');
      const outcome = await revokeSlot(slot);
      if (outcome.state !== 'disconnected') return outcome;
      await registry.retire(slot);
      profiles.delete(slot);
      last.delete(slot);
      return publicState('removed');
    }); },
    get(slot) { return queued(async () => {
      if (!profiles.has(slot)) return publicState('not_found');
      if (active.has(slot)) return getStarted(active.get(slot));
      if (['duplicate_account','expired','unavailable'].includes(last.get(slot))) return publicState(last.get(slot));
      try {
        const current = await state(slot);
        if (codexIdentity(current)) {
          const compared = await checkOtherSlots(slot,codexIdentity(current));
          return compared === 'connected' ? connectedState(current) : publicState(compared);
        }
        return publicState(current?.account === null ? 'disconnected' : 'unavailable');
      } catch { return publicState('unavailable'); }
    }); },
    login(slot) { return queued(async () => {
      if (!profiles.has(slot)) return publicState('not_found');
      if (active.has(slot)) return getStarted(active.get(slot));
      // Serialize device prompts too: the first account finishes before the other begins.
      if (active.size) return busy();
      const client = clientFactory(profiles.get(slot));
      const attempt = {client};
      client.onNotification(message => {
        if (message.method === 'account/login/completed')
          void queued(() => guardAndComplete(slot,attempt,message)).catch(() => {});
      });
      client.onClose(() => { void queued(() => {
        if (active.get(slot) === attempt) end(slot,attempt,'unavailable');
      }); });
      try {
        await client.ready();
        const current = await state(slot,client);
        if (codexIdentity(current)) {
          const compared = await checkOtherSlots(slot,codexIdentity(current));
          client.close();
          return compared === 'connected' ? connectedState(current) : publicState(compared);
        }
        if (current?.account !== null) { client.close(); return publicState('unavailable'); }
        const result = await client.call('account/login/start',{type:'chatgptDeviceCode'});
        if (result?.type !== 'chatgptDeviceCode' || result.verificationUrl !== deviceURL ||
          typeof result.loginId !== 'string' || !/^[A-Za-z0-9-]{1,128}$/.test(result.loginId) ||
          typeof result.userCode !== 'string' || !/^[A-Z0-9-]{4,20}$/.test(result.userCode)) {
          client.close(); return publicState('unavailable');
        }
        Object.assign(attempt,{ loginId:result.loginId,userCode:result.userCode,expiresAt:now()+ttl });
        active.set(slot,attempt);
        last.delete(slot);
        attempt.timer = setTimeout(() => void queued(async () => {
          if (active.get(slot) !== attempt) return;
          try {
            try { await client.call('account/login/cancel',{loginId:attempt.loginId}); } catch {}
            await revoke(client);
            end(slot,attempt,'expired');
          } catch { end(slot,attempt,'unavailable'); }
        }),ttl);
        attempt.timer.unref();
        return getStarted(attempt);
      } catch { client.close(); return publicState('unavailable'); }
    }); },
    revoke(slot) { return queued(() => profiles.has(slot) ? revokeSlot(slot) : publicState('not_found')); },
    meters() {
      if (meterFlight) return meterFlight;
      meterFlight = queued(async () => {
        const eligible = ids().filter(slot => !active.has(slot) && !['duplicate_account','expired','unavailable'].includes(last.get(slot)));
        const read = (await mapBounded(eligible, slot => readProfile(
          {label:labelFor(slot),home:profiles.get(slot),slot},{clientFactory,now}))).filter(Boolean);
        const counts = new Map();
        for (const row of read) counts.set(row.identity,(counts.get(row.identity) ?? 0)+1);
        const out = statusOutput(read.filter(row => counts.get(row.identity) === 1),now(),
          {includeAccountEmail:true,includeSlot:true});
        for (const row of out.codex.accounts) if (isDot(row.accountEmail)) row.dotSlot = true;
        return out;
      }).finally(() => { meterFlight = undefined; });
      return meterFlight;
    },
  };
}

export function createPairingHandler({pairing, origin, pairingToken, statusToken, now = Date.now}) {
  const url = new URL(origin);
  if (url.protocol !== 'https:' || url.origin !== origin || url.username || url.password ||
      !requiredToken(pairingToken) || !requiredToken(statusToken) || pairingToken === statusToken)
    throw new Error('Set a canonical HTTPS origin and two distinct high-entropy tokens');
  const matches = (token,candidate) => typeof candidate === 'string' && candidate.length <= 270 &&
    candidate.startsWith('Bearer ') && timingSafeEqual(hash(token),hash(candidate.slice(7)));
  const mutations = [];
  function permitMutation() {
    while (mutations.length && now() - mutations[0] >= 60_000) mutations.shift();
    if (mutations.length >= 20) return false;
    mutations.push(now());
    return true;
  }
  const responseCode = state =>
    ({busy:409,capacity:409,unavailable:503,not_found:404,unsupported:409})[state] ?? 200;
  return async (req,res) => {
    const send = (status,value) => {
      res.writeHead(status,{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store',
        'X-Content-Type-Options':'nosniff','Referrer-Policy':'no-referrer'});
      res.end(JSON.stringify(value));
    };
    try {
      if (req.headers.host !== url.host || (req.headers.origin && req.headers.origin !== origin))
        return send(403,{error:'Forbidden'});
      const meter = req.url === '/v1/codex/meters';
      const collection = req.url === '/v1/codex/slots';
      const route = /^\/v1\/codex\/slots\/(slot1|slot2|slot-[a-f0-9]{24})(\/(?:login|registration))?$/.exec(req.url);
      if (!meter && !route && !collection) return send(404,{error:'Not found'});
      if (!matches(meter ? statusToken : pairingToken,req.headers.authorization))
        return send(401,{error:'Unauthorized'});
      if (req.headers['transfer-encoding'] || Number(req.headers['content-length'] || 0) !== 0)
        return send(400,{error:'Request body not allowed'});
      if (['POST','DELETE'].includes(req.method) && !permitMutation()) return send(429,{state:'rate_limited'});
      if (meter && req.method === 'GET') return send(200,await pairing.meters());
      if (collection && req.method === 'GET') return send(200,await pairing.list());
      if (collection && req.method === 'POST') {
        const result = await pairing.create();
        return send(result.slot ? 201 : responseCode(result.state),result);
      }
      if (route && req.method === 'POST' && route[2] === '/login') {
        const result = await pairing.login(route[1]);
        return send(responseCode(result.state),result);
      }
      if (route && !route[2] && req.method === 'GET') {
        const result = await pairing.get(route[1]);
        return send(responseCode(result.state),result);
      }
      if (route && req.method === 'DELETE' && (!route[2] || route[2] === '/registration')) {
        const result = route[2] ? await pairing.remove(route[1]) : await pairing.revoke(route[1]);
        return send(responseCode(result.state),result);
      }
      return send(405,{error:'Method not allowed'});
    } catch { return send(503,{error:'Codex status unavailable'}); }
  };
}

async function protectedHome(path) {
  if (!path || !isAbsolute(path)) throw new Error('Profile directories must be absolute');
  await mkdir(path,{mode:0o700,recursive:true});
  const real = await realpath(path);
  const details = await stat(real);
  if (!details.isDirectory() || (details.mode & 0o077) !== 0 ||
      (process.getuid && process.getuid() !== details.uid)) throw new Error('Profile directories must belong to the service user and be private');
  return real;
}

export async function openSlotRegistry(path) {
  const root = await protectedHome(path);
  function memberPath(slot) {
    if (!dynamicSlot.test(slot)) throw new Error('Invalid slot name');
    return join(root,slot);
  }
  const homes = {};
  for (const entry of await readdir(root,{withFileTypes:true})) {
    if (!dynamicSlot.test(entry.name)) continue;
    const expected = memberPath(entry.name);
    if (!entry.isDirectory() || await realpath(expected) !== expected) throw new Error('Invalid dynamic profile');
    homes[entry.name] = await protectedHome(expected);
  }
  return {
    root, homes,
    async create() {
      const slot = 'slot-' + randomBytes(12).toString('hex');
      const path = memberPath(slot);
      const staging = join(root,'.pending-'+slot);
      await mkdir(staging,{mode:0o700});
      await writeFile(join(staging,'config.toml'),'cli_auth_credentials_store = "file"\n',{flag:'wx',mode:0o600});
      await rename(staging,path);
      return {slot,home:path};
    },
    async retire(slot) {
      const path = memberPath(slot);
      if (await realpath(path) !== path) throw new Error('Invalid dynamic profile');
      await rename(path,join(root,'.retired-'+slot));
    },
  };
}

async function main() {
  const env = process.env;
  const origin = env.CONTROL_HUD_CODEX_ORIGIN;
  const pairedHost = new URL(origin);
  const homes = {slot1:await protectedHome(env.CONTROL_HUD_CODEX_SLOT1_HOME),
    slot2:await protectedHome(env.CONTROL_HUD_CODEX_SLOT2_HOME)};
  const registry = env.CONTROL_HUD_CODEX_DYNAMIC_ROOT ? await openSlotRegistry(env.CONTROL_HUD_CODEX_DYNAMIC_ROOT) : undefined;
  if (registry && (Object.values(homes).some(home => home === registry.root || registry.root.startsWith(home+'/') ||
      home.startsWith(registry.root+'/')))) throw new Error('Legacy and dynamic profile directories must be disjoint');
  const handler = createPairingHandler({pairing:createPairing({homes,registry,
    maxSlots:env.CONTROL_HUD_CODEX_MAX_SLOTS ? Number(env.CONTROL_HUD_CODEX_MAX_SLOTS) : 32,
    dotOwnerEmailSha256:undefined}),origin,
    pairingToken:env.CONTROL_HUD_CODEX_PAIRING_TOKEN,statusToken:env.CONTROL_HUD_CODEX_STATUS_TOKEN});
  const server = createServer({cert:await readFile(env.CONTROL_HUD_CODEX_TLS_CERT),key:await readFile(env.CONTROL_HUD_CODEX_TLS_KEY),
    minVersion:'TLSv1.2',requestTimeout:15_000,headersTimeout:10_000,maxHeaderSize:4096},handler);
  server.maxConnections = 32;
  server.listen(Number(pairedHost.port || 443),env.CONTROL_HUD_CODEX_BIND || '127.0.0.1');
  server.on('error', () => { console.error('Codex pairing service could not listen'); process.exitCode = 1; });
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href)
  main().catch(() => { console.error('Codex pairing service configuration unavailable'); process.exitCode = 1; });
