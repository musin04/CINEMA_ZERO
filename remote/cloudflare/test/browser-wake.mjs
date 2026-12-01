import assert from 'node:assert/strict';
import {execFile,execFileSync} from 'node:child_process';
import {createHash,X509Certificate} from 'node:crypto';
import {existsSync} from 'node:fs';
import {mkdtemp,readFile,rm,writeFile} from 'node:fs/promises';
import https from 'node:https';
import {once} from 'node:events';
import net from 'node:net';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {setTimeout as delay} from 'node:timers/promises';
import {fileURLToPath} from 'node:url';
import {promisify} from 'node:util';
import {unstable_dev} from 'wrangler';
import {chromium} from 'playwright-core';

const dir=await mkdtemp(join(tmpdir(),'cinema-wss-'));
const chrome=[process.env.CHROME_BIN,'/usr/bin/google-chrome','/usr/bin/chromium',
  'C:/Program Files/Google/Chrome/Application/chrome.exe'].filter(Boolean).find(existsSync);
assert(chrome,'A native Chromium installation is required');
const openssl=process.platform==='win32'&&existsSync('C:/Program Files/Git/usr/bin/openssl.exe')?
  'C:/Program Files/Git/usr/bin/openssl.exe':'openssl';
const enrollment='e'.repeat(48);
let worker,browser,nodeServer;
try{
  const cert=join(dir,'loopback.pem'),key=join(dir,'loopback.key');
  execFileSync(openssl,['req','-x509','-newkey','rsa:2048','-sha256','-nodes','-days','1',
    '-subj','/CN=127.0.0.1','-addext','subjectAltName=IP:127.0.0.1','-keyout',key,'-out',cert],{stdio:'ignore'});
  const ca=await readFile(cert),spki=createHash('sha256').update(new X509Certificate(ca).publicKey.export({type:'spki',format:'der'})).digest('base64');
  const reservation=net.createServer();
  await new Promise((ok,fail)=>reservation.once('error',fail).listen(0,'127.0.0.1',ok));
  const port=reservation.address().port;
  await new Promise(ok=>reservation.close(ok));
  const origin='https://127.0.0.1:'+port;
  worker=await unstable_dev('worker.mjs',{config:'wrangler.jsonc',env:'staging',ip:'127.0.0.1',port,inspectorPort:0,
    local:true,localProtocol:'https',httpsCertPath:cert,httpsKeyPath:key,persist:false,logLevel:'error',
    vars:{PUBLIC_ORIGIN:origin,CZ_ENROLLMENT_KEY:enrollment,CZ_STATE_SECRET:'s'.repeat(48),CZ_MIGRATION_KEY:'m'.repeat(48),CZ_RELAY_MODE:'zero-cost',STUN_URL:'stun:127.0.0.1:9'},
    experimental:{disableExperimentalWarning:true,disableDevRegistry:true,forceLocal:true,liveReload:false,showInteractiveDevSession:false,watch:false}});
  function api(path,token,body,method='POST'){
    return new Promise((resolve,reject)=>{
      const request=https.request(origin+path,{ca,method,headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'}},response=>{
        let content='';response.setEncoding('utf8');response.on('data',chunk=>{content+=chunk;});
        response.on('end',()=>{try{assert(response.statusCode<300,'Fixture HTTP '+response.statusCode);resolve(JSON.parse(content));}catch(e){reject(e);}});
      });
      request.setTimeout(8000,()=>request.destroy(Error('Fixture request timed out')));
      request.on('error',reject);request.end(JSON.stringify(body));
    });
  }
  const room=await api('/api/rooms',enrollment,{}),path='/api/rooms/'+room.room;
  assert.equal(room.realtime,true);
  // Trust only the ephemeral loopback test certificate in this isolated browser.
  browser=await chromium.launch({executablePath:chrome,headless:true,args:['--ignore-certificate-errors-spki-list='+spki]});
  const page=await browser.newPage();
  let polls=0,acks=0;
  page.on('request',req=>{if(new URL(req.url()).pathname===path+'/guest/poll')polls++;});
  page.on('websocket',ws=>{
    if(ws.url()!==origin.replace('https:','wss:')+path+'/guest/socket')return;
    ws.on('framesent',frame=>{if(/^\{"ack":\d+\}$/.test(String(frame.payload)))acks++;});
  });
  await page.goto(room.watchUrl);
  await page.locator('#join').click();
  await page.waitForFunction(()=>document.getElementById('gate').hidden,null,{timeout:10000});
  const waitAck=async()=>{
    for(let i=0;i<80;i++){if(acks)return;await delay(100);}
    throw Error('Native WebSocket revision acknowledgement missing');
  };
  await waitAck();
  await api(path+'/host/chat',room.ownerToken,{text:'Entrega por WebSocket'});
  await page.waitForFunction(()=>document.getElementById('remoteChatFeed').textContent.includes('Entrega por WebSocket'),null,{timeout:6500});
  await delay(1200);
  const idleStart=polls;
  await delay(3600);
  assert(polls-idleStart<=1,'Idle WebSocket receiver is still polling at the legacy cadence');
  await page.route('**/guest/socket-ticket',route=>route.abort('failed'));
  await page.evaluate(()=>wakeChannel.ws.close());
  const before=polls;
  await api(path+'/host/chat',room.ownerToken,{text:'Entrega tras perder WSS'});
  await page.waitForFunction(()=>document.getElementById('remoteChatFeed').textContent.includes('Entrega tras perder WSS'),null,{timeout:6500});
  assert(polls>before,'HTTP recovery did not fetch the room');
  console.log('PASS native Chromium → local HTTPS Worker → SQLite room → acknowledged WSS notification and HTTP recovery');
  const viewer=await page.evaluate(()=>viewerToken);
  // Stop fixture network activity during migration without sending a participant leave.
  await page.context().setOffline(true);await browser.close();browser=null;
  const migration='m'.repeat(48);
  Object.assign(process.env,{PORT:'0',CZ_BIND_LOOPBACK:'1',CZ_ENROLLMENT_KEY:enrollment,CZ_STATE_SECRET:'s'.repeat(48),
    CZ_MIGRATION_KEY:migration,CZ_RELAY_MODE:'zero-cost',CZ_STATE_FILE:join(dir,'restore.sqlite'),PUBLIC_ORIGIN:origin,
    CF_TURN_KEY_ID:'',CF_TURN_API_TOKEN:'',TURN_AUTH_SECRET:'',TURN_URLS:''});
  ({server:nodeServer}=await import('../../server.mjs'));
  if(!nodeServer.listening)await once(nodeServer,'listening');
  async function nodeApi(route,method,token,body){
    const response=await fetch('http://127.0.0.1:'+nodeServer.address().port+path+route,{method,
      headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:body?JSON.stringify(body):undefined});
    assert(response.ok,'Node migration returned HTTP '+response.status);return response.json();
  }
  const tool=fileURLToPath(new URL('../../transfer.mjs',import.meta.url));
  const transfer=(action,...files)=>promisify(execFile)(process.execPath,[tool,action,room.room,...files],
    {timeout:15000,env:{...process.env,PUBLIC_ORIGIN:origin,CZ_MIGRATION_KEY:migration,NODE_EXTRA_CA_CERTS:cert}});
  const outbound=join(dir,'outbound.cinema'),inbound=join(dir,'inbound.cinema');
  await transfer('freeze');await transfer('export',outbound);
  const backup=JSON.parse(await readFile(outbound,'utf8'));
  await nodeApi('/admin/transfer','POST',migration,backup);
  await nodeApi('/admin/thaw','POST',migration);
  assert.equal((await nodeApi('/host/events','GET',room.ownerToken)).chat.length,2);
  assert.equal((await nodeApi('/guest/poll','GET',viewer)).chat[1].text,'Entrega tras perder WSS');
  await nodeApi('/guest/chat','POST',viewer,{text:'Mensaje tras la migración'});
  await nodeApi('/admin/freeze','POST',migration);
  const updated=await nodeApi('/admin/transfer','GET',migration);
  await api(path+'/admin/thaw',migration);
  await api(path+'/host',room.ownerToken,undefined,'DELETE');
  await writeFile(inbound,JSON.stringify(updated),{mode:0o600,flag:'wx'});
  await transfer('import',inbound);await transfer('thaw');
  const restored=await api(path+'/host/events',room.ownerToken,undefined,'GET');
  assert.equal(restored.chat.length,3);assert.equal(restored.chat[2].text,'Mensaje tras la migración');
  assert.equal((await api(path+'/guest/poll',viewer,undefined,'GET')).chat.length,3);
  console.log('PASS encrypted migration Worker → Node → Worker with original room, both authorizations and intervening chat');
}finally{
  if(nodeServer){nodeServer.closeAllConnections();await new Promise(ok=>nodeServer.close(ok));}
  try{await browser?.close();}finally{try{await worker?.stop();}finally{await rm(dir,{recursive:true,force:true});}}
}
