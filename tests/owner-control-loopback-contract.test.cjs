'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const owner=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const manifest=read('app/src/main/AndroidManifest.xml');
const route=read('app/src/main/java/es/cinemazero/core/OwnerControlRoute.java');

assert.match(main,/open\.setOnClickListener\(v->openEcosystem\(\)\)/,
  'Gestionar sala must open the native owner controls without Chrome or LAN probe');
assert.match(main,/share\.setOnClickListener\(v->withReachableRoom/,
  'Guest sharing must still validate the advertised LAN URL');
const open=main.split('private void openEcosystem(){')[1].split('private void openTabletCompanion(){')[0];
assert.match(open,/ShareService\.isRoomServing|isActiveRoom\(\)/);
assert.match(open,/Intent\.FLAG_ACTIVITY_CLEAR_TOP\|Intent\.FLAG_ACTIVITY_SINGLE_TOP/);
assert.match(open,/RemoteControlActivity\.EXTRA_OWNER_INVITE/);
assert.doesNotMatch(open,/Intent\.ACTION_VIEW/);
assert.match(owner,/OwnerControlRoute\.baseUrl\(endpoint\.host,endpoint\.port,local\)/);
assert.match(owner,/boolean local=ShareService\.isRoomServing\(endpoint\.token\)/);
assert.match(route,/if\(!ownedServerIsRunning\)/);
assert.match(route,/throw new IllegalStateException\("La sala de este móvil no está activa"\)/);
assert.match(route,/return "http:\/\/127\.0\.0\.1:"\+port;/);
assert.match(route,/TvRoomLink\.privateIpv4\(advertisedIp\)/);
assert.match(owner,/protected void onNewIntent\(Intent intent\)/);
assert.match(owner,/if\(!java\.util\.Objects\.equals\(oldInvite,newInvite\)\)/);
assert.match(owner,/recreate\(\)/);
assert.match(manifest,/<activity android:name="\.RemoteControlActivity"[\s\S]*?android:launchMode="singleTop"/);
const reach=read('app/src/main/java/es/cinemazero/CinemaRoomReachability.java');
assert.match(reach,/catch\(java\.util\.concurrent\.RejectedExecutionException closing\)/);
assert.match(reach,/lanActionEpoch\.incrementAndGet\(\)/);
assert.match(reach,/actionEpoch!=lanActionEpoch\.get\(\)/);
assert.match(reach,/tab\.getAsInt\(\)!=originTab\|\|step\.getAsInt\(\)!=originStep/);
assert.match(main,/if\(selected!=currentTab\)roomReachability\.invalidate\(\)/);
assert.match(main,/if\(step!=currentSessionStep\)roomReachability\.invalidate\(\)/);
assert(require('../quality/version.cjs').readVersion(read('app/build.gradle')).code>0);
console.log('PASS owner local control: loopback, no browser, no duplicate activity, and guarded lifecycle');
