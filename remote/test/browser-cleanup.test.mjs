import assert from 'node:assert/strict';
import {EventEmitter,once} from 'node:events';
import {spawn} from 'node:child_process';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {waitForExit,terminateBrowser,removeBrowserProfile} from './browser-cleanup.mjs';
class Child extends EventEmitter{
 exitCode=null;signalCode=null;signals=[];
 kill(signal){this.signals.push(signal);if(signal==='SIGKILL'){this.signalCode=signal;this.emit('exit',null,signal);}return true;}
}
const stubborn=new Child();
await terminateBrowser(stubborn,{graceMs:10,killMs:20});
assert.deepEqual(stubborn.signals,['SIGTERM','SIGKILL']);
assert.equal(stubborn.listenerCount('exit'),0);assert.equal(stubborn.listenerCount('error'),0);
const already=new Child();already.signalCode='SIGTERM';
assert(await waitForExit(already,10));await terminateBrowser(already);assert.equal(already.signals.length,0);
const normal=new Child();normal.kill=function(signal){this.signals.push(signal);this.exitCode=0;this.emit('exit',0,null);return true;};
await terminateBrowser(normal);assert.deepEqual(normal.signals,['SIGTERM']);
const child=spawn(process.execPath,['-e','process.on("SIGTERM",()=>{});process.stdout.write("ready");setInterval(()=>{},1000)'],{stdio:['ignore','pipe','ignore']});
try{
 await once(child.stdout,'data');
 await terminateBrowser(child,{graceMs:50,killMs:3000});
 assert(child.exitCode!==null||child.signalCode!==null);
}finally{await terminateBrowser(child);}
const dir=await fs.mkdtemp(path.join(os.tmpdir(),'cinema-cleanup-contract-'));
await fs.mkdir(path.join(dir,'Default'));await fs.writeFile(path.join(dir,'Default','state'),'temporary');
await removeBrowserProfile(dir);await assert.rejects(fs.stat(dir),{code:'ENOENT'});await removeBrowserProfile(dir);
console.log('PASS browser shutdown: graceful exit, signal exit, forced kill, awaited termination and profile removal');
