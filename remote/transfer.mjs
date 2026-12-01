import {readFile,writeFile} from 'node:fs/promises';
import {stat} from 'node:fs/promises';

// Only opaque archives touch disk. The private migration capability comes from the environment.
const [action,id,file]=process.argv.slice(2);
const origin=process.env.PUBLIC_ORIGIN,key=process.env.CZ_MIGRATION_KEY;
if(!['freeze','thaw','export','import'].includes(action)||!/^[a-f0-9]{40}$/.test(id||'')||
   (['export','import'].includes(action)&&!file)||!key||key.length<32)
  throw Error('Usage: node remote/transfer.mjs freeze|thaw|export|import ROOM [FILE] with PUBLIC_ORIGIN and CZ_MIGRATION_KEY');
const url=new URL(origin);
if(url.protocol!=='https:'||url.origin!==origin)throw Error('An exact HTTPS origin is required');
const transfer=action==='export'||action==='import';
url.pathname='/api/rooms/'+id+'/admin/'+(transfer?'transfer':action);
let body;
if(action==='import'){
  if((await stat(file)).size>400000)throw Error('Archive too large');
  const archive=JSON.parse(await readFile(file,'utf8'));
  if(typeof archive.archive!=='string')throw Error('Invalid archive');
  body=JSON.stringify({archive:archive.archive});
}
const response=await fetch(url,{method:action==='export'?'GET':'POST',redirect:'error',signal:AbortSignal.timeout(15000),
  headers:{Authorization:'Bearer '+key,...(body?{'Content-Type':'application/json'}:{})},body});
if(!response.ok)throw Error('Migration request returned HTTP '+response.status);
const result=await response.json();
if(action==='export'){
  if(typeof result.archive!=='string'||result.archive.length>380000)throw Error('Invalid archive');
  await writeFile(file,JSON.stringify({archive:result.archive})+'\n',{mode:0o600,flag:'wx'});
}else if(action==='import'?result.restored!==true:result.frozen!==(action==='freeze')){
  throw Error('Missing migration acknowledgement');
}
console.log('Completed '+action);
