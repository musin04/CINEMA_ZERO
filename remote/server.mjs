import http from 'node:http';
import {readFile,writeFile,mkdir,access} from 'node:fs/promises';
import {randomBytes} from 'node:crypto';
import {dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
import {monitorEventLoopDelay} from 'node:perf_hooks';
import {DatabaseSync} from 'node:sqlite';
import {createBroker} from './broker.mjs';
import {RoomStorage,nodeSql,stateKey} from './room-storage.mjs';

const env=process.env;
const file=env.CZ_STATE_FILE||fileURLToPath(new URL('./state/cinema.sqlite',import.meta.url));
if(file!==':memory:')await mkdir(dirname(file),{recursive:true,mode:0o700});
let secret=env.CZ_STATE_SECRET;
if(!secret){
  if(file===':memory:')secret=randomBytes(32).toString('hex');
  else{
    const keyFile=file+'.key';
    try{secret=await readFile(keyFile,'utf8');}
    catch(error){
      if(error.code!=='ENOENT')throw error;
      const exists=await access(file).then(()=>true,e=>{if(e.code==='ENOENT')return false;throw e;});
      if(exists)throw Error('Restore the original SQLite state key before starting the broker');
      try{await writeFile(keyFile,randomBytes(32).toString('hex'),{flag:'wx',mode:0o600});}
      catch(conflict){if(conflict.code!=='EEXIST')throw conflict;}
      secret=await readFile(keyFile,'utf8');
    }
  }
}
const key=stateKey({...env,CZ_STATE_SECRET:secret});
const db=new DatabaseSync(file);
db.exec('PRAGMA journal_mode=WAL; PRAGMA secure_delete=ON');
const store=new RoomStorage(nodeSql(db),key);
const delay=monitorEventLoopDelay({resolution:20});delay.enable();
const broker=createBroker(env,{
  store,topology:file===':memory:'?'single-instance-in-memory':'node-sqlite',
  reserveRelay:(id,config)=>store.reserveRelay(id,config,Date.now()),
  html:await readFile(new URL('./watch/index.html',import.meta.url)),
  js:await readFile(new URL('./watch/viewer.js',import.meta.url)),
  resources:()=>({...process.memoryUsage(),uptimeSeconds:Math.floor(process.uptime()),eventLoopP95Ms:delay.count?delay.percentile(95)/1e6:0})
});
const timer=setInterval(()=>{
  try{broker.prune();}catch{console.error('Cinema SQLite maintenance postponed');}
},15000);timer.unref();
const server=http.createServer(broker.handle);
server.once('close',()=>{clearInterval(timer);delay.disable();db.close();});
server.requestTimeout=12000;server.headersTimeout=10000;
const port=Number(env.PORT||3000);
server.listen(port,env.CZ_BIND_LOOPBACK==='1'?'127.0.0.1':'0.0.0.0',()=>console.log('CINEMA ZERO signaling listening on',port));
export {server};
