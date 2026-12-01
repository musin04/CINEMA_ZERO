'use strict';
const fs=require('node:fs');
const policyModules=['policy.cjs','adaptive-policy.cjs','compass-policy.cjs','presentation-policy.cjs','queue-controller.cjs','diagnostics-controller.cjs','seek-controller.cjs'];
const policyEntries=policyModules.flatMap(file=>Object.entries(require('../web/room/'+file)).map(([name,fn])=>({name,fn,file})));
const file='app/src/main/assets/watch.html';
// Canonical LF output is independent of the platform's checkout settings.
const normalizeText=text=>text.replace(/\r\n/g,'\n');
function render(markup,sourceMarkersOnly=false){
 let result=normalizeText(markup);
 for(const {name,fn,file} of policyEntries){
  const mark='// @room-policy '+name+' (generated; edit web/room/'+file+')\n';
  const at=result.indexOf(mark),start=at+mark.length;
  if(at<0||result.indexOf(mark,at+1)>=0)throw Error('Missing or ambiguous room policy marker: '+name);
  let end=start;
  if(!sourceMarkersOnly){
   if(!result.startsWith('function '+name+'(',start))throw Error('Missing generated room policy: '+name);
   end=result.indexOf('\n}',start)+2;
   if(end<=start)throw Error('Missing generated policy end: '+name);
  }
  result=result.slice(0,start)+normalizeText(fn.toString())+(sourceMarkersOnly?'\n':'')+result.slice(end);
 }
 return result;
}
const path=require('node:path');
const sources=path.resolve(__dirname,'../web/room');
const cssOrder=['01-foundation.css','02-room-social.css','03-player.css','04-imperial.css','05-chat-layout.css'];
const jsOrder=['01-bootstrap.js','02-recovery.js','03-room-social.js','03-room-queue.js','03-room-diagnostics.js','03-live-layout.js','04-playback-live.js','04-player-state.js','04-player-decoders.js','04-room-sync.js','04-player-input.js','05-cinematic.js'];
function assemble(readSource=name=>fs.readFileSync(path.join(sources,name),'utf8')){
 const read=name=>normalizeText(readSource(name));
 const template=read('watch.template.html');
 for(const mark of ['__CINEMA_CSS_SOURCE__','__CINEMA_JS_SOURCE__']){
  if(template.split(mark).length!==2)throw Error('Missing or ambiguous source placeholder: '+mark);
 }
 const css=cssOrder.map(name=>read('css/'+name)).join('');
 const js=jsOrder.map(name=>read('js/'+name)).join('');
 return render(template.replace('__CINEMA_CSS_SOURCE__',()=>css).replace('__CINEMA_JS_SOURCE__',()=>js),true);
}
if(require.main===module){
 const input=fs.readFileSync(file,'utf8'),output=assemble();
 if(process.argv[2]==='--write')fs.writeFileSync(file,output);
 else if(normalizeText(input)!==output){console.error('Embedded room source drift: run node quality/watch-modules.cjs --write');process.exitCode=1;}
 else console.log('PASS generated room markup, stylesheet and script sources are synchronized');
}
module.exports={render,assemble,cssOrder,jsOrder,normalizeText};
