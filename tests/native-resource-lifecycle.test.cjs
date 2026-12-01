'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const read=n=>fs.readFileSync('app/src/main/java/es/cinemazero/'+n+'.java','utf8');
const main=read('MainActivity'),qr=read('CinemaQrController'),lan=read('CinemaLanScanner'),reach=read('CinemaRoomReachability');
for(const worker of [qr,lan]){
 assert.match(worker,/ArrayBlockingQueue<>\(1\)/);
 assert.match(worker,/DiscardOldestPolicy/);
 assert.match(worker,/shutdownNow\(\)/);
}
assert.match(qr,/view\.setImageDrawable\(null\);view\.setVisibility\(View\.GONE\)/);
assert.match(qr,/requested==revision&&invite\.equals\(qrUrl\)/);
assert.match(qr,/else bitmap\.recycle\(\)/);
assert.match(lan,/!closed&&current==revision/);
assert.match(main,/lanScanner\.invalidate\(\)/);
assert.match(reach,/connectionProbe\.getQueue\(\)\.clear\(\)/);
assert.match(main,/roomReachability\.invalidate\(\)/);
assert.match(main,/roomReachability\.close\(\)/);
assert.match(reach,/actionEpoch!=lanActionEpoch\.get\(\)/);
assert.match(reach,/new java\.util\.concurrent\.ArrayBlockingQueue<>\(1\)/);
assert.match(main,/lanScanner\.close\(\)/);
assert.match(main,/qrController\.close\(\)/);
assert(!main.includes('cachedLanIp=NetAddresses.localAddress()'),'Do not enumerate networks on the UI thread');
assert(!main.includes('NetAddresses.localAddress()'),'room creation and LIVE must also enumerate off the UI thread');
// Do not instantiate a Context-dependent importer as an Activity field initializer.
assert.match(main,/private CinemaMediaImporter mediaImporter;/);
assert.doesNotMatch(main,/CinemaMediaImporter\s+mediaImporter\s*=\s*new\s+CinemaMediaImporter/);
assert.match(main,/super\.onCreate\(savedInstanceState\);\s*mediaImporter=createMediaImporter\(\);[\s\S]*?createUi\(\);/);
assert.match(main,/private CinemaMediaImporter createMediaImporter\(\)\s*\{\s*return new CinemaMediaImporter\(this,ui,/);
assert.match(main,/if\(mediaImporter!=null\)mediaImporter\.close\(\);/);
console.log('PASS native resource lifecycle source guards (instrumented tests are separate)');
