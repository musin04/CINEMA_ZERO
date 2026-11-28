'use strict';
const assert=require('node:assert/strict');
const {createRoomQueueController}=require('../web/room/queue-controller.cjs');
async function run(){
 const nodes=new Map();
 function node(){return {textContent:'',value:'',hidden:false,children:[],setAttribute(){},append(...children){this.children.push(...children);},replaceChildren(...children){this.children=children;}};}
 const el=id=>{if(!nodes.has(id))nodes.set(id,node());return nodes.get(id);};
 const document={createElement:node,getElementById:()=>null};
 let ctx={roomAuthorized:true,isHost:true,ownerKey:'owner',pageEpoch:1,lastState:{queueRevision:9,autoNext:false}};
 const sent=[],applied=[],messages=[];let respond=async()=>({ok:true,json:async()=>({queueRevision:10})});
 const q=createRoomQueueController({document,el,readContext:()=>ctx,token:'room',request:async(url,options)=>{sent.push({url,options});return respond();},apply:async state=>applied.push(state),show:m=>messages.push(m),setTextIfChanged:(n,m)=>n.textContent=m,confirmFallback:()=>true,now:()=>123,random:()=>0.5});
 q.bind();
 const shared={queueRevision:9,sourceEpoch:1,queueIndex:0,autoNext:false,queue:[{id:1,title:'<script>unsafe</script>',current:true}]};
 q.renderQueue(shared);const first=el('queueItems').children[0];
 assert.equal(first.children[1].textContent,'▶ 1. <script>unsafe</script>');
 assert.equal(first.children[3].disabled,true);assert.equal(first.children[5].disabled,true);
 q.renderQueue(shared);assert.equal(el('queueItems').children[0],first,'stable revision must not rebuild rows');
 q.reset();q.renderQueue(shared);assert.notEqual(el('queueItems').children[0],first);
 ctx={...ctx,isHost:false};q.renderQueue(shared);assert.equal(el('queueItems').children[0].children.length,3);
 await q.queueCommand('next');assert.equal(sent.length,0);assert.equal(messages.length,1);
 ctx={...ctx,isHost:true};let attempt=0;
 respond=async()=>{if(attempt++===0)throw Error('offline');return {ok:true,json:async()=>({queueRevision:10})};};
 await q.queueCommand('add',{url:'https://example.org/a.mp4',title:'A'});
 assert.equal(sent.length,2);assert.equal(sent[0].options,sent[1].options);
 assert.equal(sent[0].options.body.get('queueRevision'),'9');assert.equal(sent[0].options.headers['X-Cinema-Owner'],'owner');
 assert.equal(applied.length,1);
 let resolve;respond=()=>new Promise(r=>resolve=r);
 const pending=q.queueCommand('next');ctx={...ctx,pageEpoch:2};
 resolve({ok:true,json:async()=>({queueRevision:99})});await pending;
 assert.equal(applied.length,1,'stale response changed new page');
 respond=async()=>{ctx={...ctx,pageEpoch:3};throw Error('closed');};
 const before=sent.length;await q.queueCommand('next');assert.equal(sent.length,before+1,'stale command retried after navigation');
 assert.equal(await q.referenceConfirm('Title','Message','Confirm'),true);
 console.log('PASS isolated queue controller: rendering, permissions, retry identity, stale responses and confirmation');
}
run().catch(e=>{console.error(e);process.exitCode=1;});
