'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const read=p=>fs.readFileSync(path.join(__dirname,'..',p),'utf8');
const manifest=read('app/src/main/AndroidManifest.xml');
assert.match(manifest,/android:allowBackup="false"/);
assert.match(manifest,/android:fullBackupContent="false"/);
assert.match(manifest,/android:dataExtractionRules="@xml\/cinema_data_extraction_rules"/);
const rules=read('app/src/main/res/xml/cinema_data_extraction_rules.xml');
assert.match(manifest,/android:networkSecurityConfig="@xml\/cinema_network_security"/);
const net=read('app/src/main/res/xml/cinema_network_security.xml');
const defaultOrigin=read('app/build.gradle').match(/\.orElse\('(https:\/\/[^']+)'\)/)[1];
const protectedDomains=[...net.matchAll(/<domain-config\s+cleartextTrafficPermitted="false">([\s\S]*?)<\/domain-config>/g)]
  .flatMap(block=>[...block[1].matchAll(/<domain\b[^>]*>\s*([^<\s]+)\s*<\/domain>/g)].map(domain=>domain[1]));
assert(protectedDomains.includes(new URL(defaultOrigin).hostname),'Default cloud host must deny cleartext in the Android platform policy');
assert.match(net,/<domain-config cleartextTrafficPermitted="false">[\s\S]*?cinema-zero-https-production\.up\.railway\.app/);
const java='app/src/main/java/es/cinemazero/';
for(const name of ['CinemaUpdateActivity','RemoteLiveBridge'])assert(read(java+name+'.java').includes('TransportPolicy.requireHttps('));
for(const [name,owner] of [['CinemaOwnerHttpClient',true],['CinemaTvHttpClient',false],['CinemaRoomReachability',false]]){
 const source=read(java+name+'.java');
 assert(source.includes('TransportPolicy.openLan('));
 assert(source.includes(','+owner+');'));
}
assert(read(java+'core/TransportPolicy.java').includes('openConnection(Proxy.NO_PROXY)'));
for(const section of ['cloud-backup','device-transfer']){
 const body=rules.match(new RegExp('<'+section+'>([\\s\\S]*?)</'+section+'>'))?.[1];
 assert(body&&body.includes('domain="sharedpref" path="session.xml"')&&body.includes('domain="device_sharedpref" path="session.xml"'));
}
const host=read('app/src/main/java/es/cinemazero/LiveRtcHost.java');
assert(host.includes('applyViewerBudget(Math.min(targetBitrate,budget.current(viewers.size()).bitrate))'));
const viewer=read('remote/watch/index.html');
assert(viewer.includes('viewport-fit=cover')&&viewer.includes('safe-area-inset-top')&&viewer.includes('safe-area-inset-bottom'));
assert(viewer.includes('@media(max-width:320px)'));
const script=JSON.parse(read('remote/package.json')).scripts.test;
for(const name of ['integration','cloudflare','viewer','viewer-resilience'])assert(script.includes('test/'+name+'.test.mjs'));
console.log('PASS production hardening contracts: backup exclusions, peer budget, viewport and test entrypoint');

// The production LAN server must never fall back to a check-then-resolve JDK transport.
const relay=read(java+'CinemaRelayTransport.java');
assert.match(relay,/\.dns\(CinemaRelayTransport::checkedDns\)/);
assert.match(relay,/checkedPublicAddresses\(Dns\.SYSTEM\.lookup\(host\)\)/);
assert.match(relay,/\.proxy\(Proxy\.NO_PROXY\)/);
assert.match(relay,/\.followRedirects\(false\)\.followSslRedirects\(false\)/);
assert.match(read(java+'CinemaRoomPreparation.java'),/CinemaRelayTransport::open/);
assert.match(read(java+'core/RoomHttpServer.java'),/TransportPolicy\.allowLanPeer\(socket\.getInetAddress\(\)\)/);

assert.match(relay,/response\.priorResponse\(\)!=null/);
assert.match(read(java+'CinemaMediaImporter.java'),/MediaStaging\.availableFor\(/);
assert.match(read(java+'CinemaVideoConversion.java'),/MediaStaging\.reserveConversion\(/);
