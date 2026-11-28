'use strict';
const fs=require('node:fs'),path=require('node:path'),os=require('node:os'),assert=require('node:assert/strict');
const {spawnSync}=require('node:child_process');
const root=fs.mkdtempSync(path.join(os.tmpdir(),'cinema-mutation-'));
const core='app/src/main/java/es/cinemazero/core/';
const cases=[
 ['PlaybackControlPolicy','if(!authenticated||!sourceAvailable)','if(!authenticated&&!sourceAvailable)'],
 ['PlaybackControlPolicy','if(guestControlsAllowed)','if(!guestControlsAllowed)'],
 ['PlaybackControlPolicy','if(!roomPlaying)','if(roomPlaying)'],
 ['RoomRecoveryPolicy','attempts<MAX_ATTEMPTS','attempts<=MAX_ATTEMPTS'],
 ['RoomRecoveryPolicy','?1:Math.max(0,attempts)+1','?1:Math.max(0,attempts)'],
 ['RoomRecoveryPolicy','now<started||','false||'],
 ['ResourceBudget','if(thermal>=4)requested=3;','if(thermal>=5)requested=3;'],
 ['ResourceBudget','if(++healthy>=6)','if(++healthy>=5)'],
 ['ResourceBudget','2L*ceiling/Math.max(1,viewers)','4L*ceiling/Math.max(1,viewers)']
];
function run(cmd,args){
 const r=spawnSync(cmd,args,{encoding:'utf8',timeout:30000,maxBuffer:2*1024*1024});
 if(r.error||r.signal)throw r.error||Error('Unexpected process termination: '+r.signal);
 return r;
}
try{
 let killed=0;
 for(const [name,from,to] of cases){
  const original=fs.readFileSync(core+name+'.java','utf8');
  assert.equal(original.split(from).length,2,'Mutation anchor must be unique: '+name);
  const dir=fs.mkdtempSync(path.join(root,'case-')),src=path.join(dir,name+'.java'),test='tests/'+name+'Test.java';
  const baseline=()=>{
   const c=run('javac',['-encoding','UTF-8','-d',dir,src,test]);
   assert.equal(c.status,0,'Compilation must succeed: '+c.stderr);
   return run('java',['-ea','-cp',dir,name+'Test']);
  };
  fs.writeFileSync(src,original);
  assert.equal(baseline().status,0,'Unmutated test must pass');
  fs.writeFileSync(src,original.replace(from,to));
  const result=baseline();
  assert.notEqual(result.status,0,'Surviving mutation: '+name+' '+from);
  assert.match(result.stderr,/AssertionError/,'Only an assertion failure kills a mutation');
  killed++;
 }
 console.log('PASS '+killed+'/'+cases.length+' targeted compiled behavioral mutants killed (not a whole-project mutation score)');
}finally{fs.rmSync(root,{recursive:true,force:true});}
