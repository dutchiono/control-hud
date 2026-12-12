import assert from 'node:assert/strict';
import test from 'node:test';
import { createHash } from 'node:crypto';
import { mkdir,mkdtemp,rm,stat,readFile,symlink } from 'node:fs/promises';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { createPairing, createPairingHandler, deviceURL, openSlotRegistry } from './pairing.mjs';

const now = Date.parse('2026-12-12T18:00:00Z');
const token = 'test-only-pairing-token-placeholder-00001';
const readToken = 'test-only-meter-token-placeholder-000002';
function fixture(options = {}) {
  const profiles = {a:null,b:null}, connections = new Map(), calls = [];
  const pairing = createPairing({homes:{slot1:'a',slot2:'b'},now:()=>now,...options,clientFactory(home) {
    let notify, onClose;
    const client = {
      ready:async()=>{},
      onNotification(fn){notify=fn;},
      onClose(fn){onClose=fn;},
      close(){onClose?.();},
      complete(email) {
        profiles[home] = email;
        notify({method:'account/login/completed',params:{loginId:'login-'+home,success:true}});
      },
      async call(method,params) {
        calls.push({home,method,params});
        if(method==='account/read') return {account:profiles[home] ? {type:'chatgpt',email:profiles[home]} : null};
        if(method==='account/logout') { profiles[home]=null; return {}; }
        if(method==='account/login/cancel') return {};
        if(method==='account/login/start') {
          connections.set(home,client);
          return {type:'chatgptDeviceCode',loginId:'login-'+home,userCode:'MOCK-1234',verificationUrl:deviceURL};
        }
        if(method==='account/rateLimits/read') return {rateLimits:{limitId:'codex',primary:{
          usedPercent:25,windowDurationMins:300,resetsAt:Math.floor(now/1000)+10000,
        }}};
        assert.fail('unexpected RPC');
      }
    };
    return client;
  }});
  return {pairing,profiles,connections,calls};
}
const origin='https://miono.invalid:8443';
const serve = pairing => {
  const handler=createPairingHandler({pairing,origin,pairingToken:token,statusToken:readToken});
  return async (method,url,auth,extra={}) => {
    let status, body, headers;
    await handler({method,url,headers:{host:'miono.invalid:8443',authorization:'Bearer '+auth,...extra}},{
      writeHead(s,h){status=s;headers=h;},end(value){body=JSON.parse(value);}
    });
    return {status,body,headers};
  };
};
test('device login, separate credential scopes and fresh two-account bars',async()=>{
  const f=fixture(), http=serve(f.pairing);
  const on='/v1/codex/slots/slot1', two='/v1/codex/slots/slot2';
  assert.equal((await http('POST',on+'/login',readToken)).status,401);
  assert.equal((await http('POST',on+'/login',token,{host:'wrong.invalid'})).status,403);
  assert.equal((await http('POST',on+'/login',token,{origin:'https://wrong.invalid'})).status,403);
  const started=await http('POST',on+'/login',token);
  assert.deepEqual(started.body,{state:'awaiting_approval',verificationUrl:deviceURL,userCode:'MOCK-1234',expiresAt:new Date(now+300000).toISOString()});
  assert.equal(started.headers['Cache-Control'],'no-store');
  assert.equal((await http('POST',two+'/login',token)).status,409);
  f.connections.get('a').complete('First.User+slot@example.invalid');
  assert.deepEqual((await http('GET',on,token)).body,{state:'connected',accountEmail:'First.User+slot@example.invalid'});
  await http('POST',two+'/login',token);
  f.connections.get('b').complete('b@example.invalid');
  assert.deepEqual((await http('GET',two,token)).body,{state:'connected',accountEmail:'b@example.invalid'});
  assert.equal((await http('GET','/v1/codex/meters',token)).status,401);
  const meter=await http('GET','/v1/codex/meters',readToken);
  assert.deepEqual(meter.body.codex.accounts.map(x=>[x.slot,x.remainingPercent]),[['slot1',75],['slot2',75]]);
  for (const row of meter.body.codex.accounts) {
    assert.deepEqual(row.windows,[{durationMinutes:300,remainingPercent:75,resetsAt:row.resetsAt}]);
  }
  assert.deepEqual(meter.body.codex.accounts.map(x=>x.accountEmail),['First.User+slot@example.invalid','b@example.invalid']);
  assert.doesNotMatch(JSON.stringify(meter.body), /MOCK|login-a/);
  assert.deepEqual((await http('GET','/v1/codex/meters','wrong-token')).body,{error:'Unauthorized'});
  assert.deepEqual((await http('GET',on,readToken)).body,{error:'Unauthorized'});
  assert.deepEqual(f.calls.find(c=>c.method==='account/login/start').params,{type:'chatgptDeviceCode'});
  assert.deepEqual((await http('DELETE',on,token)).body,{state:'disconnected'});
  assert.deepEqual((await http('GET','/v1/codex/meters',readToken)).body.codex.accounts.map(x=>x.slot),['slot2']);
});
test('second slot duplicates a verified identity; invokes official revoke and omits meter',async()=>{
  const f=fixture();
  f.profiles.a='person@example.invalid';
  await f.pairing.login('slot2');
  f.connections.get('b').complete('PERSON@example.invalid');
  assert.deepEqual(await f.pairing.get('slot2'),{state:'duplicate_account'});
  assert.equal(f.profiles.b,null);
  assert.ok(f.calls.some(call=>call.home==='b'&&call.method==='account/logout'));
  assert.deepEqual((await f.pairing.meters()).codex.accounts.map(x=>x.slot),['slot1']);
});
test('disconnect while pairing cancels by login ID and verifies logout before clearing',async()=>{
  const f=fixture();
  await f.pairing.login('slot1');
  assert.deepEqual(await f.pairing.revoke('slot1'),{state:'disconnected'});
  assert.deepEqual(f.calls.filter(c=>c.method.startsWith('account/login/cancel')),[
    {method:'account/login/cancel',home:'a',params:{loginId:'login-a'}}]);
  assert.equal((await f.pairing.meters()).codex.accounts.length,0);
});

