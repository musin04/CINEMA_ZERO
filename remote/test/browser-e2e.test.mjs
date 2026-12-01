// Real Chromium DOM, broker HTTP and native WebRTC using synthetic local media.
// Optional local coturn relay exercises actual TURN credentials and selected ICE route.
// Does not certify Android capture, a production TURN provider or independent physical networks.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import http from 'node:http';
import {spawn} from 'node:child_process';
import {terminateBrowser,removeBrowserProfile} from './browser-cleanup.mjs';
import {createRequire} from 'node:module';
import {setTimeout as delay} from 'node:timers/promises';
const chrome=[process.env.CHROME_BIN,'/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
 '/usr/bin/google-chrome','/usr/bin/google-chrome-stable','/usr/bin/chromium','/usr/bin/chromium-browser'].filter(Boolean).find(p=>fs.existsSync(p));
const engine=process.env.CINEMA_BROWSER_ENGINE||'chromium-cdp';
assert(['chromium-cdp','chromium','firefox','webkit'].includes(engine),'Unknown browser engine');
if(engine==='chromium-cdp')assert(chrome,'Chromium required for remote browser integration');
const playwright=engine==='chromium-cdp'?null:createRequire(import.meta.url)(process.env.CINEMA_PLAYWRIGHT_MODULE||'playwright');
process.env.PORT='0';
process.env.CZ_STATE_FILE=':memory:';
process.env.PUBLIC_ORIGIN='https://cinema.test.example';
process.env.CZ_ENROLLMENT_KEY='a'.repeat(64);
process.env.STUN_URL='stun:127.0.0.1:9';
delete process.env.TURN_AUTH_SECRET;delete process.env.TURN_URLS;
delete process.env.CF_TURN_KEY_ID;delete process.env.CF_TURN_API_TOKEN;
const relayTest=!!process.env.CINEMA_TEST_TURN_HOST;
if(relayTest){
 assert(engine==='chromium-cdp'||engine==='chromium','Relay acceptance is run with native Chromium');
 const host=process.env.CINEMA_TEST_TURN_HOST;
 assert(Object.values(os.networkInterfaces()).flat().some(n=>n?.family==='IPv4'&&n.address===host&&!n.internal),'TURN host must be a local non-loopback runner interface');
 assert(/^[a-f0-9]{64}$/.test(process.env.CINEMA_TEST_TURN_SECRET||''),'Missing isolated ephemeral TURN secret');
 process.env.TURN_AUTH_SECRET=process.env.CINEMA_TEST_TURN_SECRET;
 process.env.TURN_URLS='turn:'+host+':34780?transport=udp';
}
const {server}=await import('../server.mjs');
if(!server.listening)await new Promise(r=>server.once('listening',r));
const base='http://127.0.0.1:'+server.address().port;
const temp=fs.mkdtempSync(path.join(os.tmpdir(),'cinema-browser-'));
let browser,ws,proxy,room,ownerToken,pwBrowser,page,hostBrowser,hostPage;
let interruptPoll=false,failedPolls=0,droppedIce=null,replayedIce=false,confirmedIce=false;
const pending=new Map();let sequence=0;
async function until(fn,label,timeout=12000){
 const deadline=Date.now()+timeout;
 while(Date.now()<deadline){const result=await fn();if(result)return result;await delay(100);}
 throw Error('Timed out: '+label);
}
async function request(method,route,token,body){
 const res=await fetch(base+route,{method,headers:{...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{})},body:body?JSON.stringify(body):undefined,signal:AbortSignal.timeout(6000)});
 const data=await res.json();assert(res.ok,'HTTP '+res.status+' '+route+': '+JSON.stringify(data));return data;
}
function cdp(method,params={}){
 return new Promise((resolve,reject)=>{
  const id=++sequence,timer=setTimeout(()=>{pending.delete(id);reject(Error('CDP timeout '+method));},12000);
  pending.set(id,{resolve,reject,timer});ws.send(JSON.stringify({id,method,params}));
 });
}
async function ev(expression){
 if(page)return page.evaluate(expression);
 const reply=await cdp('Runtime.evaluate',{expression,awaitPromise:true,returnByValue:true,userGesture:true});
 if(reply.exceptionDetails)throw Error(reply.exceptionDetails.exception?.description||reply.exceptionDetails.text);
 return reply.result.value;
}
async function hostEv(expression){return hostPage?hostPage.evaluate(expression):ev(expression);}
// Bounded diagnostics: never emit SDP, IP addresses, candidate strings or credentials.
async function rtcSnapshot(evaluate,role){
 const expression='('+async function(role){
  const pc=role==='host'?window.__hostPeer:window.__guestPeer;
  if(!pc)return null;
  const describe=d=>d?{type:d.type,media:d.sdp.split(/\r?\n/).filter(l=>/^m=|^a=(sendonly|recvonly|inactive|sendrecv)$/.test(l)).map(l=>l.startsWith('m=')?l.split(' ').slice(0,1)[0]+(l.split(' ')[1]==='0'?':rejected':':active'):l.slice(2)),codecs:d.sdp.split(/\r?\n/).filter(l=>/^a=rtpmap:/.test(l)).map(l=>l.split(' ')[1])}:null;
  const counters=[];
  const report=await pc.getStats();
  report.forEach(r=>{
   if(!['inbound-rtp','outbound-rtp','candidate-pair','transport'].includes(r.type))return;
   const item={type:r.type,kind:r.kind||r.mediaType||null,state:r.state||null,nominated:r.nominated===true};
   for(const k of ['framesEncoded','framesSent','framesReceived','framesDecoded','packetsSent','packetsReceived','bytesSent','bytesReceived','currentRoundTripTime'])if(Number.isFinite(r[k]))item[k]=r[k];
   if(r.codecId)item.codec=report.get(r.codecId)?.mimeType||null;
   if(r.type==='candidate-pair'){item.localType=report.get(r.localCandidateId)?.candidateType||null;item.remoteType=report.get(r.remoteCandidateId)?.candidateType||null;}
   counters.push(item);
  });
  const video=document.getElementById('video');
  return {connection:pc.connectionState,ice:pc.iceConnectionState,gathering:pc.iceGatheringState,signaling:pc.signalingState,local:describe(pc.localDescription),remote:describe(pc.remoteDescription),painted:role==='host'?window.__paintedFrames:null,tracks:pc.getTransceivers().map(t=>({mid:t.mid,direction:t.direction,currentDirection:t.currentDirection,sender:t.sender.track?.readyState||null,receiver:t.receiver.track?.readyState||null})),video:video?{width:video.videoWidth,height:video.videoHeight,ready:video.readyState,paused:video.paused,time:video.currentTime}:null,counters};
 }.toString()+')('+JSON.stringify(role)+')';
 try{return await evaluate(expression)}catch{return {unavailable:true}}
}
async function reportRtc(label){
 console.error('RTC snapshot '+label+' (no credentials): '+JSON.stringify({host:await rtcSnapshot(hostEv,'host'),guest:await rtcSnapshot(ev,'guest'),droppedIce:!!droppedIce,replayedIce,confirmedIce}));
}

