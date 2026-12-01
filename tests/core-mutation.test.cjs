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
 ['RoomStartup','pending.compareAndSet(this,null);','pending.set(null);'],
 ['RoomStartup','return pending.get()==this;','return pending.get()!=null;'],
 ['RoomStartup','public void cancel(){pending.set(null);}','public void cancel(){}'],
 ['RoomHttpMedia','if(status==416){','if(status==410){','MediaRangeHttpTest'],
 ['RoomHttpMedia','Map<String,String> headers=rangeHeaders(forCast);','Map<String,String> headers=rangeHeaders(false);','MediaRangeHttpTest'],
 ['ResourceBudget','if(thermal>=4)requested=3;','if(thermal>=5)requested=3;'],
 ['ResourceBudget','if(++healthy>=6)','if(++healthy>=5)'],
 ['ResourceBudget','2L*ceiling/Math.max(1,viewers)','4L*ceiling/Math.max(1,viewers)'],
 ["ConnectionRecovery","activeToken.equals(remoteToken)","true"],
 ["ConnectionRecovery","TvRoomLink.privateIpv4(candidate)","true"],
 ["RoomAccess","failures.count>=6","failures.count>=7"],
 ["RoomAccess","if(token!=null)return null; // ambiguous","if(false)return null; // ambiguous"],
 ["RoomAccess","if(!entry.getKey().equals(token)&&entry.getValue().contains(liveId))","if(false)"],
 ["RoomAccess","return equalConstantTime(ownerSecret,candidate);","return true;"],
 ["RoomSocial","if(!enabled)throw new SecurityException(\"La interacción está pausada por el anfitrión\");","if(false)throw new SecurityException(\"La interacción está pausada por el anfitrión\");"],
 ["RoomSocial","now-reactions.peekFirst().elapsedAt>=REACTION_TTL_MS","now-reactions.peekFirst().elapsedAt>REACTION_TTL_MS"],
 ["RoomDiagnostics","if(history.size()>=CAPACITY)","if(history.size()>CAPACITY)"],
 ["RoomDiagnostics","event.code.severity<4&&now-event.at>=WINDOW","now-event.at>=WINDOW"],
 ["CastTickets","now>=deadline","now>deadline"],
 ["CastTickets","sourceId!=itemId||epoch!=sourceEpoch||","false||"],
 ["TvRoomLink","if(pinSeen)throw","if(false)throw"],
 ["UpdateTrustPolicy","if(!rotationAllowed||","if(false||"],
 ["UpdateTrustPolicy","if(!before.get(i).equals(after.get(i)))return false;","if(false)return false;"],
 ["RemoteIceDeliveryPolicy","return canAppend(queued,NATIVE_BATCH);","return canAppend(queued,NATIVE_BATCH-1);"],
 ["RemoteIceDeliveryPolicy","incoming<=BUFFER_LIMIT-queued","incoming<BUFFER_LIMIT-queued"],
 ["RemoteIceDeliveryPolicy","Math.min(HTTP_BATCH,queued)","Math.min(HTTP_BATCH+1,queued)"],
 ["RemoteIceDeliveryPolicy","status==400||status==409||status==413","status==400||status==409||status==429"],
 ["MediaCopyPolicy","if(n>maximum-total)","if(n>=maximum-total)"],
 ["MediaCopyPolicy","if(freeBytes.getAsLong()<reserve)","if(freeBytes.getAsLong()<=reserve)"],
 ["MediaCopyPolicy","if(total==0)","if(total<0)"],
 ["MediaCopyPolicy","cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()","cancelled.getAsBoolean()&&Thread.currentThread().isInterrupted()"],
 ["OwnerControlRoute","if(!ownedServerIsRunning)","if(false)"],
 ["OwnerControlRoute","if(port!=8765)","if(false)"],
 ["OwnerControlRoute","if(!TvRoomLink.privateIpv4(advertisedIp))","if(false)"],
 ["RoomHttpProtocol","result.putIfAbsent(key,value)!=null","(result.putIfAbsent(key,value)!=null&&false)"],
 ["RoomHttpProtocol","result.size()>=32","result.size()>32"],
 ["RoomHttpProtocol","if (c == -1) return null;","if (c == -1) return b.toString(\"UTF-8\");"],
 ["RoomHttpProtocol","if(out instanceof ResponseOutput&&((ResponseOutput)out).committed)","if(false)"]
];
function run(cmd,args){
 const r=spawnSync(cmd,args,{encoding:'utf8',timeout:30000,maxBuffer:2*1024*1024});
 if(r.error||r.signal)throw r.error||Error('Unexpected process termination: '+r.signal);
 return r;
}
try{
 const baselineDir=path.join(root,'baseline');fs.mkdirSync(baselineDir);
 const javaFiles=dir=>fs.readdirSync(dir).filter(n=>n.endsWith('.java')).map(n=>path.join(dir,n));
 const compiled=run('javac',['-encoding','UTF-8','-d',baselineDir,...javaFiles(core),...javaFiles('tests')]);
 assert.equal(compiled.status,0,'Baseline compilation must succeed: '+compiled.stderr);
 const baselinePassed=new Set();
 let killed=0;
 for(const [name,from,to,testName=name+'Test'] of cases){
  const original=fs.readFileSync(core+name+'.java','utf8');
  assert.equal(original.split(from).length,2,'Mutation anchor must be unique: '+name+' '+from);
  const dir=fs.mkdtempSync(path.join(root,'case-')),src=path.join(dir,name+'.java');
  if(!baselinePassed.has(testName)){
   assert.equal(run('java',['-ea','-cp',baselineDir,testName]).status,0,'Unmutated test must pass: '+testName);
   baselinePassed.add(testName);
  }
  fs.writeFileSync(src,original.replace(from,to));
  const c=run('javac',['-encoding','UTF-8','-cp',baselineDir,'-d',dir,src]);
  assert.equal(c.status,0,'Mutation must compile: '+c.stderr);
  const result=run('java',['-ea','-cp',dir+path.delimiter+baselineDir,testName]);
  assert.notEqual(result.status,0,'Surviving mutation: '+name+' '+from);
  assert.match(result.stderr,/AssertionError/,'Only an assertion failure kills a mutation: '+name+' '+from);
  killed++;
 }
 console.log('PASS '+killed+'/'+cases.length+' targeted compiled behavioral mutants killed (not a whole-project mutation score)');
}finally{fs.rmSync(root,{recursive:true,force:true});}
