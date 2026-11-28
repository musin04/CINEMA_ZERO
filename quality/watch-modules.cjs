'use strict';
const fs=require('node:fs');
const policy=require('../web/room/policy.cjs');
const file='app/src/main/assets/watch.html';
function render(markup){
 let result=markup;
 for(const [name,fn] of Object.entries(policy)){
  const mark='// @room-policy '+name+' (generated; edit web/room/policy.cjs)\n';
  const at=result.indexOf(mark),start=at+mark.length;
  if(at<0||result.indexOf(mark,at+1)>=0||!result.startsWith('function '+name+'(',start))throw Error('Missing or ambiguous room policy marker: '+name);
  const end=result.indexOf('\n}',start)+2;
  if(end<=start)throw Error('Missing generated policy end: '+name);
  result=result.slice(0,start)+fn.toString()+result.slice(end);
 }
 return result;
}
if(require.main===module){
 const input=fs.readFileSync(file,'utf8'),output=render(input);
 if(process.argv[2]==='--write')fs.writeFileSync(file,output);
 else if(input!==output){console.error('Embedded room policy drift: run node quality/watch-modules.cjs --write');process.exitCode=1;}
 else console.log('PASS generated room policies are synchronized');
}
module.exports={render};
