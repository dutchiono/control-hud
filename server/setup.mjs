import { randomBytes } from 'node:crypto';
import { homedir } from 'node:os';
import { mkdir, realpath, writeFile } from 'node:fs/promises';
import { basename, dirname, isAbsolute, join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

export function canonicalOrigin(raw) {
  if (typeof raw !== 'string' || raw !== raw.trim() ||
      !/^https:\/\/[A-Za-z0-9.\-:\[\]]+\/?$/.test(raw)) {
    throw new Error('Provide a bare HTTPS origin, without a path, login, query or fragment.');
  }
  const url = new URL(raw);
  // The Android pairing file parser accepts a dotted ASCII host and a 180-character origin.
  const dottedHost = /^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;
  if (!dottedHost.test(url.hostname) || url.port === '0' || url.origin.length > 180 ||
      url.username || url.password || url.pathname !== '/' ||
      url.search || url.hash || url.hostname.endsWith('.') ||
      url.hostname === 'localhost' || url.hostname.endsWith('.localhost') ||
      url.hostname.startsWith('127.')) {
    throw new Error('Use a trusted dotted HTTPS hostname reachable from your phone, up to 180 characters, with a valid port.');
  }
  return url.origin;
}

export async function setup({origin, dir = join(homedir(), '.control-hud'), port = 8765}) {
  origin = canonicalOrigin(origin);
  if (!Number.isInteger(port) || port < 1024 || port > 65535) {
    throw new Error('The loopback port must be an integer from 1024 to 65535.');
  }
  if (!isAbsolute(dir) || /[\p{C}"\\]/u.test(dir)) {
    throw new Error('Use an absolute setup directory path with no quotes or control characters.');
  }
  const normalized = resolve(dir);
  const parent = await realpath(dirname(normalized));
  const target = join(parent, basename(normalized));
  if (/[\p{C}"\\]/u.test(target)) throw new Error('Unsupported setup directory path.');
  const file = join(target, 'tasks.json');
  const records = {version:1, generatedAt:new Date().toISOString(), tasks:[]};
  const token = randomBytes(32).toString('hex');
  const options = {flag:'wx', mode:0o600};
  try {
    await mkdir(target, {mode:0o700});
  } catch (e) {
    if (e?.code === 'EEXIST') throw new Error('Setup directory already exists; nothing was overwritten.');
    throw e;
  }
  await writeFile(join(target,'feed.env'), [
    'CONTROL_HUD_FEED_TOKEN=' + token,
    'CONTROL_HUD_FEED_FILE="' + file + '"',
    'CONTROL_HUD_FEED_PORT=' + port,
  ].join('\n')+'\n', options);
  await writeFile(file, JSON.stringify(records,null,2)+'\n', options);
  await writeFile(join(target,'control-hud-phone.json'),
    JSON.stringify({version:1,feedOrigin:origin,feedToken:token},null,2)+'\n', options);
  return {dir:target, origin, port};
}

async function main(args) {
  if (args.length === 1 && args[0] === '--help') {
    console.log('Usage: node server/setup.mjs https://hud.example.com [--dir /absolute/path] [--port 8765]');
    return;
  }
  if (!args.length) throw new Error('Missing origin. Run with --help for usage.');
  const [origin,...options] = args;
  const params = {origin};
  const seen = new Set();
  for (let i=0;i<options.length;i+=2) {
    const name=options[i],value=options[i+1];
    if (!value || seen.has(name)) throw new Error('Missing or duplicate option.');
    seen.add(name);
    if (name === '--dir') params.dir=value;
    else if (name === '--port' && /^[0-9]+$/.test(value)) params.port=Number(value);
    else throw new Error('Unknown option or invalid value. Run with --help.');
  }
  const result=await setup(params);
  console.log('Created private configuration in '+result.dir);
  console.log('Start with Node 22+: node --env-file=<private directory>/feed.env server/feed.mjs');
  console.log('Feed binds to 127.0.0.1:'+result.port+'; configure your trusted HTTPS proxy for '+result.origin);
  console.log('Import control-hud-phone.json on your phone over a private transfer. Never share it publicly.');
}
if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  await main(process.argv.slice(2)).catch(e=>{
    // Do not log error objects, file contents or environment values.
    const known = !e?.code && typeof e?.message==='string' && /^Provide|^Use|^The loopback|^Unsupported|^Setup directory|^Missing|^Unknown/.test(e.message);
    console.error(known ? e.message : 'Setup failed. Check the parent directory and use a new private directory; no existing files were replaced.');
    process.exitCode=1;
  });
}