try{
 const created=await request('POST','/api/rooms',process.env.CZ_ENROLLMENT_KEY,{});room=created.room;ownerToken=created.ownerToken;
 const prefix='/api/rooms/'+room;
 assert.equal(created.turnConfigured,relayTest);
 const hostConfig=relayTest?{iceServers:(await request('GET',prefix+'/host/turn',ownerToken)).iceServers,iceTransportPolicy:'relay'}:{iceServers:[]};
 // Test-only loopback proxy translates the browser's local HTTP origin to
 // the configured HTTPS test origin. The production broker is unmodified;
 // cross-origin rejection is covered independently by integration tests.
 proxy=http.createServer((req,res)=>{
  if(req.method==='GET'&&req.url==='/__cinema_fixture_host'){
   res.writeHead(200,{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store'});
   res.end('<!doctype html><html><body></body></html>');return;
  }
  if(interruptPoll&&req.method==='GET'&&req.url.split('?')[0].endsWith('/guest/poll')){
   failedPolls++;res.writeHead(503,{'Content-Type':'application/json','Cache-Control':'no-store'});
   res.end(JSON.stringify({error:'isolated test signaling outage'}));return;
  }
  const headers={...req.headers};if(headers.origin)headers.origin=process.env.PUBLIC_ORIGIN;
  const upstream=http.request(base+req.url,{method:req.method,headers},up=>{
   if(req.method!=='GET'||!req.url.split('?')[0].endsWith('/guest/poll')||up.statusCode!==200){
    res.writeHead(up.statusCode,up.headers);up.pipe(res);return;
   }
   const chunks=[];up.on('data',chunk=>chunks.push(chunk));
   up.on('end',()=>{
    const body=Buffer.concat(chunks),data=JSON.parse(body);
    const sequences=(data.candidates||[]).map(c=>c.seq);
    if(!droppedIce&&sequences.length){
     // The real broker has completed a poll, but the response never reaches
     // the browser. A later successful poll must carry the same sequence.
     droppedIce=sequences;
     res.writeHead(503,{'Content-Type':'application/json','Cache-Control':'no-store'});
     res.end(JSON.stringify({error:'test lost upstream ICE response'}));return;
    }
    if(droppedIce&&droppedIce.every(seq=>sequences.includes(seq)))replayedIce=true;
    const ack=Number(new URL(req.url,'http://fixture.invalid').searchParams.get('iceAck')||0);
    if(replayedIce&&ack>=droppedIce.at(-1))confirmedIce=true;
    res.writeHead(up.statusCode,up.headers);res.end(body);
   });
  });
  upstream.on('error',()=>{if(!res.headersSent)res.writeHead(502);res.end();});req.pipe(upstream);
 });
 await new Promise(r=>proxy.listen(0,'127.0.0.1',r));
 if(!playwright){
 browser=spawn(chrome,['--headless=new','--no-sandbox','--disable-dev-shm-usage','--disable-background-networking','--no-first-run','--no-default-browser-check','--remote-debugging-port=0','--remote-debugging-address=127.0.0.1','--user-data-dir='+temp,'--window-size=1280,800','about:blank'],{stdio:'ignore'});
 const port=await until(()=>{if(browser.exitCode!==null)throw Error('Chromium exited');try{return fs.readFileSync(path.join(temp,'DevToolsActivePort'),'utf8').split('\n')[0]}catch{return null}},'Chromium DevTools');
 const pages=await (await fetch('http://127.0.0.1:'+port+'/json/list')).json();
 ws=new WebSocket(pages.find(p=>p.type==='page').webSocketDebuggerUrl);
 await new Promise((resolve,reject)=>{ws.addEventListener('open',resolve,{once:true});ws.addEventListener('error',reject,{once:true});});
 ws.addEventListener('message',e=>{const m=JSON.parse(e.data),p=pending.get(m.id);if(!p)return;pending.delete(m.id);clearTimeout(p.timer);if(m.error)p.reject(Error(m.error.message));else p.resolve(m.result);});
 await cdp('Page.enable');
 }else{
  pwBrowser=await playwright[engine].launch({headless:true,...(engine==='chromium'?{channel:'chromium'}:{})});
  page=await pwBrowser.newPage({viewport:{width:1280,height:800}});
  page.on('crash',()=>console.error('Native guest page crashed: '+engine));
  if(engine==='webkit'){
   // The production host is Android libwebrtc, not a second WebKit peer.
   // Isolate synthetic capture/encoding from the actual WebKit receiver.
   // Still require native decoded frames, no mocks, direct ICE and broker HTTP.
   // Android's native sender does not depend on cross-browser mDNS name
   // resolution. The synthetic Chromium host runs ONLY against the isolated
   // loopback fixture; expose its runner-local numeric host candidates there.
   // Keep WebKit receiver defaults, real ICE, SDP, RTP, and all assertions.
   hostBrowser=await playwright.chromium.launch({headless:true,channel:'chromium',
    args:['--disable-features=WebRtcHideLocalIpsWithMdns']});
   console.log('Isolated synthetic host Chromium '+hostBrowser.version()+' / WebKit guest '+pwBrowser.version());
   hostPage=await hostBrowser.newPage({viewport:{width:640,height:360}});
   hostPage.on('crash',()=>console.error('Native synthetic host page crashed'));
   await hostPage.goto('http://127.0.0.1:'+proxy.address().port+'/__cinema_fixture_host');
  }
 }
 // No external ICE servers: both native peers run on the same runner.
 const init='window.__NativeRTC=window.RTCPeerConnection;window.RTCPeerConnection=class extends window.__NativeRTC{constructor(c={}){super({...c,'+(relayTest?"iceTransportPolicy:'relay'":"iceServers:[]")+'});window.__guestPeer=this;}};';
 const url='http://127.0.0.1:'+proxy.address().port+'/watch/'+room+'#pin='+created.pin;
 if(page){await page.addInitScript({content:init});await page.goto(url);}
 else{await cdp('Page.addScriptToEvaluateOnNewDocument',{source:init});await cdp('Page.navigate',{url});}
 await until(()=>ev('document.readyState==="complete" && !!document.getElementById("join") && document.getElementById("pin").value.length===6'),'viewer ready');

 const emulateMotion=async value=>{
  if(page)await page.emulateMedia({reducedMotion:value});
  else await cdp('Emulation.setEmulatedMedia',{features:[{name:'prefers-reduced-motion',value}]});
  assert(await ev('matchMedia("(prefers-reduced-motion: '+value+')").matches'),'remote media preference not applied');
 };
 await emulateMotion('no-preference');
 assert.equal(await ev('getComputedStyle(document.getElementById("gate")).animationName'),'imperial-motion-enter','remote invitation entry');
 await emulateMotion('reduce');
 assert.equal(await ev('getComputedStyle(document.getElementById("gate")).animationName'),'none','reduced remote invitation');
 assert.equal(await ev('getComputedStyle(document.getElementById("join")).transitionDuration'),'0s','reduced remote press');
 await emulateMotion('no-preference');
 if(page){await page.locator('#pin').focus();await page.keyboard.press('Tab');assert(await ev('document.activeElement.id==="join"'),'PIN must lead to Join by keyboard');await page.locator('#join').click();}
 else await ev('document.getElementById("join").click()');
 let offer=await until(async()=>{const d=await request('GET',prefix+'/host/events?since=0',ownerToken);return d.events.find(e=>e.type==='offer')},'real browser SDP offer');
 async function establish(offer){
  const answer=await hostEv('('+async function(sdp,config){
    const NativeRTC=window.__NativeRTC||window.RTCPeerConnection;
    const host=window.__hostPeer=new NativeRTC(config);
    window.__hostIce=[];
    host.onicecandidate=e=>{
     // Firefox emits an empty candidate for end-of-gathering. The Android
     // host protocol sends only actual candidate strings, never this marker.
     if(e.candidate?.candidate)window.__hostIce.push(e.candidate.toJSON());
    };
    const canvas=document.createElement('canvas');canvas.width=320;canvas.height=180;
    // Keep synthetic source paintable even in engines that suspend fully occluded canvases.
    canvas.style.cssText='position:fixed;left:0;top:0;width:32px;height:18px;pointer-events:none;z-index:2147483647';document.body.appendChild(canvas);
    const ctx=canvas.getContext('2d');let n=0;
    ctx.fillRect(0,0,320,180);
    const stream=window.__hostStream=canvas.captureStream(15);
    const track=stream.getVideoTracks()[0];
    window.__paintedFrames=0;
    window.__paint=setInterval(()=>{
     window.__paintedFrames++;
     ctx.fillStyle=n++%2?'#7755cc':'#272345';ctx.fillRect(0,0,320,180);
     if(typeof track.requestFrame==='function')track.requestFrame();
    },66);
    await host.setRemoteDescription({type:'offer',sdp});
    const tx=host.getTransceivers().find(t=>t.receiver?.track?.kind==='video');
    if(tx){await tx.sender.replaceTrack(stream.getVideoTracks()[0]);tx.sender.setStreams?.(stream);tx.direction='sendonly';}
    else host.addTrack(stream.getVideoTracks()[0],stream);
    await host.setLocalDescription(await host.createAnswer());
    return host.localDescription.sdp;
  }.toString()+')('+JSON.stringify(offer.sdp)+','+JSON.stringify(hostConfig)+')');
  await request('POST',prefix+'/host/peer',ownerToken,{id:offer.id,answer});
  let cursor=offer.seq,nextDiagnostic=Date.now()+5000;
  const candidateKinds={host:{numeric:0,mdns:0,other:0},guest:{numeric:0,mdns:0,other:0}};
  function recordCandidate(side,candidate){
   const address=String(candidate).trim().split(/\s+/)[4]||'';
   const kind=/\.local\.?$/i.test(address)?'mdns':/^[0-9.]+$/.test(address)||address.includes(':')?'numeric':'other';
   candidateKinds[side][kind]++;
  }
  await ev('window.__negotiatingGuest=window.__guestPeer');
  await until(async()=>{
   const d=await request('GET',prefix+'/host/events?since='+cursor,ownerToken);
   for(const event of d.events){cursor=Math.max(cursor,event.seq);if(event.type==='ice'&&event.id===offer.id){recordCandidate('guest',event.candidate);await hostEv('window.__hostPeer.addIceCandidate('+JSON.stringify({candidate:event.candidate,sdpMid:event.mid||null,sdpMLineIndex:event.line})+')');}}
   const ice=await hostEv('window.__hostIce.splice(0,32)');
   for(const c of ice)recordCandidate('host',c.candidate);
   if(ice.length)await request('POST',prefix+'/host/peer',ownerToken,{id:offer.id,candidates:ice.map(c=>({line:c.sdpMLineIndex,mid:c.sdpMid||'',data:Buffer.from(c.candidate).toString('base64')}))});
   if(Date.now()>=nextDiagnostic){nextDiagnostic=Date.now()+5000;console.error('ICE candidate address categories (counts only): '+JSON.stringify(candidateKinds));await reportRtc('negotiating');}
   if(!await ev('window.__guestPeer===window.__negotiatingGuest')){await reportRtc('unexpected peer replacement');throw Error('Guest replaced peer before fixture finished negotiating the original offer');}
   return ev('(window.__guestPeer.connectionState==="connected" || ["connected","completed"].includes(window.__guestPeer.iceConnectionState)) && document.getElementById("video").videoWidth>0');
  },'native WebRTC video',45000);
  console.log('ICE candidate address categories (counts only): '+JSON.stringify(candidateKinds));
  return cursor;
 }
 let cursor=await establish(offer);
 await until(()=>droppedIce&&replayedIce&&confirmedIce,'lost broker ICE response replay and browser acknowledgement',12000);
 console.log('PASS native '+engine+' ICE replay after discarded upstream response and browser ACK');
 if(relayTest){
  const route=await ev('('+async function(){
   const stats=await window.__guestPeer.getStats();
   let pair=null;
   stats.forEach(s=>{if(s.type==='transport'&&s.selectedCandidatePairId)pair=stats.get(s.selectedCandidatePairId)||pair;});
   if(!pair)stats.forEach(s=>{if(s.type==='candidate-pair'&&s.nominated&&s.state==='succeeded')pair=s;});
   return pair?{local:stats.get(pair.localCandidateId)?.candidateType,remote:stats.get(pair.remoteCandidateId)?.candidateType}:null;
  }.toString()+')()');
  assert.deepEqual(route,{local:'relay',remote:'relay'},'Native video must traverse actual TURN relay, not direct ICE');
  console.log('PASS coturn relay-to-relay ICE with decoded synthetic video and broker-generated temporary credentials');
 }
 // A real signaling outage must not destroy the live media path.
 await ev('document.getElementById("video").muted=true;window.__originalStream=document.getElementById("video").srcObject;window.__originalPeer=window.__guestPeer');
 await ev('document.getElementById("video").play()');
 interruptPoll=true;
 await until(()=>failedPolls>=1,'injected signaling failure');
 const mediaTime=await ev('document.getElementById("video").currentTime');
 await until(()=>ev('document.getElementById("video").currentTime>'+JSON.stringify(mediaTime+0.25)),'video advances during signaling outage',10000);
 assert(await ev('window.__guestPeer===window.__originalPeer && document.getElementById("video").srcObject===window.__originalStream'),'signaling outage replaced active media');
 interruptPoll=false;
 await ev('document.getElementById("remoteFullChat").click()');
 assert(await ev('!document.getElementById("remoteChat").hidden && document.getElementById("remoteFullChat").getAttribute("aria-expanded")==="true"'));
 assert.equal(await ev('getComputedStyle(document.getElementById("remoteChat")).animationName'),'imperial-motion-enter','remote chat entry');
 await emulateMotion('reduce');
 assert.equal(await ev('getComputedStyle(document.getElementById("remoteChat")).animationName'),'none','reduced remote chat');
 assert(await ev('!document.getElementById("remoteChat").hidden && document.getElementById("video").srcObject===window.__originalStream && window.__guestPeer===window.__originalPeer'),'motion preference must preserve the open chat and active RTC session');
 await emulateMotion('no-preference');
 await ev('document.getElementById("remoteChatText").value="Browser integration";document.getElementById("remoteChatForm").requestSubmit()');
 await until(async()=>{const d=await request('GET',prefix+'/host/events?since='+cursor,ownerToken);return d.chat.some(m=>m.text==='Browser integration')},'browser chat delivered to owner');
 const hostile='<img src=x onerror=alert(1)>';
 await request('POST',prefix+'/host/chat',ownerToken,{text:hostile});
 await until(()=>ev('document.getElementById("remoteChatFeed").textContent.includes('+JSON.stringify(hostile)+')'),'owner chat rendered');
 assert(await ev('!document.getElementById("remoteChatFeed").querySelector("img")'));
 await ev('document.getElementById("remoteChatText").focus();document.getElementById("remoteChatText").dispatchEvent(new KeyboardEvent("keydown",{key:"Escape",bubbles:true,cancelable:true}))');
 assert(await ev('document.getElementById("remoteChat").hidden && document.getElementById("video").srcObject===window.__originalStream && window.__guestPeer===window.__originalPeer'));
 assert.equal(await ev('document.activeElement.id'),'remoteFullChat','chat close must restore keyboard focus');
 if(page){await page.setViewportSize({width:844,height:390});await page.locator('#fullscreen').click();}
 else{await cdp('Emulation.setDeviceMetricsOverride',{width:844,height:390,deviceScaleFactor:1,mobile:false});await ev('document.getElementById("fullscreen").click()');}
 await until(()=>ev('!!document.fullscreenElement || document.getElementById("stage").classList.contains("theater")'),'fullscreen');
 await ev('document.getElementById("remoteFullChat").click()');
 assert(await ev('!document.getElementById("remoteChat").hidden && document.getElementById("video").srcObject===window.__originalStream && window.__guestPeer===window.__originalPeer'));
 if(page){
  const geometry=await ev('(()=>{const a=document.getElementById("remotePicture").getBoundingClientRect(),b=document.getElementById("remoteChat").getBoundingClientRect();return {overlap:Math.min(a.right,b.right)-Math.max(a.left,b.left)>1&&Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top)>1,width:b.width,height:b.height};})()');
  assert(!geometry.overlap&&geometry.width>0&&geometry.height>0,'landscape chat overlays the video');
  if(process.env.CINEMA_VISUAL_DIR){fs.mkdirSync(process.env.CINEMA_VISUAL_DIR,{recursive:true});await page.screenshot({path:path.join(process.env.CINEMA_VISUAL_DIR,engine+'-landscape-chat.png')});}
 }
 await ev('document.getElementById("exitScreen").click()');
 if(engine==='chromium-cdp'&&!relayTest){
  await until(()=>ev('seenAnswer&&!pollBusy&&!iceSending&&typeof restartIceInPlace==="function"'),'ready to restart ICE');
  assert(await ev('restartIceInPlace()'),'native ICE restart rejected');
  const previous=offer.id;
  offer=await until(async()=>{
   const data=await request('GET',prefix+'/host/events?since='+cursor,ownerToken);
   return data.events.find(event=>event.type==='offer'&&event.id!==previous);
  },'ICE restart offer');
  await hostEv('clearInterval(window.__paint);window.__hostPeer.close();window.__hostStream.getTracks().forEach(t=>t.stop())');
  cursor=await establish(offer);
  const before=await ev('document.getElementById("video").currentTime');
  await until(()=>ev('seenAnswer&&window.__guestPeer===window.__originalPeer&&document.getElementById("video").currentTime>'+JSON.stringify(before+0.4)),'frames after ICE restart',15000);
  console.log('PASS native Chromium ICE restart with the original receiver and new host transport');
 }
 // Invalidate only the viewer session at the real broker. The viewer must
 // auto-rejoin, without a PIN prompt or a manual reconnect, and decode media again.
 const revoked=offer.id;
 await ev("api('guest/leave',{method:'POST'})");
 offer=await until(async()=>{
  const d=await request('GET',prefix+'/host/events?since='+cursor,ownerToken);
  return d.events.find(e=>e.type==='offer'&&e.id!==revoked);
 },'automatic replacement WebRTC offer',25000);
 assert(await ev('window.__guestPeer!==window.__originalPeer && document.getElementById("gate").hidden'),'recovery did not preserve private access');
 await hostEv('clearInterval(window.__paint);window.__hostPeer?.close();window.__hostStream?.getTracks().forEach(t=>t.stop())');
 cursor=await establish(offer);
 const recoveredTime=await ev('document.getElementById("video").currentTime');
 await until(()=>ev('document.getElementById("video").currentTime>'+JSON.stringify(recoveredTime+0.25)),'recovered video advances',10000);
 console.log('PASS native '+engine+' automatic rejoin after real broker session revocation');
 await ev('document.getElementById("disconnect").click()');
 await until(async()=>!(await request('GET',prefix+'/host/events?since='+cursor,ownerToken)).peers.includes(offer.id),'guest revocation');
}catch(error){
 if(page||ws?.readyState===WebSocket.OPEN)await reportRtc('failure');
 if(page){try{const diagnostic=await ev('(()=>({gate:document.getElementById("gateStatus")?.textContent,status:document.getElementById("status")?.textContent,guestConnection:window.__guestPeer?.connectionState,guestIce:window.__guestPeer?.iceConnectionState,hostConnection:window.__hostPeer?.connectionState,hostIce:window.__hostPeer?.iceConnectionState,videoWidth:document.getElementById("video")?.videoWidth,readyState:document.getElementById("video")?.readyState}))()');console.error('Browser state (no credentials): '+JSON.stringify({...diagnostic,droppedIce:!!droppedIce,replayedIce,confirmedIce}));if(hostPage){try{console.error('Isolated host transport (no credentials): '+JSON.stringify(await hostEv('({connection:window.__hostPeer?.connectionState,ice:window.__hostPeer?.iceConnectionState,local:!!window.__hostPeer?.localDescription,remote:!!window.__hostPeer?.remoteDescription,pending:window.__hostIce?.length||0})')));}catch{}}
 const media=await ev('('+async function(){
  const output={};
  for(const [name,connection] of [['host',window.__hostPeer],['guest',window.__guestPeer]]){
   if(!connection)continue;
   const report=await connection.getStats();
   output[name]=[];
   report.forEach(r=>{
    if(r.type==='outbound-rtp'||r.type==='inbound-rtp'){
     const item={type:r.type,kind:r.kind||r.mediaType||null};
     for(const key of ['framesEncoded','framesSent','framesReceived','framesDecoded','packetsSent','packetsReceived','bytesSent','bytesReceived']){
      if(Number.isFinite(r[key]))item[key]=r[key];
     }
     output[name].push(item);
    }
   });
  }
  return output;
 }.toString()+')()');console.error('Media counters (no credentials): '+JSON.stringify(media));}catch{}}
 throw error;
 }finally{
 if(hostBrowser){
  try{await hostEv('clearInterval(window.__paint);window.__hostPeer?.close();window.__hostStream?.getTracks().forEach(t=>t.stop())')}catch{}
  try{await hostBrowser.close()}catch{}
 }
 if(pwBrowser){try{await pwBrowser.close()}catch{}}
 if(ws?.readyState===WebSocket.OPEN){try{await ev('clearInterval(window.__paint);window.__hostPeer?.close();window.__hostStream?.getTracks().forEach(t=>t.stop())')}catch{}ws.close();}
 for(const p of pending.values()){clearTimeout(p.timer);p.reject(Error('Browser closed'));}
 // Close network resources even if browser termination fails. A persistent
 // cleanup failure still fails CI, and PASS is emitted only after teardown.
 try{await terminateBrowser(browser);}
 finally{
  if(room&&ownerToken){try{await request('DELETE','/api/rooms/'+room+'/host',ownerToken)}catch{}}
  if(proxy){proxy.closeAllConnections();await new Promise(r=>proxy.close(r));}
  server.closeAllConnections();await new Promise(r=>server.close(r));
  await removeBrowserProfile(temp);
 }
}
console.log('PASS real '+engine+' viewer + HTTP broker + native local WebRTC synthetic stream + chat + fullscreen + revocation and cleanup');
