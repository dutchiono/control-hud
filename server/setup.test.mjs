import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'node:net';
import {spawnSync, spawn} from 'node:child_process';
import {lstat,mkdtemp,readFile,rm,symlink} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {once} from 'node:events';
import {canonicalOrigin,setup} from './setup.mjs';

test('requires a usable HTTPS origin and normalizes it',()=>{
  assert.equal(canonicalOrigin('https://Hud.EXAMPLE.org:443/'),'https://hud.example.org');
  assert.equal(canonicalOrigin('https://hud.example.org:9443/'),'https://hud.example.org:9443');
  const longHost=['a'.repeat(62),'b'.repeat(62),'c'.repeat(62),'example'].join('.');
  for(const bad of ['http://hud.example.org','https://user@hud.example.org','https://hud.example.org/route',
    'https://hud.example.org?','https://hud.example.org/#','https://localhost','https://127.0.0.1','https://127.0.0.2',
    'https://hud','https://[2001:db8::1]','https://hud.example.org:0','https://'+longHost]) {
    assert.throws(()=>canonicalOrigin(bad));
  }
});

test('CLI token is private, never printed, and works end to end with actual Node feed',async()=>{
  const scratch=await mkdtemp(join(tmpdir(),'test-control-hud-'));
  let child;
  try {
    const dir=join(scratch,'setup with spaces');
    const next=await setup({origin:'https://hud.example.org',dir:join(scratch,'second')});
    const token2=JSON.parse(await readFile(join(next.dir,'control-hud-phone.json'),'utf8')).feedToken;
    const reserve=createServer().listen(0,'127.0.0.1');
    await once(reserve,'listening'); const port=reserve.address().port;
    await new Promise((ok,reject)=>reserve.close(e=>e?reject(e):ok()));
    const cli=['server/setup.mjs','https://hud.example.org','--dir',dir,'--port',String(port)];
    const built=spawnSync(process.execPath,cli,{encoding:'utf8'});
    assert.equal(built.status,0,built.stderr);
    const phonePath=join(dir,'control-hud-phone.json'), envPath=join(dir,'feed.env'), tasksPath=join(dir,'tasks.json');
    const phone=JSON.parse(await readFile(phonePath,'utf8'));
    assert.equal(phone.feedOrigin,'https://hud.example.org');
    assert.equal(phone.version,1); assert.match(phone.feedToken,/^[a-f0-9]{64}$/); assert.notEqual(phone.feedToken,token2);
    assert(!built.stdout.includes(phone.feedToken)); assert(!built.stderr.includes(phone.feedToken));
    assert.equal((await lstat(dir)).mode&0o777,0o700);
    for(const path of [phonePath,envPath,tasksPath]) assert.equal((await lstat(path)).mode&0o777,0o600);
    const seed=await readFile(phonePath,'utf8');
    assert.equal(spawnSync(process.execPath,cli).status,1);
    assert.equal(await readFile(phonePath,'utf8'),seed);
    const linked=join(scratch,'existing-symlink');
    await symlink(dir,linked);
    await assert.rejects(setup({origin:'https://hud.example.org',dir:linked}),/already exists/);
    assert.equal(await readFile(phonePath,'utf8'),seed);

    const env={...process.env}; delete env.CONTROL_HUD_FEED_TOKEN; delete env.CONTROL_HUD_FEED_FILE;
    delete env.CONTROL_HUD_FEED_PORT; delete env.CONTROL_HUD_PROVIDER_FILE;
    child=spawn(process.execPath,['--env-file='+envPath,'server/feed.mjs'],{env,stdio:'ignore'});
    const url='http://127.0.0.1:'+port+'/control-feed/tasks.json';
    let response;
    for(let i=0;i<30;i++){
      try { response=await fetch(url); break; } catch { await new Promise(r=>setTimeout(r,50)); }
    }
    assert.equal(response?.status,401);
    assert.equal((await fetch(url,{headers:{authorization:'Bearer '+token2}})).status,401);
    response=await fetch(url,{headers:{authorization:'Bearer '+phone.feedToken}});
    assert.equal(response.status,200);
    assert.equal(response.headers.get('cache-control'),'no-store');
    const snapshot=await response.json();
    assert.equal(snapshot.version,1); assert.deepEqual(snapshot.tasks,[]);
    assert.equal((await fetch(url+'?x=1',{headers:{authorization:'Bearer '+phone.feedToken}})).status,404);
  } finally {
    if(child && child.exitCode===null){child.kill();await once(child,'exit');}
    await rm(scratch,{recursive:true,force:true});
  }
});