test('authenticated dynamic slots handle three accounts, reject a duplicate, and preserve legacy slots', async () => {
  let cnt=0;
  const retired=[];
  const registry={homes:{},async create() {
    const n=String(++cnt).padStart(24,'0');
    return {slot:'slot-'+n,home:'dynamic'+cnt};
  },async retire(id) { retired.push(id); }};
  const own='Main+profile@example.invalid';
  const dotOwnerEmailSha256=createHash('sha256').update(own.toLowerCase()).digest('hex');
  const f=fixture({registry,dotOwnerEmailSha256}), http=serve(f.pairing), base='/v1/codex/slots';
  f.profiles.a=own;
  f.profiles.b='second@example.invalid';
  assert.equal((await http('POST',base,readToken)).status,401);
  assert.equal((await http('GET',base,readToken)).status,401);
  const create=await http('POST',base,token);
  assert.equal(create.status,201);
  const slot=create.body.slot;
  assert.match(slot,/^slot-[a-f0-9]{24}$/);
  assert.equal((await http('POST',base+'/'+slot+'/login',token)).status,200);
  f.connections.get('dynamic1').complete('third@example.invalid');
  assert.equal((await http('GET',base+'/'+slot,token)).body.accountEmail,'third@example.invalid');
  const dupe=(await http('POST',base,token)).body.slot;
  await http('POST',base+'/'+dupe+'/login',token);
  f.connections.get('dynamic2').complete('THIRD@example.invalid');
  assert.equal((await http('GET',base+'/'+dupe,token)).body.state,'duplicate_account');
  assert.equal(f.profiles.dynamic2,null);
  const meters=await http('GET','/v1/codex/meters',readToken);
  assert.deepEqual(new Set(meters.body.codex.accounts.map(x=>x.slot)),new Set(['slot1','slot2',slot]));
  assert.deepEqual(meters.body.codex.accounts.filter(x=>x.dotSlot).map(x=>x.slot),['slot1']);
  assert.doesNotMatch(JSON.stringify(meters.body), new RegExp(dotOwnerEmailSha256+'|dynamic1|MOCK'));
  assert.equal((await http('GET',base+'/slot1',token)).body.dotSlot,true);
  assert.equal((await http('GET',base,token)).body.slots.length,4);
  assert.doesNotMatch(JSON.stringify((await http('GET',base,token)).body), /example|dynamic1|MOCK/);
  assert.equal((await http('DELETE',base+'/slot1/registration',token)).status,409);
  assert.equal((await http('DELETE',base+'/'+slot+'/registration',token)).body.state,'removed');
  assert.deepEqual(retired,[slot]);
  assert.equal((await http('GET',base+'/'+slot,token)).status,404);
  assert.equal((await http('GET',base+'/../slot1',token)).status,404);
});
test('private registry persists through a reopen and rejects links and traversal', async () => {
  const temp=await mkdtemp(join(tmpdir(),'miono-registry-'));
  try {
    const root=join(temp,'approved');
    const registry=await openSlotRegistry(root);
    const one=await registry.create();
    const reopened=await openSlotRegistry(root);
    assert.equal(reopened.homes[one.slot],one.home);
    assert.equal((await stat(one.home)).mode & 0o777,0o700);
    assert.equal((await stat(join(one.home,'config.toml'))).mode & 0o777,0o600);
    assert.match(await readFile(join(one.home,'config.toml'),'utf8'), /"file"/);
    await assert.rejects(reopened.retire('../not-a-slot'));
    await reopened.retire(one.slot);
    assert.deepEqual((await openSlotRegistry(root)).homes,{});
    const elsewhere=join(temp,'elsewhere');
    await mkdir(elsewhere,{mode:0o700});
    await symlink(elsewhere,join(root,'slot-'+'f'.repeat(24)));
    await assert.rejects(openSlotRegistry(root),/Invalid dynamic profile/);
  } finally { await rm(temp,{recursive:true,force:true}); }
});
test('HTTP caps accepted mutations', async () => {
  const http=serve(fixture().pairing);
  for(let i=0;i<20;i++) assert.equal((await http('POST','/v1/codex/slots',token)).status,503);
  assert.equal((await http('POST','/v1/codex/slots',token)).status,429);
});
