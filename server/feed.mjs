import { createServer } from 'node:http';
import { createHash, timingSafeEqual } from 'node:crypto';
import { open } from 'node:fs/promises';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const digest = value => createHash('sha256').update(value).digest();
export function feedHandler({token,file}){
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
      send(200,JSON.stringify(parsed));
    } catch {send(503,'{}');}
    finally {if(fd)await fd.close();}
  };
}
if(process.argv[1]&&import.meta.url===pathToFileURL(resolve(process.argv[1])).href){
  const port=Number(process.env.CONTROL_HUD_FEED_PORT||8765);
  if (!Number.isInteger(port)||port<1024||port>65535) throw new Error('Choose an unprivileged port.');
  createServer(feedHandler({token:process.env.CONTROL_HUD_FEED_TOKEN,file:process.env.CONTROL_HUD_FEED_FILE})).listen(port,'127.0.0.1');
}
