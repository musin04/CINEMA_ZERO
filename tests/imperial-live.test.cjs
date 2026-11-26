'use strict';
const fs=require('node:fs');
const assert=require('node:assert/strict');
const vm=require('node:vm');
const lan=fs.readFileSync('app/src/main/assets/watch.html','utf8');
const html=fs.readFileSync('remote/watch/index.html','utf8');
const remote=fs.readFileSync('remote/watch/viewer.js','utf8');
const checks=[];
const check=(ok,message)=>{assert(ok,message);checks.push(message)};
const classes=()=>{const set=new Set();return {add:x=>set.add(x),remove:x=>set.delete(x),contains:x=>set.has(x),toggle:(x,b)=>b?set.add(x):set.delete(x)}};
async function run(prefix,markup,source,isLan){
 const ids=[...markup.matchAll(/\bid="([^"]+)"/g)].map(x=>x[1]);
 check(ids.length===new Set(ids).size,'unique ids '+prefix);
 for(const name of ['Top','Pause','Mute','Settings','Menu','Exit','Volume','VolumeValue','Brightness','BrightnessValue','Captions','Quality','Cinema','MenuChat','React','Share','Pip','Details','Advanced','Leave','Retry','Fit','Landscape','First'])check(ids.includes(prefix+name),prefix+name+' exists');
 const start=source.indexOf('let '+prefix+'Paused');
 const end=source.indexOf(isLan?'let liveRotation=':'let chatFingerprint',start);
 check(start>=0&&end>start,'real production function block');
 const nodes=new Map();
 const element=id=>{if(!nodes.has(id))nodes.set(id,{id,classList:classes(),style:{},hidden:false,value:'100',checked:false,setAttribute(k,v){this[k]=v},getAttribute(k){return this[k]},pause(){this.paused=true},async play(){this.paused=false}});return nodes.get(id)};
 const root=element(isLan?'liveSection':'stage'),vid=element(isLan?'liveVideo':'video');
 vid.srcObject={};vid.videoWidth=1920;vid.videoHeight=1080;vid.muted=true;
 let shared='';
 const ctx={state:'running',destination:{},async resume(){this.state='running'},createGain(){return {gain:{value:1},connect(){}}}};
 const nav={clipboard:{writeText:async url=>{shared=url}}};
 const context=vm.createContext({el:element,element,root,vid,ctx,navigator:nav,check});
 const scaffold="const liveSection=root,stage=root,liveVideo=vid,video=vid,liveFrame=el('liveFrame');let livePc={connectionState:'connected'},peer=livePc,liveAudioCtx=ctx,audioCtx=ctx,liveLastFrameAt=0,liveJoinStartedAt=0;const roomAuthorized=true,isHost=true,joinPin='123456',token='room',viewerToken='private',info=el('status');const location={origin:'https://example.test',pathname:'/watch/abc'},window={location};function liveIsImmersive(){return true}function remoteIsImmersive(){return true}function liveResizeChat(){}function updateVideoLayout(){}function cinemaCloseSocial(){root.classList.remove('live-chat-open')}function showRemoteChat(open){if(open)root.classList.add('chat-immersive');else root.classList.remove('chat-immersive')}function cinemaOpenSocial(){root.classList.add('live-chat-open')}function enableLiveAudio(){}function liveExitFullscreen(){}function exitFullscreen(){}function tabPin(){return '123456'}function togglePip(){}";
 const body=[
 prefix+"Bind();check(vid.controls===false,'native controls suppressed');check(el('"+prefix+"Quality').textContent==='1920 × 1080','actual quality');check(el('"+prefix+"Captions').disabled===true,'unavailable tracks');",
 "for(let i=0;i<12;i++){el('"+prefix+"Settings').onclick();check(root.classList.contains('ip-options-open'),'menu opens');el('"+prefix+"Close').onclick();check(!root.classList.contains('ip-options-open'),'menu closes');await el('"+prefix+"Pause').onclick();check(vid.paused===true,'pause');await el('"+prefix+"Pause').onclick();check(vid.paused===false,'resume');}",
 "await el('"+prefix+"Mute').onclick();check(!vid.muted,'unmute');el('"+prefix+"Volume').value='40';el('"+prefix+"Volume').oninput();check(vid.volume===.4,'volume');check("+prefix+"Audio(ctx).gain.value===.4,'PCM gain');await el('"+prefix+"Mute').onclick();check(vid.muted&&"+prefix+"Audio(ctx).gain.value===0,'mute');",
 "vid.volume=.37;vid.muted=false;"+prefix+"SyncMedia('volumechange');check(el('"+prefix+"Volume').value==='37','native slider sync');check(el('"+prefix+"VolumeValue').textContent==='37%','native percentage sync');check("+prefix+"Audio(ctx).gain.value===.37,'native volume reaches PCM');vid.muted=true;"+prefix+"SyncMedia('volumechange');check("+prefix+"Audio(ctx).gain.value===0,'native mute reaches PCM');vid.srcObject=null;vid.volume=.91;"+prefix+"SyncMedia('volumechange');check(el('"+prefix+"Volume').value==='37','disconnected event ignored');vid.srcObject={};",
 (isLan?"vid.volume=0;vid.muted=true;ipLanSyncMedia('volumechange');await el('ipLanMute').onclick();check(!vid.muted&&vid.volume===1,'LAN sound activation restores zero volume');check(ipLanAudio(ctx).gain.value===1,'LAN PCM gain restored');check(el('ultimateLiveSound').textContent==='Silenciar','mini player sound label follows state');await el('ipLanMute').onclick();check(vid.muted&&ipLanAudio(ctx).gain.value===0,'mute affects local audio only');":""),
 "el('"+prefix+"Brightness').value='70';el('"+prefix+"Brightness').oninput();check(vid.style.filter==='brightness(0.7)','brightness');el('"+prefix+"Settings').onclick();el('"+prefix+"Cinema').checked=true;el('"+prefix+"Cinema').onchange();check(root.classList.contains('ip-clean'),'cinema');",
 (isLan?"liveFrame":"element('remotePicture')")+".onclick({target:{closest(){return null}}});check(!root.classList.contains('ip-clean'),'restore controls');await el('"+prefix+"Share').onclick();",
 "el('"+prefix+"Settings').onclick();el('"+prefix+"MenuChat').onclick();check(!root.classList.contains('ip-options-open'),'chat closes menu');check(root.classList.contains('"+(isLan?'live-chat-open':'chat-immersive')+"'),'chat opens');"
,
 "const chatClass='"+(isLan?'live-chat-open':'chat-immersive')+"';el('"+prefix+"Settings').onclick();check(root.classList.contains(chatClass)&&root.classList.contains('ip-options-open'),'settings preserve chat');el('"+prefix+"Close').onclick();await el('"+prefix+"Pause').onclick();check(vid.paused&&root.classList.contains(chatClass),'pause with chat open');await el('"+prefix+"Pause').onclick();check(!vid.paused&&root.classList.contains(chatClass),'resume with chat open');await el('"+prefix+"Mute').onclick();check(root.classList.contains(chatClass),'mute with chat open');"+(isLan?"liveFrame":"element('remotePicture')")+".ondblclick({preventDefault(){}});check(!root.classList.contains(chatClass),'double click closes chat only');el('"+prefix+"Settings').onclick();el('"+prefix+"MenuChat').onclick();",
 "const esc={key:'Escape',preventDefault(){this.prevented=true},stopPropagation(){this.stopped=true}};check("+prefix+"Escape(esc),'escape closes chat');check(!root.classList.contains('"+(isLan?'live-chat-open':'chat-immersive')+"'),'chat dismissed');check(esc.prevented&&esc.stopped,'escape consumed');el('"+prefix+"Settings').onclick();check("+prefix+"Escape(esc)&&!root.classList.contains('ip-options-open'),'escape closes options');el('"+prefix+"Settings').onclick();el('"+prefix+"Cinema').checked=true;el('"+prefix+"Cinema').onchange();check("+prefix+"Escape(esc)&&!root.classList.contains('ip-clean'),'escape restores cinema controls');check(!"+prefix+"Escape(esc),'escape with no layer leaves browser behavior');"
 ].join('\n');
 await vm.runInContext(scaffold+'\n'+source.slice(start,end)+'\n(async()=>{'+body+'})()',context,{timeout:3000});
 check(shared.endsWith('#pin=123456')&&!shared.includes('private'),'safe guest link '+prefix);
}
(async()=>{await run('ipLan',lan,lan,true);await run('ipRemote',html,remote,false);console.log('PASS Imperial LIVE: '+checks.length+' simulated control checks');})().catch(error=>{console.error(error);process.exitCode=1});
