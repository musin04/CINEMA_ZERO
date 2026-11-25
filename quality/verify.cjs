'use strict';
const fs=require('node:fs');
const path=require('node:path');
const crypto=require('node:crypto');
const {spawnSync}=require('node:child_process');
const root=path.resolve(__dirname,'..');
function validateContracts(manifest,ci,manual,exists){
 const required=['security','consistency','recovery','resources','compatibility'];
 if(manifest.schema!==1||!Array.isArray(manifest.groups)||manifest.groups.map(g=>g.id).sort().join(',')!==required.sort().join(','))
  throw Error('Invalid quality contract groups');
 const entries=[];
 for(const group of manifest.groups){
  if(!Array.isArray(group.java)||!Array.isArray(group.js)||!group.java.length||!group.js.length)throw Error('Empty contract group: '+group.id);
  for(const name of group.java){
   if(!/^[A-Za-z][A-Za-z0-9]*Test$/.test(name)||!exists('tests/'+name+'.java'))throw Error('Missing JVM contract '+name);
   entries.push({group:group.id,kind:'java',name});
  }
  for(const name of group.js){
   if(!/^(?:tests\/[a-z0-9-]+\.test\.cjs|remote\/test\/[a-z0-9-]+\.test\.mjs)$/.test(name)||!exists(name))throw Error('Missing JS contract '+name);
   entries.push({group:group.id,kind:'js',name});
  }
 }
 const keys=entries.map(e=>e.name);
 if(new Set(keys).size!==keys.length)throw Error('Duplicate quality contract');
 // Minimum guarantees cannot disappear simply by editing both build inventories.
 const essential=['RoomAccessTest','OwnerControlRouteTest','RoomCheckpointTest','RoomQueueTest',
  'RoomAdversarialTest','RoomRecoveryTest','ResourceBudgetTest','RoomDiagnosticsTest',
  'tests/formal-room-model.test.cjs','tests/room-differential.test.cjs','tests/room-convergence.test.cjs',
  'tests/adaptive-resource-policy.test.cjs','tests/player-responsive.test.cjs','tests/live-lifecycle-contract.test.cjs'];
 for(const name of essential)if(!keys.includes(name))throw Error('Essential guarantee removed: '+name);
 const physical=['android-device-matrix','two-hour-playback','network-reconnection','energy-cpu-memory-baseline','usability','signed-upgrade','chromecast-real'];
 if(!Array.isArray(manifest.physicalEvidence)||[...manifest.physicalEvidence].sort().join(',')!==physical.sort().join(','))
  throw Error('Physical evidence inventory invalid');
 const extract=(source,kind)=>kind==='java'?[...source.matchAll(/^\s+java -ea -cp \.test-classes (\w+)$/gm)].map(m=>m[1]):
  [...source.matchAll(/(?:run: |^\s+)node (tests\/[^\s]+\.cjs|remote\/test\/[^\s]+\.mjs)(?: --if-available)?$/gm)].map(m=>m[1]);
 for(const [label,source] of [['GitHub',ci],['Codemagic',manual]]){
  for(const kind of ['java','js']){
   const expected=entries.filter(e=>e.kind===kind).map(e=>e.name).sort();
   const observed=extract(source,kind).sort();
   if(JSON.stringify(expected)!==JSON.stringify(observed))throw Error(label+' '+kind+' contracts drift: '+JSON.stringify({expected,observed}));
  }
 }
 return entries;
}
function selfTest(manifest,ci,manual,exists){
 const copy=()=>JSON.parse(JSON.stringify(manifest));
 const tests=[];
 tests.push(['removed CI test',copy(),ci.replace(/^\s+java -ea -cp \.test-classes RoomQueueTest$/m,''),manual,exists]);
 tests.push(['removed source',copy(),ci,manual,p=>p!=='tests/RoomQueueTest.java'&&exists(p)]);
 const duplicate=copy();duplicate.groups[0].java.push(duplicate.groups[0].java[0]);
 tests.push(['duplicate contract',duplicate,ci,manual,exists]);
 const group=copy();group.groups.pop();tests.push(['removed category',group,ci,manual,exists]);
 tests.push(['manual drift',copy(),ci,manual.replace(/^\s+node tests\/room-convergence\.test\.cjs$/m,''),exists]);
 const both=copy();for(const g of both.groups)g.java=g.java.filter(n=>n!=='RoomQueueTest');
 const remove=s=>s.replace(/^\s+java -ea -cp \.test-classes RoomQueueTest$/m,'');
 tests.push(['coordinated essential removal',both,remove(ci),remove(manual),exists]);
 const physical=copy();physical.physicalEvidence[0]='unrelated';
 tests.push(['physical evidence substitution',physical,ci,manual,exists]);
 for(const [label,...args] of tests){
  let rejected=false;try{validateContracts(...args)}catch(e){rejected=true}
  if(!rejected)throw Error('Quality verifier missed mutation: '+label);
 }
 return tests.length;
}
function run(){
 const read=p=>fs.readFileSync(path.join(root,p),'utf8');
 const reportPath=path.join(root,'.quality-report.json');
 if(!process.argv.includes('--audit'))fs.rmSync(reportPath,{force:true});
 const raw=read('quality/contracts.json');
 const manifest=JSON.parse(raw);
 const ci=read('.github/workflows/apk.yml'),manual=read('codemagic.yaml');
 const exists=p=>fs.existsSync(path.join(root,p));
 const entries=validateContracts(manifest,ci,manual,exists);
 const mutations=selfTest(manifest,ci,manual,exists);
 console.log('PASS quality verifier self-test: '+mutations+' mutations rejected');
 if(process.argv.includes('--audit')){console.log('PASS contract inventory: '+entries.length);return;}
 const mode=process.argv.includes('--release')?'release':'candidate';
 const command=(exe,args,timeout=180000)=>{
  const result=spawnSync(exe,args,{cwd:root,stdio:'inherit',timeout});
  if(result.error||result.status!==0)throw Error('Quality gate failed: '+exe+' '+args.join(' '));
 };
 const sha=spawnSync('git',['rev-parse','HEAD'],{cwd:root,encoding:'utf8'});
 if(sha.status!==0||!/^[a-f0-9]{40}$/.test(sha.stdout.trim()))throw Error('Commit unavailable');
 const clean=spawnSync('git',['diff','--quiet','HEAD','--'],{cwd:root});
 if(clean.status!==0)throw Error('Tracked files differ from tested commit');
 const classes=fs.mkdtempSync(path.join(require('node:os').tmpdir(),'cinema-quality-'));
 const sources=dir=>fs.readdirSync(path.join(root,dir)).filter(n=>n.endsWith('.java')).sort().map(n=>path.join(dir,n));
 const passed=[];
 try{
  command('javac',['-encoding','UTF-8','-d',classes,...sources('app/src/main/java/es/cinemazero/core'),...sources('tests')]);
  // Differential test expects .test-classes; use a fresh directory and preserve no stale classes.
  const defaultClasses=path.join(root,'.test-classes');
  fs.rmSync(defaultClasses,{recursive:true,force:true});
  fs.cpSync(classes,defaultClasses,{recursive:true});
  try{
   const markup=read('app/src/main/assets/watch.html');
   const scripts=[...markup.matchAll(/<script>([\s\S]*?)<\/script>/g)];
   if(scripts.length!==1)throw Error('Expected exactly one inline script');
   const script=path.join(classes,'player.js');fs.writeFileSync(script,scripts[0][1]);command('node',['--check',script]);
   command('node',['--check','remote/server.mjs']);command('node',['--check','remote/watch/viewer.js']);
   for(const entry of entries){
    if(entry.kind==='java')command('java',['-ea','-cp',classes,entry.name]);
    else command('node',entry.name==='tests/room-differential.test.cjs'?[entry.name,classes]:[entry.name]);
    passed.push(entry);
   }
  }finally{fs.rmSync(defaultClasses,{recursive:true,force:true});}
  const report={schema:1,commit:sha.stdout.trim(),mode,contractDigest:crypto.createHash('sha256').update(raw).digest('hex'),
   automated:'passed',passed,physicalEvidence:manifest.physicalEvidence.map(id=>({id,status:'not_verified'})),
   productionCertified:false};
  fs.writeFileSync(reportPath,JSON.stringify(report,null,2)+'\n',{flag:'wx'});
  console.log('PASS '+passed.length+' automated contracts; physical certification remains separate');
 }finally{fs.rmSync(classes,{recursive:true,force:true});}
}
if(require.main===module)run();
module.exports={validateContracts,selfTest};
