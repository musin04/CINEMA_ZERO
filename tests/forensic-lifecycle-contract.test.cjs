'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');
const webrtc=read('app/src/main/java/es/cinemazero/LiveRtcHost.java');
// The Android 14 thread dump of 3.2.10 showed nativeClose waiting on
// onIceConnectionChange while leave() held LiveRtcHost's monitor.
const nativeObservers=webrtc.slice(webrtc.indexOf('factory.createPeerConnection(cfg'),
    webrtc.indexOf('private static String encode'));
assert.doesNotMatch(nativeObservers,/synchronized\s*\(\s*LiveRtcHost\.this\s*\)/);
assert.match(nativeObservers,/onIceConnectionChange[^}]+postSignaling\(/);
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const player=read('app/src/main/java/es/cinemazero/NativePlayerActivity.java');
assert.match(player,/buildInterface\(getIntent\(\)\.getStringExtra\(EXTRA_TITLE\),kind\);\s*enterSystemImmersive\(\);/);
const bridge=read('app/src/main/java/es/cinemazero/RemoteLiveBridge.java');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const http=read('app/src/main/java/es/cinemazero/core/RoomHttpServer.java');
const ownerRoute=read('app/src/main/java/es/cinemazero/core/OwnerControlRoute.java');
const ci=read('.github/workflows/apk.yml');

