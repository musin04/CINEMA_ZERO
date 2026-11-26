'use strict';
// Real Chromium layout + production UI handlers; signaling/media transport are
// deliberately isolated. This is not Android, a live network or WebRTC E2E.
const fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {spawnSync}=require('node:child_process');
const {pathToFileURL}=require('node:url');
const assert=require('node:assert/strict');
const read=p=>fs.readFileSync(path.join(__dirname,'..',p),'utf8');
const lan=read('app/src/main/assets/watch.html'),remote=read('remote/watch/index.html'),viewer=read('remote/watch/viewer.js');
const block=(s,a,b)=>{const i=s.indexOf(a),j=s.indexOf(b,i+a.length);assert(i>=0&&j>i,'Missing production block '+a);return s.slice(i,j);};
const lanSetup="const el=id=>document.getElementById(id),liveSection=el('liveSection'),liveFrame=el('liveFrame'),liveVideo=el('liveVideo'),stage=el('stage');let livePc=null,liveAudioCtx=null,liveLastFrameAt=0,liveJoinStartedAt=0,currentScreen='live',cinemaSocialReturn=null,unreadSocial=0,focusActive=false;function cinemaScheduleHide(){}function enableLiveAudio(){}function liveExitFullscreen(){};el('sideChat').onclick=()=>{el('roomSide').dataset.pane='chat'};liveSection.hidden=false;liveFrame.hidden=false;liveVideo.hidden=false;liveSection.classList.add('live-expanded');document.body.classList.add('live-lockscroll');";
const remoteSetup="const element=id=>document.getElementById(id),stage=element('stage'),video=element('video'),info=element('status');let rotation=0,peer=null,audioCtx=null,viewerToken='fixture';function exitFullscreen(){};stage.hidden=false;stage.classList.add('theater');document.body.classList.add('remote-theater');";
const lanHandlers=block(lan,'let ipLanPaused=','function liveClearTheater()')+'\n'+block(lan,'function streamChatViewport(){',"el('cinemaPeople').onclick")+"\nel('liveFullChat').onclick=()=>liveSection.classList.contains('live-chat-open')?cinemaCloseSocial():cinemaOpenSocial('chat');el('cinemaSideClose').onclick=()=>cinemaCloseSocial();ipLanBind();";
const remoteHandlers=block(viewer,'let ipRemotePaused=','let chatFingerprint=')+'\n'+block(viewer,'let chatFingerprint=','async function sendRemoteChat')+'\n'+block(viewer,'function updateVideoLayout(){','function clearTheater(){')+"\nelement('remoteFullChat').onclick=()=>showRemoteChat(element('remoteChat').hidden);element('remoteChatClose').onclick=()=>showRemoteChat(false);ipRemoteBind();";
const geometry=function(kind){
 const local=kind==='LAN',prefix=local?'ipLan':'ipRemote',get=id=>document.getElementById(id),p=id=>get(prefix+id);
 const root=get(local?'liveSection':'stage'),picture=get(local?'liveFrame':'remotePicture'),video=get(local?'liveVideo':'video'),chat=get(local?'roomSide':'remoteChat'),chatButton=get(local?'liveFullChat':'remoteFullChat'),chatClose=get(local?'cinemaSideClose':'remoteChatClose');
 const chatInput=get(local?'socialText':'remoteChatText')||chat.querySelector('input');
 let count=0;
 const check=(ok,msg)=>{if(!ok)throw new Error(kind+' '+innerWidth+'x'+innerHeight+': '+msg);count++;};
 const rect=x=>x.getBoundingClientRect(),within=(a,b)=>{const x=rect(a),y=rect(b);return x.width>0&&x.height>0&&x.left>=y.left-1&&x.right<=y.right+1&&x.top>=y.top-1&&x.bottom<=y.bottom+1;};
 const separate=(a,b)=>{const x=rect(a),y=rect(b);return x.right<=y.left+1||y.right<=x.left+1||x.bottom<=y.top+1||y.bottom<=x.top+1;};
 const visible=x=>x&&root.contains(x)&&!x.hidden&&getComputedStyle(x).display!=='none'&&rect(x).width>0;
 const controls=()=>{for(const x of [chatButton,p('Settings'),p('Pause'),p('Mute'),p('Exit')]){check(within(x,picture),x.id+' inside picture');check(rect(x).width>=43&&rect(x).height>=43,x.id+' touch target');}};
 const mode=local?'live-expanded':'theater';
 root.classList.remove(mode);
 check(getComputedStyle(p('Top')).display==='flex','reference toolbar is visible in ordinary LIVE view');
 check(getComputedStyle(p('Pause')).display!=='none','custom playback controls visible outside fullscreen');
 check(!video.controls,'native controls never replace Imperial controls');
 root.classList.add(mode);
 check(within(picture,root),'picture in surface');check(!video.controls,'native video controls suppressed');controls();
 const original=video;
 chatButton.click();
 check(visible(chat),'chat opens');check(separate(picture,chat),'chat does not overlap picture');check(within(chat,root),'chat in surface');controls();
 const wide=innerWidth>=481&&innerWidth>innerHeight;
 if(wide)check(rect(picture).right<=rect(chat).left+1,'landscape chat stays on the right');
 else check(rect(picture).bottom<=rect(chat).top+1,'portrait picture stays above chat');
 const feed=get(local?'socialFeed':'remoteChatFeed'),composer=get(local?'socialForm':'remoteChatForm');
 check(within(composer,chat),'composer stays within chat');
 const beforePicture=rect(picture),beforeComposer=rect(composer);
 for(let i=0;i<80;i++){const row=document.createElement('p');row.textContent='Mensaje de prueba '+i;feed.appendChild(row);}
 feed.scrollTop=feed.scrollHeight;
 check(feed.scrollHeight>feed.clientHeight,'message list is independently scrollable');
 check(Math.abs(rect(picture).top-beforePicture.top)<1&&Math.abs(rect(picture).height-beforePicture.height)<1,'messages do not move picture');
 check(Math.abs(rect(composer).top-beforeComposer.top)<1,'messages do not move composer');
 if(chatInput){chatInput.focus({preventScroll:true});check(Math.abs(rect(picture).top-beforePicture.top)<1,'input focus does not move picture');}
 if(!wide&&innerHeight>=600){
  // Exercise the same CSS viewport contract used when the Android keyboard opens.
  const viewport=document.documentElement;
  viewport.style.setProperty('--chat-height','340px');viewport.setAttribute('data-stream-compact','true');
  check(within(picture,root)&&within(composer,chat),'compact viewport retains both video and message input');
  check(separate(picture,chat),'compact keyboard viewport does not cover video');
  viewport.style.setProperty('--chat-height',innerHeight+'px');viewport.setAttribute('data-stream-compact','false');
 }
 feed.replaceChildren();
 if(chatInput)chatInput.value='borrador local';
 p('Settings').click();
 check(visible(chat),'settings preserve open chat');check(visible(p('Menu')),'menu opens');check(separate(chat,p('Menu')),'options never cover chat');check(within(p('Menu'),picture),'options remain inside video region');check(within(p('Menu'),root),'options in surface');controls();
 const scroll=p('Menu').querySelector('.ip-scroll');
 check(scroll.scrollWidth<=scroll.clientWidth+2,'options have no horizontal overflow');
 p('Volume').value='42';p('Volume').dispatchEvent(new Event('input'));check(Math.abs(video.volume-.42)<.001,'volume updates actual video');check(p('VolumeValue').textContent==='42%','volume label');
 p('Brightness').value='70';p('Brightness').dispatchEvent(new Event('input'));check(video.style.filter==='brightness(0.7)','local brightness');
 p('MenuChat').click();check(visible(chat)&&!visible(p('Menu')),'menu action preserves chat');
 p('Pause').click();check(visible(chat),'pause retains chat');p('Mute').click();check(visible(chat),'mute retains chat');
 picture.dispatchEvent(new MouseEvent('dblclick',{bubbles:true,cancelable:true}));check(!visible(chat),'double click closes only chat');chatButton.click();check(visible(chat),'chat can reopen after double click');
 if(chatInput)check(chatInput.value==='borrador local','draft survives panel switch');
 const escape=()=>root.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true,cancelable:true}));
 check(escape()===false&&!visible(chat),'Escape dismisses chat');
 p('Settings').click();check(document.activeElement===p('Close'),'options keyboard focus');
 check(escape()===false&&!visible(p('Menu')),'Escape dismisses options');check(document.activeElement===p('Settings'),'focus returns to settings');
 chatButton.click();chatClose.click();check(!visible(chat),'chat closes');
 p('Settings').click();p('Cinema').checked=true;p('Cinema').dispatchEvent(new Event('change'));check(root.classList.contains('ip-clean'),'cinema mode');picture.click();check(!root.classList.contains('ip-clean'),'tap restores controls');
 p('Settings').click();p('Cinema').checked=true;p('Cinema').dispatchEvent(new Event('change'));check(escape()===false&&!root.classList.contains('ip-clean'),'Escape restores cinema controls');
 check(video===original,'video DOM remains mounted');controls();
 return count;
};
const dir=fs.mkdtempSync(path.join(os.tmpdir(),'cinema-imperial-browser-'));
const dimensions=[[804,360],[640,360],[520,300],[360,800],[1280,720]];
try{
 const frames=[];
 for(const [kind,markup,setup,handlers] of [['LAN',lan,lanSetup,lanHandlers],['REMOTE',remote,remoteSetup,remoteHandlers]]){
  const clean=markup.replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'');
  const script=setup+'\n'+handlers+'\nconst testGeometry='+geometry.toString()+';\ntry{parent.postMessage({cinemaBrowser:true,kind:'+JSON.stringify(kind)+',width:innerWidth,height:innerHeight,count:testGeometry('+JSON.stringify(kind)+')}, "*")}catch(e){parent.postMessage({cinemaBrowser:true,kind:'+JSON.stringify(kind)+',width:innerWidth,height:innerHeight,error:String(e.stack||e)},"*")}';
  // Parse test source before opening the actual browser.
  new Function(script);
  const fixture=path.join(dir,kind+'.html');
  fs.writeFileSync(fixture,clean.replace('</body>','<script>try{'+script.replace(/<\/script/gi,'<\\/script')+'}catch(e){parent.postMessage({cinemaBrowser:true,kind:'+JSON.stringify(kind)+',width:innerWidth,height:innerHeight,error:String(e.stack||e)},"*")}</script></body>'));
  for(const [w,h] of dimensions)frames.push('<iframe title="'+kind+' '+w+'x'+h+'" width="'+w+'" height="'+h+'" src="'+kind+'.html"></iframe>');
 }
 const harness=path.join(dir,'index.html');
 fs.writeFileSync(harness,'<!doctype html><meta charset="utf-8"><pre id="result" data-status="pending"></pre><script>const results=[];const target='+frames.length+';addEventListener("message",e=>{if(!e.data?.cinemaBrowser)return;results.push(e.data);const out=document.getElementById("result");out.textContent=JSON.stringify(results,null,2);if(results.length===target){out.dataset.status=results.some(x=>x.error)?"fail":"pass";out.dataset.count=String(results.reduce((s,x)=>s+(x.count||0),0));}});</script>'+frames.join('\n'));
 const candidates=[process.env.CHROME_BIN,'google-chrome','chromium','chromium-browser','/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'].filter(Boolean);
 const chrome=candidates.find(bin=>spawnSync(bin,['--version'],{encoding:'utf8',timeout:5000}).status===0);
 assert(chrome,'Chromium/Chrome missing; set CHROME_BIN (no silent skip)');
 const result=spawnSync(chrome,['--headless=new','--no-sandbox','--disable-dev-shm-usage','--disable-gpu','--no-first-run','--disable-background-networking','--allow-file-access-from-files','--hide-scrollbars','--user-data-dir='+path.join(dir,'profile'),'--virtual-time-budget=10000','--dump-dom',pathToFileURL(harness).href],{encoding:'utf8',timeout:45000,maxBuffer:4*1024*1024});
 if(result.error||result.status!==0)throw Error('Browser launch failed: '+(result.error||result.stderr));
 const report=result.stdout.match(/<pre id="result"[^>]*>[\s\S]*?<\/pre>/)?.[0]||'No browser report';
 console.log(report);
 assert(report.includes('data-status="pass"'),'Imperial browser matrix failed or incomplete');
 console.log('PASS Chromium Imperial LIVE: '+frames.length+' real DOM viewports');
}finally{fs.rmSync(dir,{recursive:true,force:true});}
