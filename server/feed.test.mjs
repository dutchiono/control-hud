import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { mkdtemp, mkdir, writeFile, rm } from 'node:fs/promises';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { feedHandler } from './feed.mjs';
test('feed is private, path-exact and validates blank snapshots',async ()=>{
 const tmp=await mkdtemp(join(tmpdir(),'control-hud-feed-')),file=join(tmp,'snapshot.json'),token='a'.repeat(64);
 const srv=createServer(feedHandler({token,file}));
 try{
  await writeFile(file,JSON.stringify({version:1,generatedAt:new Date().toISOString(),tasks:[]}));
  await new Promise(done=>srv.listen(0,'127.0.0.1',done));
  const base='http://127.0.0.1:'+srv.address().port+'/control-feed/tasks.json';
  assert.equal((await fetch(base)).status,401);
  assert.equal((await fetch(base+'?token='+token)).status,404);
  const authorized={headers:{authorization:'Bearer '+token}};
  const good=await fetch(base,authorized);
  assert.equal(good.status,200);assert.deepEqual((await good.json()).tasks,[]);
  assert.equal(good.headers.get('cache-control'),'no-store');
  await writeFile(file,'x'.repeat(32769));
  assert.equal((await fetch(base,authorized)).status,503);
 }finally{srv.close();await rm(tmp,{recursive:true,force:true});}
});

test('separate provider data is private, bounded, and does not refresh work',async ()=>{
 const tmp=await mkdtemp(join(tmpdir(),'control-hud-providers-')), file=join(tmp,'snapshot.json'), providerFile=join(tmp,'providers.json'), token='b'.repeat(64);
 const srv=createServer(feedHandler({token,file,providerFile}));
 const old='2026-01-01T00:00:00Z', now=new Date().toISOString();
 try{
  await writeFile(file,JSON.stringify({version:1,generatedAt:old,tasks:[],providers:[{id:'grok',label:'Old entry'}]}));
  await writeFile(providerFile,JSON.stringify({providers:[{id:'claude',state:'available',observedAt:now,source:'Claude Code status line',secretShouldNotLeak:'no',meters:[{label:'5-hour',remainingPercent:33},{label:'Fake',remainingPercent:103}]}]}));
  await new Promise(done=>srv.listen(0,'127.0.0.1',done));
  const base='http://127.0.0.1:'+srv.address().port+'/control-feed/tasks.json';
  const headers={authorization:'Bearer '+token};
  assert.equal((await fetch(base)).status,401);
  const ok=await(await fetch(base,{headers})).json();
  assert.equal(ok.generatedAt,old);
  assert.equal(ok.providers[0].id,'claude');
  assert.equal(ok.providers[0].meters.length,1);
  assert.equal(ok.providers[0].secretShouldNotLeak,undefined);
  await writeFile(providerFile,'x'.repeat(8193));
  const bad=await(await fetch(base,{headers})).json();
  assert.equal(bad.providers,undefined);
  assert.deepEqual(bad.tasks,[]);
  await rm(providerFile);
  await mkdir(providerFile, {mode:0o700});
  const wrongType=await fetch(base,{headers,signal:AbortSignal.timeout(2000)});
  assert.equal(wrongType.status,200);
  assert.deepEqual(await wrongType.json(),{version:1,generatedAt:old,tasks:[]});
 }finally{srv.close();await rm(tmp,{recursive:true,force:true});}
});
