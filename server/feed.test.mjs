import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { mkdtemp, writeFile, rm } from 'node:fs/promises';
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
