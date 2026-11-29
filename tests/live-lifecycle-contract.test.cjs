'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');
const http=read('app/src/main/java/es/cinemazero/core/RoomHttpServer.java');
const access=read('app/src/main/java/es/cinemazero/core/RoomAccess.java');
const capture=read('app/src/main/java/es/cinemazero/LiveRtcHost.java');
const web=read('app/src/main/assets/watch.html');

// Android 14+ full-display consent, never an app-window-only default.
assert.match(main,/Build\.VERSION\.SDK_INT>=34[\s\S]*?MediaProjectionConfig\.createConfigForDefaultDisplay\(\)/);
assert.match(main,/manager\.createScreenCaptureIntent\(consent\)|startActivityForResult\(consent,REQUEST_PROJECTION\)/);
// Reentering LIVE must preserve the last explicit quality choice.
assert.match(main,/getSharedPreferences\("live_preferences",MODE_PRIVATE\)\.getInt\("quality",1\)/);
assert.match(main,/outState\.putInt\("selectedLiveQuality",selectedLiveQuality\)/);
assert.match(main,/putInt\("quality",selectedLiveQuality\)/);
// Separately and explicitly stop only LIVE or close the whole room.
assert.match(main,/Detener LIVE · conservar mi sala/);
const roomCreation=read('app/src/main/java/es/cinemazero/CinemaRoomCreationView.java');
const notification=read('app/src/main/java/es/cinemazero/CinemaForegroundNotification.java');
assert.match(roomCreation,/Cerrar sala definitivamente/);
assert.match(roomCreation,/setPositiveButton\("Cerrar sala"/);
assert.match(main,/setTextIfChanged\(liveStateCard,live\?/);
assert.match(notification,/live\?ShareService\.ACTION_LIVE_STOP:ShareService\.ACTION_STOP/);
assert.match(notification,/live\?"Detener LIVE":"Cerrar sala"/);
assert.match(service,/notification\.show\(live\)/);
// Critical: native WebRTC cleanup is not performed on the Android UI thread.
assert.match(service,/tasks\.execute\(cleanup\)/);
assert.match(service,/tasks\.execute\(\(\)->\{\s*try\{stopSharing\(\)/);
assert.doesNotMatch(service,/synchronized void stopEngineOnly\(/);
assert.match(service,/synchronized\(this\)\{\s*server=roomServer; roomServer=null;[\s\S]*?activeRoom=null;\s*\}[\s\S]*?if\(server!=null\)server\.close\(\);/);
assert.match(service,/roomServer\.setLiveSession\(null\)/);
// The LAN server cannot mint a new PIN session on every page refresh.
assert.match(access,/return join\(candidate,address,null\)/);
assert.match(access,/sessions\.put\(existing,now\+TTL\)/);
assert.match(http,/room\.access\.join\(joinForm\.get\("code"\),s\.getInetAddress\(\)\.getHostAddress\(\),headers\.get\("cookie"\)\)/);
// Actual screen picture must preserve portrait aspect; cover is opt-in only.
assert.match(web,/width:min\(100%,calc\(72dvh \* var\(--live-aspect/);
assert.match(web,/liveFrame\.style\.setProperty\('--live-aspect'/);
assert.match(web,/Rellenar \(recorta\)/);
// On restarting LIVE, the receiver must abandon the previous projection's SDP.
assert.match(capture,/UUID\.randomUUID\(\)\.toString\(\)/);
assert.match(capture,/RoomQueue\.quote\(sessionId\)/);
assert.match(web,/nextSession!==liveSessionId/);
assert.match(web,/sessionReplaced/);
assert.match(web,/response\.status===403\|\|response\.status===409/);
// Screen resize must never block the Android UI thread.
assert.match(capture,/newSingleThreadExecutor/);
assert.match(capture,/queueResize\(newWidth,newHeight\)/);
assert.match(capture,/resizeWorker\.shutdownNow\(\)/);
// New sessions discard any previous crop and manual rotation.
assert.match(web,/liveRotation=0;/);
assert.match(web,/liveFrame\.classList\.remove\('manual-rotate'\)/);
assert.match(web,/liveFrame\.classList\.remove\('cover'\)/);
// Continually monitor fresh decoded frames, not just the initial onloadeddata.
assert.match(web,/const watchFrames=\(\)=>/);
assert.match(web,/liveLastFrameAt=Date\.now\(\)/);
assert.match(web,/livePc\.connectionState==='disconnected'/);
assert.match(web,/if\(send&&id\)liveLeavePending=livePost\(\{action:'leave',id\},true\)/);
assert.match(web,/window\.addEventListener\('pageshow'/);
assert.match(web,/liveOptedOut=true;remember\('cz_live_optout_'/);
console.log('PASS live-lifecycle-contract: full display, fast stop, room continuity, refresh, portrait and stall safeguards');