// Android onDestroy must not synchronously destroy GL/WebRTC on UI thread,
// and must not drop a queued release by calling shutdownNow().
const destroyed=service.slice(service.indexOf('@Override public void onDestroy()'));
assert.match(destroyed,/tasks\.execute\(\(\)->\{[\s\S]*?stopEngineOnly\(\)/);
assert.match(destroyed,/tasks\.shutdown\(\)/);
assert.doesNotMatch(destroyed,/tasks\.shutdownNow\(\)/);
assert.match(destroyed,/CinemaRoomFinalCleanup/);
assert.match(service,/private void stopLive\(boolean restoreNotification\)/);

// An asynchronous SDP callback must verify the still-owned peer BEFORE
// touching native createAnswer / setLocalDescription again.
assert.match(webrtc,/if\(closed\|\|!active\|\|viewers\.get\(id\)!=viewer\)return;/);
assert.match(webrtc,/connection\.createAnswer\(/);
assert.match(webrtc,/connection\.setLocalDescription\(/);
assert.match(webrtc,/safeNativeRelease\("screen capture"/);
assert.match(webrtc,/safeNativeRelease\("capture surface"/);
assert.match(webrtc,/safeNativeRelease\("EGL"/);
assert.match(webrtc,/Unable to release/);
assert.match(webrtc,/No se pudo negociar la sesión WebRTC/);
assert.match(webrtc,/if\(viewers\.get\(id\)==viewer\)leave\(id\)/);
assert.match(webrtc,/No se pudo negociar la sesión WebRTC/);

// Late user taps or Cast callbacks cannot enqueue tasks into a shutdown
// executor and kill Android's process with RejectedExecutionException.
assert.match(remote,/private boolean submitNetwork\(Runnable work\)/);
assert.match(remote,/catch\(java\.util\.concurrent\.RejectedExecutionException closed\)/);
assert.match(remote,/private volatile TvRoomLink\.Endpoint endpoint/);
const ownerHttp=read('app/src/main/java/es/cinemazero/CinemaOwnerHttpClient.java');
assert.match(ownerHttp,/private volatile String cookie=/);
assert.match(ownerHttp,/if\(epoch!=sessionEpoch\)throw new IOException/);
assert.match(ownerHttp,/installSession\(session,epoch\)/);
assert.match(remote,/ownerHttp\.clearSession\(\)/);
assert.match(tv,/private boolean enqueueNetwork\(Runnable command\)/);
assert.match(tv,/catch\(RejectedExecutionException closed\)/);
assert.match(tv,/if\(!enqueueNetwork\(\(\)->\{/);
assert.match(tv,/synchronizing=false;/);
assert.match(tv,/new ArrayBlockingQueue<>\(8\)/);
assert.match(remote,/new java\.util\.concurrent\.ArrayBlockingQueue<>\(8\)/);
assert.match(bridge,/ConcurrentHashMap\.newKeySet\(\)/);
assert.match(bridge,/new ConcurrentHashMap<>\(\)/);
assert.match(bridge,/public synchronized void close\(\)/);
assert.match(bridge,/CinemaRemotePeerCleanup/);
assert.match(bridge,/if\(closed\)\{live\.leave\(id\);return;\}/);
assert.match(player,/static final ImportCancellationBudget subtitleTasks/);
assert.match(player,/subtitleTasks\.tryStartImport\(\(\)->readSubtitles\(app,uri,load,receiver\)\)/);
assert.match(player,/private static void readSubtitles\(/);
assert.match(player,/query\(uri,[\s\S]*?load\.signal\)/);
assert.match(player,/load\.io\.attach\(stream\)/);
assert.match(player,/subtitleLoad!=load\|\|isFinishing\(\)\|\|isDestroyed\(\)/);
assert.match(player,/subtitleLoad\.cancel\(\);subtitleLoad=null/);
assert.match(player,/WeakReference<NativePlayerActivity> receiver/);
assert.match(player,/if\(!subtitleTasks\.tryStartImport\(/);
assert.match(player,/if\(subtitleLoad!=load\|\|isFinishing\(\)\|\|isDestroyed\(\)\|\|player==null\)return/);
assert.match(bridge,/ConnectionRecovery\.remoteRoomMissing\(status\)/);
assert.match(bridge,/ConnectionRecovery\.retryRemoteCreation\(status,\+\+creationFailures\)/);
assert.match(bridge,/remove\("remoteWatchUrl"\)\.remove\("remotePin"\)/);
assert.match(remote,/if\(isFinishing\(\)\|\|isDestroyed\(\)\|\|!active\|\|!uiReady\)return;/);
assert.match(remote,/active=false;[\s\S]*?ui\.removeCallbacks\(updater\);[\s\S]*?stopCastDiscovery\(\);/);
assert.match(remote,/private void action\([\s\S]*?submitNetwork\(\(\)->\{/);
assert.match(remote,/private void handoff\([\s\S]*?submitNetwork\(\(\)->\{/);

// MainActivity must not publish a partially copied file or update views of
// a destroyed Activity. The worker obeys cancellation.
const importer=read('app/src/main/java/es/cinemazero/CinemaMediaImporter.java');
const copy=read('app/src/main/java/es/cinemazero/core/MediaCopyPolicy.java');
assert.match(importer,/private static final ImportCancellationBudget cancellation=new ImportCancellationBudget\(\)/);
assert.match(importer,/cancellation\.tryStartImport\(\(\)->copy\(operation,uri\)\)/);
assert.doesNotMatch(importer,/Executors\.newSingleThreadExecutor\(\)/);
assert.match(copy,/Thread\.currentThread\(\)\.isInterrupted\(\)/);
assert.match(main,/mediaImporter\.loadDemo\(autoStart\)/);
assert.match(main,/mediaImporter\.importUri\(uri,autoStart\)/);
assert.match(importer,/if\(!current\(operation\)\|\|operation\.cancelled\.get\(\)\)/);
assert.match(importer,/MediaStaging\.abandon\(target\);target\.delete\(\)/);
assert.match(importer,/target=MediaStaging\.publish\(target,operation\.demo\)/);
assert.match(main,/mediaImporter\.close\(\)/);
assert.match(importer,/closed=true;cancel\(\);active=null;/);
assert.doesNotMatch(importer,/cancellation\.close\(\)/);

// Host credentials must stay on local loopback, not an old LAN address.
assert.match(ownerRoute,/if\(!ownedServerIsRunning\)/);
assert.doesNotMatch(ownerRoute,/:advertisedIp\)/);

// A permanently closed HTTP listener must not loop at 100% CPU.
assert.match(http,/A failed\/closed listening socket cannot recover/);
assert.match(http,/running=false;[\s\S]*?listening\.close\(\)/);

// Ensure this test is executed by CI whenever GitHub provisions a runner.
assert.match(ci,/node quality\/verify\.cjs --candidate/);
assert.ok(read('quality/contracts.json').includes('tests/forensic-lifecycle-contract.test.cjs'));
assert(require('../quality/version.cjs').readVersion(read('app/build.gradle')).code>0);
console.log('PASS forensic lifecycle: native teardown, stale WebRTC callbacks, worker races, verified owner loopback, HTTP listener');

assert.match(bridge,/RemoteIceDeliveryPolicy\.canDrainNative\(backlog\.length\(\)\)/);
assert.match(bridge,/RemoteIceDeliveryPolicy\.canAppend\(backlog\.length\(\),candidates\.length\(\)\)/);
assert.match(bridge,/Boolean\.TRUE\.equals\(response\.opt\("ok"\)\)/);
assert.match(bridge,/reportPeerFailure\(peer,/);

const tvDiscovery=read('app/src/main/java/es/cinemazero/CinemaTvDiscovery.java');
const tvHttp=read('app/src/main/java/es/cinemazero/CinemaTvHttpClient.java');
assert.match(tvDiscovery,/scan==epoch&&discovery!=null/);
assert.match(tvDiscovery,/epoch\+\+;/);
assert.match(tvDiscovery,/lock\.release\(\)/);
assert.match(tvHttp,/finally\{conn\.disconnect\(\);\}/);
assert.match(tvHttp,/finally\{connection\.disconnect\(\);\}/);

assert.match(importer,/openAssetFileDescriptor\(uri,"r",operation\.signal\)/);
assert.match(importer,/operation\.io\.cancel\(/);
assert.match(importer,/activity=null;host=null;/);
assert.match(importer,/operation\.io\.exit\(\)/);

assert.match(webrtc,/pendingResize\.getAndSet\(null\)/);
assert.match(webrtc,/resizeScheduled\.compareAndSet\(false,true\)/);
assert.match(webrtc,/pendingResize\.set\(null\);\s*resizeWorker\.shutdownNow/);
