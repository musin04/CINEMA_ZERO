'use strict';
// Run the actual shipped DOM and CSS in Chromium, not a layout mock.
const fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {spawn}=require('node:child_process'),assert=require('node:assert/strict');
const optionalBrowser=process.argv.includes('--if-available');
const chrome=[process.env.CHROME_BIN,'/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
 '/usr/bin/google-chrome','/usr/bin/google-chrome-stable','/usr/bin/chromium','/usr/bin/chromium-browser'].filter(Boolean).find(p=>fs.existsSync(p));
if(!chrome){
 if(optionalBrowser){console.log('SKIP responsive geometry: Chromium is not installed');process.exit(0)}
 throw Error('Chromium is required for responsive geometry');
}
const source=fs.readFileSync('app/src/main/assets/watch.html','utf8')
 .replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'')
 .replace(/__ROOM_TITLE__/g,'Pantalla compartida');
const fixture=JSON.stringify(source).replace(/</g,'\\u003c');
const remoteFixture=JSON.stringify(fs.readFileSync('remote/watch/index.html','utf8').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'')).replace(/</g,'\\u003c');
const temp=fs.mkdtempSync(path.join(os.tmpdir(),'cinema-layout-'));
const html='<!doctype html><meta charset="utf-8"><pre id="result">PENDING</pre><script>'+
 'const fixture='+fixture+';const remoteFixture='+remoteFixture+';('+function(){
 const widths=[280,320,360,393,430,620,768,844,1024,1440,1648,1672,1920];
 const result=document.getElementById('result'),failures=[],checks=[];
 const inside=(a,b)=>a.left>=b.left-1&&a.right<=b.right+1&&a.top>=b.top-1&&a.bottom<=b.bottom+1;
 const overlap=(a,b)=>Math.min(a.right,b.right)-Math.max(a.left,b.left)>1&&Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top)>1;
 async function check(width,playing,longTitle){
  const iframe=document.createElement('iframe');
  iframe.style.cssText='display:block;border:0;width:'+width+'px;height:850px';
  const loaded=new Promise(resolve=>iframe.onload=resolve);
  iframe.srcdoc=fixture;document.body.appendChild(iframe);await loaded;
  const doc=iframe.contentDocument,win=iframe.contentWindow,e=id=>doc.getElementById(id);
  const guard=(ok,message)=>{if(!ok)failures.push(width+'px '+(playing?'playing':'paused')+' '+message)};
  const stage=e('stage'),controls=e('cinemaDock').querySelector('.controls');
  for(const id of ['accessGate','activateCard','overlay','liveStandby','liveSection','companionIntro','infoDashboard','infoBack','statsSection','diagPanel','diagLauncher','infoDetails'])e(id).hidden=true;
  for(const id of ['socialSection','queueSection','roomPeople'])e(id).classList.add('cz-not-current');
  e('cinemaSourceTitle').textContent=longTitle?'Una película con un título extraordinariamente largo que no debe recortarse ni solaparse con los botones':'Pantalla compartida';
  e('cinemaPeopleCount').textContent='12';
  e('cinemaResolution').hidden=false;e('cinemaResolution').textContent='1080p';
  e('statusText').textContent='Vídeo terminado. Puedes repetirlo cuando quieras. No se inicia solo.';
  stage.classList.toggle('cinema-pause-visible',playing);
  const rect=node=>node.getBoundingClientRect();
  const shown=node=>win.getComputedStyle(node).display!=='none'&&node.getClientRects().length>0;
  const shell=rect(stage),head=rect(stage.querySelector('.stage-head')),dock=rect(controls),screen=rect(e('screen'));
  const actions=['cinemaDevices','cinemaPeople','cinemaChat','cinemaSettings'].map(e);
  const main=['back',playing?'pause':'play','forward','sound','sync','full'].map(e);
  const title=rect(e('cinemaSourceTitle')),privacy=rect(stage.querySelector('.privacy-chip'));
  guard(win.innerWidth===width,'fixture viewport incorrect: '+win.innerWidth);
  guard(inside(head,shell)&&inside(dock,shell)&&inside(screen,shell),'header, screen or transport exceeds player card');
  guard(!overlap(title,privacy),'title overlaps privacy badge');
  guard(!shown(doc.querySelector('.hero')),'duplicate page title still visible');
  guard(!shown(e('cinemaTheaterSettings')),'immersive settings leaks into normal transport');
  guard(!shown(e(playing?'play':'pause')),'both play/pause visible');
  for(const button of actions){
   const b=rect(button);
   guard(shown(button)&&inside(b,head)&&b.width>=43&&b.height>=43,'invalid action '+button.id);
   guard(!overlap(b,title)&&!overlap(b,privacy),'action overlaps title/privacy: '+button.id);
  }
  for(const button of main){
   const b=rect(button);
   guard(shown(button)&&inside(b,dock)&&b.width>=43&&b.height>=43,'invalid transport '+button.id);
  }
  // The number and arrow must be a single vector, centered on the same axis.
  for(const id of ['back','forward']){
   const button=e(id);
   for(const seconds of ['5','10','30']){
    button.setAttribute('data-seconds',seconds);
    const pseudo=win.getComputedStyle(button,'::before');
    const mask=pseudo.maskImage||pseudo.webkitMaskImage;
    const decoded=decodeURIComponent(mask);
    guard(decoded.includes('viewBox="0 0 36 36"')&&decoded.includes('stroke-width="1.85"')&&decoded.includes('A13 13'),'skip vector missing integrated digits '+id+' '+seconds);
    guard(pseudo.width==='36px'&&pseudo.height==='36px','skip vector must remain square '+id);
    guard(Math.abs(parseFloat(pseudo.left)-button.clientWidth/2)<=1&&Math.abs(parseFloat(pseudo.top)-button.clientHeight/2)<=1,'skip vector not centered '+id);
    guard(win.getComputedStyle(button).fontSize==='0px','separate numeral can interfere '+id);
   }
   button.setAttribute('data-seconds','10');
  }
  // New ecosystem widgets must remain readable and within the actual viewport.
  const compass=e('cinemaCompass');compass.open=true;e('compassCompanion').hidden=false;
  const compassRect=rect(compass);
  guard(inside(rect(e('compassRepair')),compassRect)&&inside(rect(e('compassCompanion')),compassRect),'Compass buttons clipped');
  guard(rect(e('compassRepair')).height>=43&&rect(e('compassCompanion')).height>=43,'Compass targets too small');
  guard(compassRect.left>=-1&&compassRect.right<=width+1,'Compass exceeds viewport');
  compass.open=false;
  const ecosystem=e('imperialEcosystem'),ecosystemRect=rect(ecosystem);
  for(const card of ecosystem.querySelectorAll('button')){const b=rect(card);guard(inside(b,ecosystemRect)&&b.width>=43&&b.height>=43,'ecosystem action clipped '+card.id)}
  guard(rect(e('imperialDiagnostics')).height>=43,'intelligence action too small');
  const panel=rect(e('imperialStatusPanel'));
  guard(inside(rect(e('imperialIntelligence')),panel)&&inside(rect(e('cinemaCompass')),panel),'health card clipped');
  if(width>=1600){const intro=rect(e('imperialIntroduction'));guard(panel.left>=shell.right-1,'wide health column overlaps player');guard(intro.right<=shell.left+1&&intro.width/width>=.14&&intro.width/width<=.19,'reference intro proportions');guard(shell.width/width>=.43&&shell.width/width<=.51,'reference player proportions');for(const b of e('imperialIntroduction').querySelectorAll('button'))guard(inside(rect(b),intro)&&rect(b).height>=43,'intro button clipped '+b.id);const local=e('imperialLocalTools');guard(shown(local)&&inside(rect(e('imperialInlineCC')),shell),'local tools clipped');guard(!overlap(rect(e('imperialInlineCC')),dock)&&!overlap(rect(e('imperialInlineVolume')),dock),'inline local controls overlap transport');}else guard(!shown(e('imperialIntroduction')),'desktop intro leaks into compact viewport');
  if(width>=1180){const rail=rect(e('imperialRail'));guard(inside(rail,shell)&&!overlap(rail,screen),'tool rail overlaps video');for(const button of e('imperialRail').querySelectorAll('button'))guard(rect(button).height>=43,'tool rail target too small');}
  // The docked social panel must be tested with actual long user content, not only empty shells.
  if(width>=1000){
   const sidebar=e('roomSide'),social=e('socialSection'),feed=e('socialFeed');
   sidebar.dataset.pane='chat';
   const message=doc.createElement('div');message.className='social-message';
   const meta=doc.createElement('div');meta.className='social-message-meta';meta.textContent='NombreMuyLargoDeUnParticipante';
   const body=doc.createElement('div');body.className='social-message-body';body.textContent='MensajeSinEspacios'.repeat(12);
   message.append(meta,body);feed.replaceChildren(message);
   const side=rect(sidebar);
   guard(shown(social)&&inside(rect(feed),side),'desktop chat feed missing or clipped');
   guard(feed.scrollWidth<=feed.clientWidth+1,'desktop chat has horizontal overflow');
   guard(shown(e('socialForm'))&&inside(rect(e('socialSend')),side),'desktop send action clipped');
   e('socialCatchUp').hidden=false;e('socialCatchUp').textContent='↓ 99+ nuevos · Ir al final';
   guard(inside(rect(e('socialCatchUp')),rect(sidebar))&&rect(e('socialCatchUp')).height>=43,'catch-up action clipped');e('socialCatchUp').hidden=true;
   for(const id of ['sideChat','sidePeople','sideMoments','sideQueue'])guard(shown(e(id))&&inside(rect(e(id)),side)&&rect(e(id)).height>=43,'desktop tab clipped '+id);
   if(width>=1600){
    guard(side.left>=shell.right-1&&side.right<=panel.left+1,'reference social column overlaps adjacent panels');
    guard(side.width/width>=.10&&side.width/width<=.17,'reference social column proportions');
   }
   sidebar.dataset.pane='moments';e('cinemaMoments').open=true;
   guard(shown(e('cinemaMoments'))&&shown(e('socialStatus'))&&!shown(e('socialForm')),'desktop moments feedback hidden or chat leaks');
   sidebar.dataset.pane='people';guard(shown(e('roomPeople'))&&!shown(social),'desktop people tab not isolated');
   sidebar.dataset.pane='queue';guard(shown(e('queueSection'))&&!shown(e('roomPeople')),'desktop queue tab not isolated');
   sidebar.dataset.pane='chat';
  }
  const both=[...actions,...main];
  for(let i=0;i<both.length;i++)for(let j=i+1;j<both.length;j++)guard(!overlap(rect(both[i]),rect(both[j])),'overlapping touch targets '+both[i].id+' / '+both[j].id);
  if(dock.width>=284&&width>300){
   const center=rect(main[0]).top+rect(main[0]).height/2;
   for(const button of main){const b=rect(button);guard(Math.abs(b.top+b.height/2-center)<=2,'transport wraps unexpectedly: '+button.id)}
  }
  guard(shell.left>=-1&&shell.right<=width+1,'card extends beyond viewport');
  checks.push(width+'px '+(playing?'playing':'paused')+(longTitle?' long title':''));
  if(playing){
   // Test both the CSS fullscreen fallback and LIVE portrait capture from
   // the same real document, not a separate approximation of the markup.
   if(width>=768)iframe.style.height='420px';
   doc.body.classList.add('theater-open');stage.classList.add('controls-visible');
   stage.style.setProperty('--cinema-source-aspect','1.777778');
   const theater=rect(stage),theaterHead=rect(stage.querySelector('.stage-head'));
   const theaterDock=rect(controls),theaterScreen=rect(e('screen'));
   const rail=rect(e('controlReveal'));
   const headerTitle=rect(e('cinemaSourceTitle'));
   const headerPrivacy=rect(stage.querySelector('.privacy-chip'));
   const centered=['cinemaCenterBack','cinemaCenterPlay','cinemaCenterForward'].map(e);
   const secondary=['sound','sync','fitMode','dockPin','dockLock','theaterExit'].map(e);
   guard(inside(theaterHead,theater),'fullscreen header outside viewport');
   for(const button of actions){
    const r=rect(button);
    guard(shown(button)&&inside(r,theaterHead),'fullscreen header action clipped: '+button.id);
    guard(!overlap(r,headerTitle)&&!overlap(r,headerPrivacy)&&!overlap(r,rail),'fullscreen action overlaps title or rail: '+button.id);
   }
   for(const button of centered)guard(shown(button)&&inside(rect(button),theaterScreen),'fullscreen center action clipped: '+button.id);
   for(const button of secondary)guard(shown(button)&&inside(rect(button),theaterDock),'fullscreen secondary action clipped: '+button.id);
   for(const id of ['back','play','pause','forward','cinemaTheaterSettings'])guard(!shown(e(id)),'duplicated fullscreen action '+id);
   if(width<=620){
    const media=rect(stage.querySelector('.stage-media')),toolbar=rect(e('cinemaDock'));
    guard(Math.abs(media.bottom-toolbar.top)<=4,'portrait video and timeline detached');
   }
   {
    const savedHeight=iframe.style.height;
    if(width<560)iframe.style.height='720px';else if(width<=844)iframe.style.height='360px';
    const dialog=e('cinemaSocialSheet'),panel=e('roomSide'),anchor=e('cinemaSocialAnchor');
    doc.body.classList.add('cinema-social-open');panel.dataset.pane='chat';dialog.appendChild(panel);dialog.show();
    const landscape=win.innerWidth>=560&&win.innerWidth>win.innerHeight;
    const pane=rect(dialog),viewport={left:0,top:0,right:width,bottom:win.innerHeight};
    const picture=rect(e('screen')),playerDock=rect(e('cinemaDock'));
    guard(inside(pane,viewport),'split chat outside viewport');
    guard(!dialog.matches(':modal'),'split chat blocks playback');
    guard(picture.width>80&&picture.height>40&&inside(picture,viewport),'split picture collapsed '+JSON.stringify(picture.toJSON()));
    guard(!overlap(pane,picture)&&!overlap(pane,playerDock),'chat covers video or transport');
    guard(landscape?picture.right<=pane.left+1:picture.bottom<=pane.top+1,'incorrect split orientation');
    for(const id of ['cinemaSideClose','cinemaSidePlay','socialText','socialSend']){const r=rect(e(id));guard(shown(e(id))&&inside(r,pane)&&r.height>=43,'chat action clipped '+id)}
    guard(!overlap(rect(e('cinemaSideClose')),rect(e('cinemaSidePlay'))),'chat controls overlap');
    const feed=e('socialFeed');
    for(let i=0;i<35;i++){const m=doc.createElement('div');m.className='social-message';m.textContent='Nombre largo · Mensaje de prueba '+i+' '+('texto '.repeat(20));feed.appendChild(m)}
    const inputBefore=rect(e('socialText'));feed.scrollTop=feed.scrollHeight;
    guard(feed.scrollHeight>feed.clientHeight&&feed.clientHeight>0,'message feed is not independently scrollable');
    guard(Math.abs(rect(e('socialText')).top-inputBefore.top)<1,'scroll moved composer');
    guard(inside(rect(e('socialText')),pane),'composer outside split after long history');
    for(const id of ['cinemaCenterBack','cinemaCenterPlay','cinemaCenterForward','controlReveal']){
     const r=rect(e(id));guard(shown(e(id))&&!overlap(r,pane)&&inside(r,viewport),'split player control clipped '+id);
    }
    const tab=e('sideMoments');guard(win.getComputedStyle(tab).whiteSpace==='nowrap','Moments label splits in the middle');
    panel.dataset.pane='moments';e('cinemaMoments').open=true;guard(shown(e('cinemaMoments'))&&shown(e('socialStatus'))&&!shown(e('socialForm')),'Moments tab loses feedback or leaks chat');
    panel.dataset.pane='people';guard(shown(e('roomPeople'))&&!shown(e('socialSection')),'split people missing');
    panel.dataset.pane='queue';guard(shown(e('queueSection'))&&!shown(e('socialSection')),'split queue missing');
    panel.dataset.pane='chat';guard(shown(e('socialForm'))&&!shown(e('cinemaMoments')),'chat leaks Moments');
    // Simulate reduced visual viewport while the keyboard is present.
    if(width<=430){
     doc.body.classList.add('cinema-chat-keyboard');stage.style.setProperty('--cinema-visible-height','300px');
     const shortPane=rect(dialog),shortVideo=rect(e('screen'));
     guard(!overlap(shortPane,shortVideo)&&shortVideo.height>40,'keyboard hides the picture '+JSON.stringify({video:shortVideo.toJSON(),pane:shortPane.toJSON()}));
     guard(inside(rect(e('cinemaSidePlay')),shortPane),'keyboard hides room playback toggle');
     guard(inside(rect(e('socialSend')),shortPane),'keyboard hides send button');
     stage.style.removeProperty('--cinema-visible-height');doc.body.classList.remove('cinema-chat-keyboard');
    }
    dialog.close();anchor.parentNode.insertBefore(panel,anchor.nextSibling);doc.body.classList.remove('cinema-social-open');
    guard(rect(e('screen')).width>=picture.width-1,'closing chat fails to restore picture');
    checks.push(width+'px non-overlapping room split');
    iframe.style.height=savedHeight;
   }
   checks.push(width+'px theater');
   doc.body.classList.remove('theater-open');stage.classList.remove('controls-visible');
   stage.classList.add('cz-not-current');e('roomMain').classList.remove('pro-player');
   e('watchShortcuts').classList.add('cz-not-current');e('imperialStatusPanel').classList.add('cz-not-current');e('imperialIntroduction').classList.add('cz-not-current');
   guard(!shown(e('watchShortcuts'))&&!shown(e('imperialStatusPanel')),'player-only panels leaked into LIVE');
   const live=e('liveSection');live.hidden=false;live.classList.remove('cz-not-current');
   const frame=e('liveFrame');frame.hidden=false;e('liveVideo').hidden=false;e('liveLeave').hidden=false;
   frame.style.aspectRatio='720/1608';frame.style.setProperty('--live-aspect',String(720/1608));
   const options=e('liveViewOptions');options.open=false;
   const box=rect(live),picture=rect(frame);
   guard(inside(picture,box),'portrait LIVE frame outside card');
   guard(Math.abs(picture.width/picture.height-720/1608)<.03,'LIVE portrait aspect distorted');
   guard(picture.height<=Math.min(win.innerHeight*.52,500)+2,'LIVE portrait consumes too much height');
   for(const id of ['liveJoin','liveFullscreen','liveLeave']){
    const b=rect(e(id));guard(shown(e(id))&&inside(b,box)&&b.width>=43&&b.height>=43,'invalid LIVE main action '+id);
   }
   options.open=true;
   const expanded=rect(live);
   const liveActions=['liveLandscape','liveRotate','liveFit','livePip','liveRetry'].map(e);
   for(const button of liveActions){const b=rect(button);guard(shown(button)&&inside(b,expanded)&&b.width>=43&&b.height>=43,'LIVE options clipped: '+button.id)}
   for(let i=0;i<liveActions.length;i++)for(let j=i+1;j<liveActions.length;j++)guard(!overlap(rect(liveActions[i]),rect(liveActions[j])),'LIVE controls overlap');
   checks.push(width+'px live portrait');
  }
  iframe.remove();
 }
 async function checkRemote(width){
  const frame=document.createElement('iframe');frame.style.cssText='display:block;border:0;width:'+width+'px;height:'+(width>=768?420:850)+'px';
  const loaded=new Promise(resolve=>frame.onload=resolve);frame.srcdoc=remoteFixture;document.body.appendChild(frame);await loaded;
  const d=frame.contentDocument,e=id=>d.getElementById(id),rect=node=>node.getBoundingClientRect();
  const guard=(ok,message)=>{if(!ok)failures.push('remote '+width+'px '+message)};
  const withinX=r=>r.left>=-1&&r.right<=width+1;
  e('gateStatus').textContent='No hay señal temporalmente. Comprueba el PIN y vuelve a intentar la conexión.';
  for(const id of ['gate','pin','join','gateStatus'])guard(withinX(rect(e(id)))&&rect(e(id)).width>0,'gate clipped '+id);
  guard(rect(e('join')).height>=43,'PIN action too small');
  e('gate').hidden=true;e('stage').hidden=false;e('actions').hidden=false;e('advancedMenu').open=true;
  for(const id of ['stage','actions','activate','fullscreen','disconnect','landscape','rotate','fit','pip','reconnect']){
   const r=rect(e(id));guard(withinX(r)&&r.height>=43,'receiver control clipped '+id);
  }
  const actions=['activate','fullscreen','disconnect'].map(id=>rect(e(id)));
  for(let i=0;i<actions.length;i++)for(let j=i+1;j<actions.length;j++)guard(!overlap(actions[i],actions[j]),'receiver actions overlap');
  e('stage').classList.add('theater');
  guard(inside(rect(e('exitScreen')),rect(e('stage'))),'fullscreen exit clipped');
  guard(!overlap(rect(e('exitScreen')),rect(e('status'))),'fullscreen status overlaps exit');
  e('remoteChat').hidden=false;e('stage').classList.add('chat-open');
  const chat=rect(e('remoteChat')),picture=rect(e('remotePicture'));
  guard(inside(chat,rect(e('stage')))&&inside(picture,rect(e('stage')))&&!overlap(chat,picture),'fullscreen chat must share space without covering video');
  guard(rect(e('remoteChatSend')).height>=43&&rect(e('remoteChatClose')).height>=43,'chat targets too small');
  guard(withinX(rect(e('remoteChatText')))&&withinX(rect(e('remoteChatSend'))),'chat composer exceeds viewport');
  checks.push('remote '+width+'px');frame.remove();
 }
 async function checkDialogs(width){
  const iframe=document.createElement('iframe');iframe.style.cssText='display:block;border:0;width:'+width+'px;height:320px';
  const loaded=new Promise(resolve=>iframe.onload=resolve);iframe.srcdoc=fixture;document.body.appendChild(iframe);await loaded;
  const doc=iframe.contentDocument,win=iframe.contentWindow,e=id=>doc.getElementById(id),rect=node=>node.getBoundingClientRect();
  const viewport={left:0,top:0,right:width,bottom:win.innerHeight};
  const guard=(ok,message)=>{if(!ok)failures.push('short dialogs '+width+'px '+message)};
  const gate=e('accessGate'),panel=gate.querySelector('.gate-panel');
  e('pinMessage').textContent='No se pudo confirmar la conexión. Comprueba el PIN, la red y vuelve a intentar el acceso privado a tu sala.';
  guard(inside(rect(panel),viewport),'access panel extends beyond short viewport');
  for(const id of ['pinInput','enterRoom']){const b=rect(e(id));guard(b.left>=rect(panel).left-1&&b.right<=rect(panel).right+1&&b.height>=43,'access target clipped '+id)}
  guard(panel.scrollWidth<=panel.clientWidth+1,'access form has horizontal overflow');
  if(panel.scrollHeight>panel.clientHeight){panel.scrollTop=panel.scrollHeight;guard(rect(e('pinMessage')).bottom<=rect(panel).bottom+1,'access feedback cannot scroll into view')}
  gate.hidden=true;
  const settings=e('cinemaSettingsSheet');settings.showModal();
  guard(inside(rect(settings),viewport),'settings exceeds short viewport');
  guard(inside(rect(e('cinemaSettingsClose')),rect(settings)),'settings close clipped');
  guard(settings.scrollWidth<=settings.clientWidth+1,'settings horizontal overflow');
  settings.close();
  const confirm=e('referenceConfirm');e('referenceConfirmTitle').textContent='¿Eliminar este contenido de la cola?';e('referenceConfirmMessage').textContent='La operación afecta solamente al contenido de esta sesión. '.repeat(6);confirm.showModal();
  guard(inside(rect(confirm),viewport),'confirmation exceeds short viewport');
  guard(confirm.scrollWidth<=confirm.clientWidth+1,'confirmation horizontal overflow');
  for(const button of confirm.querySelectorAll('.confirm-actions button'))guard(rect(button).height>=43,'confirmation action too small');
  confirm.close();iframe.remove();checks.push(width+'px short dialogs');
 }
 (async()=>{
  for(const width of widths){await check(width,false,false);await check(width,true,true);await checkRemote(width);await checkDialogs(width)}
  result.textContent=failures.length?'FAIL '+failures.join(' | '):'PASS '+checks.length+' responsive layouts: '+checks.join(', ');
 })().catch(error=>{result.textContent='FAIL '+String(error.stack||error)});
}.toString()+')();</script>';
// A headless browser can finish the page but hang while shutting down on macOS.
// Redirect output to files instead of inherited pipes, bound the whole process
// group, and distinguish infrastructure failures from real layout assertions.
function runBrowser(args,timeout,stdout,stderr){
 return new Promise(resolve=>{
  let child,timer,settled=false;
  const group=process.platform!=='win32';
  const finish=result=>{if(settled)return;settled=true;clearTimeout(timer);resolve(result)};
  try{
   child=spawn(chrome,args,{detached:group,stdio:['ignore',stdout,stderr],windowsHide:true});
  }catch(error){finish({error});return}
  child.once('error',error=>finish({error}));
  child.once('exit',(code,signal)=>finish({code,signal}));
  timer=setTimeout(()=>{
   try{if(group&&child.pid)process.kill(-child.pid,'SIGKILL');else child.kill('SIGKILL')}catch(error){
    if(error.code!=='ESRCH')console.warn('Chrome cleanup:',error.message);
   }
   finish({timedOut:true});
  },timeout);
 });
}
async function main(){
 const file=path.join(temp,'geometry.html'),outFile=path.join(temp,'chrome.stdout'),errFile=path.join(temp,'chrome.stderr');
 fs.writeFileSync(file,html);
 const stdout=fs.openSync(outFile,'w'),stderr=fs.openSync(errFile,'w');
 let run;
 try{
  run=await runBrowser(['--headless=new','--no-sandbox','--disable-gpu','--disable-dev-shm-usage',
   '--no-first-run','--disable-background-networking','--user-data-dir='+path.join(temp,'profile'),
   '--virtual-time-budget=15000','--dump-dom','file://'+file],
   process.platform==='darwin'?60000:45000,stdout,stderr);
 }finally{fs.closeSync(stdout);fs.closeSync(stderr)}
 const output=fs.readFileSync(outFile,'utf8');
 const diagnostics=fs.readFileSync(errFile,'utf8').slice(-1500);
 const marker=output.match(/<pre id="result">([^<]+)<\/pre>/);
 // Never turn a failed or incomplete layout assertion into a passing test.
 if(marker&&marker[1].startsWith('FAIL '))throw Error(marker[1]);
 if(marker&&marker[1].startsWith('PASS ')){
  assert(/^PASS 91 responsive layouts:/.test(marker[1]),'Incomplete responsive matrix: '+marker[1]);
  console.log(marker[1]);
  if(run.timedOut)console.warn('Chrome shutdown timed out after reporting all 91 passing layouts.');
  return;
 }
 if(optionalBrowser&&(run.timedOut||run.error||run.signal)){
  console.warn('SKIP responsive geometry: browser infrastructure unavailable; visual result NOT verified on this runner. Strict Linux CI remains required.');
  if(run.error)console.warn(run.error.message);
  if(run.timedOut)console.warn('Headless Chrome exceeded its process deadline.');
  if(diagnostics)console.warn(diagnostics);
  return;
 }
 throw Error('Chromium did not complete the responsive matrix: '+JSON.stringify(run)+' '+(marker?marker[1]:'no result')+' '+diagnostics);
}
main().catch(error=>{console.error(error);process.exitCode=1})
 .finally(()=>fs.rmSync(temp,{recursive:true,force:true}));
