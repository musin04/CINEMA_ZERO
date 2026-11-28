'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {validate,sha256}=require('../quality/physical-evidence.cjs');
const root=fs.mkdtempSync(path.join(os.tmpdir(),'cinema-evidence-test-'));
try{
 const file=path.join(root,'fixture.txt');fs.writeFileSync(file,'SIMULATED CONTRACT FIXTURE — NOT PHYSICAL EVIDENCE');
 const commit='a'.repeat(40),apkSha256='b'.repeat(64),args={commit,apkSha256,root};
 const metrics={
  'android-device-matrix':{formFactors:['phone','tablet','tv'],criticalFailures:0},
  'two-hour-playback':{crashes:0,unexpectedDisconnects:0,unexpectedRestarts:0},
  'network-reconnection':{recoverySeconds:3,sessionRetained:true},
  'energy-cpu-memory-baseline':{cpuPercent:12,peakPssMiB:180,batteryDrainPercentPerHour:8,droppedFramesPercent:.4,thermalStatus:1,fps:30,lanLatencyMs:100,syncP95Ms:120},
  'usability':{participants:5,criticalFailures:0},
  'signed-upgrade':{sameSigner:true,dataRetained:true,versionAdvanced:true},
  'chromecast-real':{physicalReceiver:true,playback:true,controls:true}
 };
 const fixture={schema:1,commit,apkSha256,environment:'physical',synthetic:false,reviewer:'test fixture',checks:Object.entries(metrics).map(([id,measurements])=>({id,measurements,status:'passed',device:'test fixture',os:'test fixture',scenario:'test fixture',startedAt:'2020-01-01T00:00:00Z',finishedAt:'2020-01-01T02:00:00Z',artifacts:[{file:'fixture.txt',sha256:sha256(file)}]}))};
 assert.equal(validate(fixture,args).valid,true);
 assert.equal(validate(fixture,args).productionCertified,false);
 assert.equal(validate(fixture,args).requiresHumanReview,true);
 const reject=change=>{const f=structuredClone(fixture);change(f);assert.equal(validate(f,args).valid,false);};
 reject(f=>f.commit='c'.repeat(40));reject(f=>f.apkSha256='c'.repeat(64));reject(f=>f.synthetic=true);
 reject(f=>f.checks.pop());reject(f=>f.checks[1].finishedAt='2020-01-01T01:59:59Z');
 reject(f=>f.checks[1].measurements.crashes=1);reject(f=>f.checks[2].measurements.recoverySeconds=8);
 reject(f=>f.checks[3].measurements.lanLatencyMs=300);reject(f=>delete f.checks[3].measurements.peakPssMiB);
 reject(f=>f.checks[4].measurements.participants=4);reject(f=>f.checks[5].measurements.sameSigner=false);
 reject(f=>f.checks[6].artifacts[0].file='../outside');reject(f=>f.checks[6].artifacts[0].sha256='c'.repeat(64));
 reject(f=>f.checks.push(f.checks[0]));reject(f=>f.checks[0].status='not_verified');
 fs.appendFileSync(file,'tampered');assert.equal(validate(fixture,args).valid,false);
 console.log('PASS physical evidence integrity, candidate identity, thresholds and fail-closed review (synthetic fixture only)');
}finally{fs.rmSync(root,{recursive:true,force:true});}
