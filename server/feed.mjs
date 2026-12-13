import { createServer } from 'node:http';
import { createHash, timingSafeEqual } from 'node:crypto';
import { open } from 'node:fs/promises';
import { constants } from 'node:fs';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const digest = value => createHash('sha256').update(value).digest();
const providerIds = new Set(['claude','grok','hermes']);
const providerStates = new Set(['available','degraded','unavailable']);
const safeText = (s,len) => typeof s==='string' && s.length>0 && s.length<=len && !/[\p{C}\u2028\u2029]/u.test(s) ? s : undefined;
const iso = s => typeof s==='string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(s) && Number.isFinite(Date.parse(s)) ? s : undefined;
async function providersFrom(file){
  let fd;
  try{
    // Reject incompatible file types after opening without waiting on them.
    fd=await open(file,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK);
    if(!(await fd.stat()).isFile())return null;
    const b=Buffer.alloc(8193);
    const {bytesRead}=await fd.read(b,0,b.length,0);
    if(bytesRead>8192)return null;
    const raw=JSON.parse(b.subarray(0,bytesRead).toString('utf8'));
    const input=Array.isArray(raw)?raw:raw?.providers;
    if(!Array.isArray(input)||input.length>3)return null;
    const seen=new Set(),out=[];
    for(const row of input){
      if(!row||!providerIds.has(row.id)||seen.has(row.id)||!providerStates.has(row.state))continue;
      const observedAt=iso(row.observedAt);
      if(!observedAt||Date.parse(observedAt)>Date.now()+300000)continue;
      seen.add(row.id);
      const metrics=Array.isArray(row.metrics)?row.metrics.slice(0,5).flatMap(m=>{
        const label=safeText(m?.label,44),value=safeText(m?.value,72);
        return label&&value?[{label,value}]:[];
      }):undefined;
      const meters=Array.isArray(row.meters)?row.meters.slice(0,4).flatMap(m=>{
        const label=safeText(m?.label,44),amount=m?.remainingPercent;
        return label&&Number.isInteger(amount)&&amount>=0&&amount<=100?[{label,remainingPercent:amount,resetAt:iso(m.resetAt)}]:[];
      }):undefined;
      out.push({id:row.id,state:row.state,observedAt,label:safeText(row.label,40),source:safeText(row.source,50),note:safeText(row.note,170),metrics,meters});
    }
    return out;
  }catch{return null;}
  finally{if(fd)await fd.close();}
}
export function feedHandler({token,file,providerFile}){
  if (!/^[a-f0-9]{64}$/.test(token ?? '') || !file) throw new Error('Set a 64-hex read token and a private snapshot-file path.');
  const expected = digest('Bearer '+token);
  return async (req,res)=>{
    const send=(status,body)=>{res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});res.end(body);};
    if (req.method!=='GET'||req.url!=='/control-feed/tasks.json'){send(404,'{}');return;}
    if (!timingSafeEqual(expected,digest(req.headers.authorization ?? ''))){send(401,'{}');return;}
    let fd;
    try {
      fd=await open(file,'r');
      if (!(await fd.stat()).isFile()) throw new Error('Unusable feed');
      const data=Buffer.alloc(32769);
      const {bytesRead}=await fd.read(data,0,data.length,0);
      if(bytesRead>32768)throw new Error('Large feed');
      const text=data.subarray(0,bytesRead).toString('utf8'), parsed=JSON.parse(text);
      if(parsed?.version!==1||!Array.isArray(parsed.tasks)||!Number.isFinite(Date.parse(parsed.generatedAt))) throw new Error('Invalid feed');
      if(providerFile){
        const providers=await providersFrom(providerFile);
        // A failed provider report must not invalidate site/host/task data or revive old providers.
        delete parsed.providers;
        if(providers!==null)parsed.providers=providers;
      }
      const body=JSON.stringify(parsed);
      if(Buffer.byteLength(body)>32768){delete parsed.providers;send(200,JSON.stringify(parsed));}
      else send(200,body);
    } catch {send(503,'{}');}
    finally {if(fd)await fd.close();}
  };
}
if(process.argv[1]&&import.meta.url===pathToFileURL(resolve(process.argv[1])).href){
  const port=Number(process.env.CONTROL_HUD_FEED_PORT||8765);
  if (!Number.isInteger(port)||port<1024||port>65535) throw new Error('Choose an unprivileged port.');
  createServer(feedHandler({token:process.env.CONTROL_HUD_FEED_TOKEN,file:process.env.CONTROL_HUD_FEED_FILE,providerFile:process.env.CONTROL_HUD_PROVIDER_FILE})).listen(port,'127.0.0.1');
}
