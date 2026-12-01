'use strict';
// Unlike player-responsive, this executes the original scripts and genuine
// authenticated HTTP room, not hand-applied CSS states.
const assert=require('node:assert/strict'),fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {spawn}=require('node:child_process');
const {setTimeout:delay}=require('node:timers/promises');
const chrome=[process.env.CHROME_BIN,'/Applications/Google Chrome.app/Contents/MacOS/Google Chrome','/usr/bin/google-chrome','/usr/bin/google-chrome-stable','/usr/bin/chromium','/usr/bin/chromium-browser'].filter(Boolean).find(p=>fs.existsSync(p));
const engine=process.env.CINEMA_BROWSER_ENGINE||'chromium-cdp';
assert(['chromium-cdp','firefox','webkit'].includes(engine),'Unknown LAN browser engine');
if(engine==='chromium-cdp')assert(chrome,'Chromium required for LAN browser integration');
const playwright=engine==='chromium-cdp'?null:require(process.env.CINEMA_PLAYWRIGHT_MODULE||'playwright');
const classes=process.argv[2]||'.test-classes';
async function until(fn,label,timeout=20000){
 const deadline=Date.now()+timeout;
 while(Date.now()<deadline){const result=await fn();if(result)return result;await delay(100);}
 throw Error('Timed out: '+label);
}
async function run(){
 const {terminateBrowser,removeBrowserProfile}=await import('../remote/test/browser-cleanup.mjs');
 const temp=fs.mkdtempSync(path.join(os.tmpdir(),'cinema-lan-e2e-'));
 const java=spawn('java',['-ea','-cp',classes,'LanBrowserFixture'],{stdio:['pipe','pipe','inherit']});
 let output='',browser,ws,pwBrowser,page,sequence=0;
 const pending=new Map();
 java.stdout.on('data',data=>{output+=data.toString();});
 function cdp(method,params={}){
  return new Promise((resolve,reject)=>{
   const id=++sequence,timer=setTimeout(()=>{pending.delete(id);reject(Error('CDP timeout '+method));},12000);
   pending.set(id,{resolve,reject,timer});ws.send(JSON.stringify({id,method,params}));
  });
 }
 async function ev(expression){
  if(page)return page.evaluate(expression);
  const r=await cdp('Runtime.evaluate',{expression,awaitPromise:true,returnByValue:true,userGesture:true});
  if(r.exceptionDetails)throw Error('LAN page script failed');
  return r.result.value;
 }
 try{
  const url=await until(()=>{if(java.exitCode!==null)throw Error('LAN fixture exited');return output.match(/^READY (http:[^\r\n]+)$/m)?.[1];},'real room HTTP server');
  const inviteUrl=new URL(url),pin=new URLSearchParams(inviteUrl.hash.slice(1)).get('pin');
  assert(/^\d{6}$/.test(pin||''),'fixture invitation must include PIN');
  const gateParams=new URLSearchParams(inviteUrl.hash.slice(1));gateParams.delete('pin');
  inviteUrl.hash=gateParams.toString();const gateUrl=inviteUrl.href;
  if(!playwright){
  browser=spawn(chrome,['--headless=new','--no-sandbox','--disable-dev-shm-usage','--disable-gpu','--disable-background-networking','--no-first-run','--no-default-browser-check','--remote-debugging-port=0','--remote-debugging-address=127.0.0.1','--user-data-dir='+temp,'about:blank'],{stdio:'ignore'});
  const port=await until(()=>{if(browser.exitCode!==null)throw Error('Chromium exited');try{return fs.readFileSync(path.join(temp,'DevToolsActivePort'),'utf8').split('\n')[0]}catch{return null}},'Chromium DevTools');
  const pages=await (await fetch('http://127.0.0.1:'+port+'/json/list')).json();
  ws=new WebSocket(pages.find(p=>p.type==='page').webSocketDebuggerUrl);
  await new Promise((resolve,reject)=>{ws.addEventListener('open',resolve,{once:true});ws.addEventListener('error',reject,{once:true});});
  ws.addEventListener('message',e=>{const m=JSON.parse(e.data),p=pending.get(m.id);if(!p)return;pending.delete(m.id);clearTimeout(p.timer);if(m.error)p.reject(Error(m.error.message));else p.resolve(m.result);});
  await cdp('Page.enable');
  await cdp('Emulation.setDeviceMetricsOverride',{width:844,height:390,deviceScaleFactor:1,mobile:false});
  await cdp('Page.navigate',{url:gateUrl});
  }else{
   pwBrowser=await playwright[engine].launch({headless:true});
   page=await pwBrowser.newPage({viewport:{width:844,height:390}});
   await page.goto(gateUrl);
  }
  await until(()=>ev('document.readyState==="complete" && !!document.getElementById("enterRoom")'),'LAN viewer loaded');
  assert(await ev('!document.getElementById("accessGate").hidden && document.getElementById("authorizedRoom").inert'),'private gate must isolate the background from keyboard and accessibility navigation');

  // Exercise live CSS, including dynamically changed system preference.
  // Never simulate reduced motion with a test-only CSS class.
  const emulateMotion=async value=>{
   if(page)await page.emulateMedia({reducedMotion:value});
   else await cdp('Emulation.setEmulatedMedia',{features:[{name:'prefers-reduced-motion',value}]});
   assert(await ev('matchMedia("(prefers-reduced-motion: '+value+')").matches'),'media preference not applied');
  };
  await emulateMotion('no-preference');
  assert.equal(await ev('getComputedStyle(document.querySelector("#accessGate .gate-panel")).animationName'),'imperial-motion-enter','LAN gate entry');
  await emulateMotion('reduce');
  assert.equal(await ev('getComputedStyle(document.querySelector("#accessGate .gate-panel")).animationName'),'none','reduced LAN gate');
  assert.equal(await ev('getComputedStyle(document.getElementById("enterRoom")).transitionDuration'),'0s','reduced LAN press');
  await emulateMotion('no-preference');
  await ev('document.body.classList.add("tv-mode")');
  try{
   assert.notEqual(await ev('getComputedStyle(document.querySelector("#accessGate .gate-panel")).animationName'),'imperial-motion-enter','TV mode must not use new decorative motion');
  }finally{await ev('document.body.classList.remove("tv-mode")')}
  await ev('document.getElementById("pinInput").focus();document.getElementById("pinInput").dispatchEvent(new KeyboardEvent("keydown",{key:"Tab",bubbles:true,cancelable:true}))');
  assert.equal(await ev('document.activeElement.id'),'enterRoom','PIN gate forward Tab');
  await ev('document.getElementById("enterRoom").dispatchEvent(new KeyboardEvent("keydown",{key:"Tab",bubbles:true,cancelable:true}))');
  assert.equal(await ev('document.activeElement.id'),'pinInput','PIN gate wraps without escaping');
  await ev('document.getElementById("pinInput").value='+JSON.stringify(pin)+';document.getElementById("enterRoom").click()');
  await until(()=>ev('document.getElementById("accessGate").hidden && typeof roomAuthorized!=="undefined" && roomAuthorized'),'actual PIN authorization');
  assert(await ev('!document.getElementById("authorizedRoom").inert'),'authorized room must restore keyboard access');
  const unlabeled=await ev('('+function(){
    return Array.from(document.querySelectorAll('input:not([type=hidden]),select,textarea')).filter(node=>{
      return !node.getAttribute('aria-label')&&!node.getAttribute('aria-labelledby')&&!Array.from(node.labels||[]).some(label=>label.textContent.trim());
    }).map(node=>node.id||node.tagName);
  }.toString()+')()');
  assert.equal(unlabeled.length,0,'Every form control must have a programmatic label: '+unlabeled.join(','));
  for(const [key,expected] of [['ArrowRight','czTabParty'],['ArrowRight','czTabLive'],['End','czTabInfo'],['Home','czTabPlayer']]){
   const active=await ev('document.querySelector("#czNav [aria-selected=true]").id');
   if(page){await page.locator('#'+active).focus();await page.keyboard.press(key);}
   else await ev('(()=>{const active=document.getElementById('+JSON.stringify(active)+');active.focus();active.dispatchEvent(new KeyboardEvent("keydown",{key:'+JSON.stringify(key)+',bubbles:true,cancelable:true}));})()');
   assert.equal(await ev('document.querySelector("#czNav [aria-selected=true]").id'),expected,'Keyboard navigation');
   assert.equal(await ev('document.activeElement.id'),expected,'Keyboard focus follows selected tab');
  }
  for(const [width,height,landscape] of [[844,390,true],[393,720,false]]){
   if(page)await page.setViewportSize({width,height});
   else await cdp('Emulation.setDeviceMetricsOverride',{width,height,deviceScaleFactor:1,mobile:false});
   await ev('document.getElementById("cinemaChat").click()');
   await until(()=>ev('document.getElementById("cinemaSocialSheet").open && document.body.classList.contains("cinema-social-open")'),'real chat open handler');
   const geometry=await ev('('+function(){
     const p=document.getElementById('screen').getBoundingClientRect(),c=document.getElementById('cinemaSocialSheet').getBoundingClientRect();
     const overlap=Math.min(p.right,c.right)-Math.max(p.left,c.left)>1&&Math.min(p.bottom,c.bottom)-Math.max(p.top,c.top)>1;
     return {overlap,side:p.right<=c.left+1,below:p.bottom<=c.top+1,video:p.width>40&&p.height>40,modal:document.getElementById('cinemaSocialSheet').matches(':modal')};
   }.toString()+')()');
   assert(geometry.video&&!geometry.overlap&&!geometry.modal&&(landscape?geometry.side:geometry.below),'real chat geometry regression '+width);
   const chatStyles=await ev('('+function(){
     const style=selector=>getComputedStyle(document.querySelector('#cinemaSocialSheet '+selector));
     return [style('.cinema-side-heading').display,style('.cinema-side-heading').paddingLeft,
       style('#socialForm>div').columnGap,style('#socialStatus').marginTop,style('#socialStatus').fontSize];
   }.toString()+')()');
   assert.deepEqual(chatStyles,['flex','8px','5px','0px','11px'],'chat cascade at '+width+'px');
   assert.equal(await ev('getComputedStyle(document.getElementById("cinemaSocialSheet")).animationName'),'imperial-motion-enter','chat motion must not change its geometry');
   await emulateMotion('reduce');
   assert.equal(await ev('getComputedStyle(document.getElementById("cinemaSocialSheet")).animationName'),'none','reduced chat motion');
   assert(await ev('document.getElementById("cinemaSocialSheet").open'),'changing motion preference must not close chat');
   await emulateMotion('no-preference');
   if(landscape){
    await ev('document.getElementById("socialText").value="LAN chat integration";document.getElementById("socialForm").requestSubmit()');
    await until(()=>ev('document.getElementById("socialFeed").textContent.includes("LAN chat integration")'),'real authenticated chat delivery');
   }
   await ev('document.getElementById("cinemaSideClose").click()');
   assert(await ev('!document.getElementById("cinemaSocialSheet").open && !document.body.classList.contains("cinema-social-open") && document.getElementById("cinemaChat").getAttribute("aria-expanded")==="false"'),'real close handler');
  }
 }finally{
  if(pwBrowser)await pwBrowser.close();
  if(ws?.readyState===WebSocket.OPEN)ws.close();
  for(const p of pending.values()){clearTimeout(p.timer);p.reject(Error('Browser closed'));}
  java.stdin.end();
  try{await terminateBrowser(browser);}finally{java.kill();await removeBrowserProfile(temp);}
 }
 console.log('PASS actual '+engine+' LAN browser: PIN, real script, authenticated chat, landscape/portrait split and close');
 console.log('PASS actual '+engine+' LAN motion and dynamic reduced-motion preference');
}
run().catch(e=>{console.error(e);process.exitCode=1;});
