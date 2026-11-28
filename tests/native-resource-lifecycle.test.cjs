'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const read=n=>fs.readFileSync('app/src/main/java/es/cinemazero/'+n+'.java','utf8');
const main=read('MainActivity'),qr=read('CinemaQrController'),lan=read('CinemaLanScanner');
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
assert.match(main,/connectionProbe\.getQueue\(\)\.clear\(\)/);
assert.match(main,/new java\.util\.concurrent\.ArrayBlockingQueue<>\(1\)/);
assert.match(main,/lanScanner\.close\(\)/);
assert.match(main,/qrController\.close\(\)/);
assert(!main.includes('cachedLanIp=NetAddresses.localAddress()'),'Do not enumerate networks on the UI thread');
console.log('PASS native resource lifecycle source guards (instrumented tests are separate)');
