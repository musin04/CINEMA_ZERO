'use strict';
const fs=require('node:fs');
const path=require('node:path');
function verifyConvergence(source){
 const marker="function acceptRoomOrder(shared){";
 const start=source.indexOf(marker),end=source.indexOf("\n}",start);
 if(start<0||end<0)throw Error("Missing production ordering function");
 const code=source.slice(start,end+2);
 const create=new Function("let acceptedStateGeneration=0,acceptedStateSequence=0,lastRevision=20,socialRevisionSeen=20,socialEventSeen=20,unreadSocial=20,localEnded=true,localEndRevision=20,endReportedRevision=20;\n"+code+"\nreturn {accept:acceptRoomOrder,read:()=>[acceptedStateGeneration,acceptedStateSequence,lastRevision,socialRevisionSeen,socialEventSeen,unreadSocial,localEnded,localEndRevision,endReportedRevision]};");
 const messages=[{stateGeneration:1,stateSequence:9},{stateGeneration:1,stateSequence:12},{stateGeneration:2,stateSequence:1},{stateGeneration:2,stateSequence:4},{stateGeneration:2,stateSequence:4},{stateGeneration:1,stateSequence:99}];
 let permutations=0,deliveries=0;
 const compare=(a,b)=>a.stateGeneration-b.stateGeneration||a.stateSequence-b.stateSequence;
 function visit(prefix,left){
  if(left.length){for(let i=0;i<left.length;i++)visit([...prefix,left[i]],[...left.slice(0,i),...left.slice(i+1)]);return;}
  permutations++;const replica=create();let newest={stateGeneration:0,stateSequence:0};
  for(const message of prefix){
   const expected=compare(message,newest)>0;
   if(replica.accept(message)!==expected)throw Error("Divergent acceptance "+JSON.stringify(prefix));
   if(expected)newest=message;
   const [g,q]=replica.read();
   if(g!==newest.stateGeneration||q!==newest.stateSequence)throw Error("Nonmonotonic replica");
   deliveries++;
  }
  if(replica.read()[0]!==2||replica.read()[1]!==4)throw Error("Replicas do not converge");
  if(replica.accept({revision:99999})||replica.accept({stateGeneration:2,stateSequence:0}))throw Error("Unversioned or malformed regression accepted");
 }
 visit([],messages);
 const restart=create();restart.accept({stateGeneration:1,stateSequence:99});restart.accept({stateGeneration:2,stateSequence:1});
 if(JSON.stringify(restart.read())!==JSON.stringify([2,1,-1,-1,0,0,false,-1,-1]))throw Error("Ephemeral state was not reset");
 return {permutations,deliveries,converged:true};
}
console.log(JSON.stringify(verifyConvergence(fs.readFileSync(path.join(__dirname,'../app/src/main/assets/watch.html'),'utf8'))));
