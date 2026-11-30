import fs from 'node:fs/promises';
// Wait for the process to actually terminate, including signal exits. Never
// delete a Chromium profile while the browser can still write to it.
export function waitForExit(child,timeoutMs){
 if(child.exitCode!==null||child.signalCode!==null)return Promise.resolve(true);
 return new Promise(resolve=>{
  let timer;
  const finish=value=>{clearTimeout(timer);child.off('exit',exited);child.off('error',failed);resolve(value);};
  const exited=()=>finish(true),failed=()=>finish(false);
  child.once('exit',exited);child.once('error',failed);
  timer=setTimeout(()=>finish(false),timeoutMs);
  if(child.exitCode!==null||child.signalCode!==null)finish(true);
 });
}
export async function terminateBrowser(child,{graceMs=2000,killMs=3000}={}){
 if(!child||child.exitCode!==null||child.signalCode!==null)return;
 child.kill('SIGTERM');
 if(await waitForExit(child,graceMs))return;
 child.kill('SIGKILL');
 if(!await waitForExit(child,killMs))throw Error('Chromium did not terminate after SIGKILL');
}
export async function removeBrowserProfile(dir){
 // Chromium subprocesses can finish flushing files after the parent exits.
 // Node retries ENOTEMPTY/EBUSY/EPERM on recursive removal. Persistent errors
 // remain failures; they are not silently ignored.
 await fs.rm(dir,{recursive:true,force:true,maxRetries:10,retryDelay:100});
}
