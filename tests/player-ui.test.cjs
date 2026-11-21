'use strict';
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const html = fs.readFileSync('app/src/main/assets/watch.html', 'utf8');
const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)];
assert.equal(scripts.length,1,'one inline controller');
const ids = [...html.matchAll(/\bid="([^"]+)"/g)].map(x=>x[1]);
assert.equal(ids.length,new Set(ids).size,'unique DOM ids');
for (const id of ['stage','youtubeHolder','youtubePlayer','closeTheater','full','sound','play','pause','seek','status','sync']){
 assert(ids.includes(id),'missing control '+id);
}
for(const text of ['body.theater-open .stage','.stage:fullscreen','playerVars:{playsinline:1,controls:0,fs:0,disablekb:1','lastState&&lastState.playing']){
 assert(html.includes(text),'missing cinema integration '+text);
}
assert(html.includes('strict-origin-when-cross-origin'),'YouTube Referer identity preserved');

function makeMock(format) {
 const elements = new Map();
 const listeners = {};
 function element(id){
  if(elements.has(id))return elements.get(id);
  const classes=new Set();
  const el={id,hidden:false,textContent:'',value:'',className:'',disabled:false,
   classList:{add(x){classes.add(x)},remove(x){classes.delete(x)},contains(x){return classes.has(x)},toggle(x,v){if(v)classes.add(x);else classes.delete(x)}},
   setAttribute(name,value){this[name]=value},getAttribute(name){return this[name]},
   replaceChildren(){this.children=[]},add(x){(this.children||=[]).push(x)},
   play(){this.paused=false;return Promise.resolve()},pause(){this.paused=true},
   canPlayType(){return 'maybe'},paused:true,currentTime:0,duration:120,
   requestFullscreen(){this.calledNative=true;return Promise.resolve()}
  };
  elements.set(id,el);return el;
 }
 let shared={playing:true,position:42,revision:1};
 let posts=[],ytOptions=null,ytState=2,ytPosition=0,ytMuted=false;
 let timeoutCalls=[];
 const mockYT={Player:function(id,options){
   ytOptions=options;
   const yt={getCurrentTime(){return ytPosition},getDuration(){return 120},
    getPlayerState(){return ytState},seekTo(n){ytPosition=n},
    playVideo(){ytState=1},pauseVideo(){ytState=2},
    mute(){ytMuted=true},unMute(){ytMuted=false}};
   options.events.onReady();
   return yt;
 }};
 const document={getElementById:element,
  createElement(tag){return {tag,src:'',onload:null,onerror:null}},
  head:{appendChild(node){
   if(node.src==='https://www.youtube.com/iframe_api')setImmediate(()=>context.window.onYouTubeIframeAPIReady());
  }},
  body:{classList:element('body').classList},
  addEventListener(name,fn){listeners[name]=fn},
  activeElement:{tagName:'BODY'},fullscreenEnabled:false,fullscreenElement:null,
  exitFullscreen(){this.fullscreenElement=null;return Promise.resolve()}
 };
 const window={location:{origin:'http://192.168.43.1:8765'},isSecureContext:false,
  addEventListener(){},document,YT:mockYT};
 const fetch=async(url,options)=>{
  if(String(url).includes('/api/state/'))return {ok:true,async json(){return {...shared}}};
  if(String(url).includes('/api/control/')){
   const payload=Object.fromEntries(options.body.entries());posts.push(payload);
   if(payload.action==='play')shared.playing=true;
   if(payload.action==='pause')shared.playing=false;
   if(payload.action==='seek')shared.position=Number(payload.time);
   shared.revision++;
   return {ok:true,async json(){return {...shared}}};
  }
  throw Error('unexpected fetch: '+url);
 };
 const context={
  document,window,fetch,Option:class{constructor(label,value){this.label=label;this.value=value}},
  setInterval(){},setTimeout(fn){timeoutCalls.push(fn)},
  performance:{now(){return 15}},URLSearchParams,console,
 };
 const script=scripts[0][1]
   .replace('__ROOM_TOKEN__','testroom')
   .replace('__ROOM_FORMAT__',format)
   .replace('__YOUTUBE_ID__','M7lc1UVf-VE');
 vm.runInNewContext(script,context,{timeout:3000,filename:'watch.html/inline.js'});
 return {elements,element,window,document,posts,shared,yt(){return ytOptions},
   getMuted(){return ytMuted},getYtPosition(){return ytPosition},
   setShared(s){shared=s},listen:listeners};
}
const tick=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
 const y=makeMock('youtube');
 await tick();await tick();
 assert(y.yt(),'YT Player must be loaded');
 assert.equal(y.yt().playerVars.controls,0,'official hidden-control flag');
 assert.equal(y.yt().playerVars.fs,0,'native fullscreen button disabled');
 assert.equal(y.yt().playerVars.playsinline,1,'mobile player remains inline');
 assert(y.element('overlay').hidden,'no overlay over the ready YouTube player');
 y.element('full').onclick();
 assert(y.element('body').classList.contains('theater-open'),'theater mode opens');
 assert(y.element('stage').calledNative!==true,'no insecure Fullscreen API call');
 y.element('closeTheater').onclick();
 assert(!y.element('body').classList.contains('theater-open'),'theater close keeps controls');
 await tick();
 const initialPosts=y.posts.length;
 y.element('play').onclick();
 await tick();await tick();
 assert.equal(y.posts.length,initialPosts,'join active room must never broadcast play / rewind');
 assert(Math.abs(y.getYtPosition()-42)<0.01,'join seeks to the shared current time');
 y.element('sound').onclick();
 assert(y.getMuted(),'local sound is muted without modifying room');
 y.element('pause').onclick();await tick();await tick();
 assert.equal(y.posts.at(-1).action,'pause','pause is shared when requested');
 const m=makeMock('mp4');
 await tick();
 assert.equal(m.element('movie').src,'/media/testroom','MP4 source unchanged');
 m.element('full').onclick();
 assert(m.element('body').classList.contains('theater-open'),'MP4 uses same cinema mode');
 const h=makeMock('hls');
 await tick();
 assert.equal(h.element('movie').src,'/hls/testroom/master.m3u8','native HLS fallback unchanged');
 console.log('PASS player-ui: unique controls, official YT flags, fullscreen theater, joining, pause, mute, MP4/HLS');
})().catch(error=>{console.error(error);process.exitCode=1});
