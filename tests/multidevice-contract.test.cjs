'use strict';
const fs=require('node:fs');
const assert=require('node:assert/strict');
function read(p){return fs.readFileSync(p,'utf8')}
const manifest=read('app/src/main/AndroidManifest.xml');
const html=read('app/src/main/assets/watch.html');
const host=read('app/src/main/java/es/cinemazero/ShareService.java');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const advertiser=read('app/src/main/java/es/cinemazero/RoomAdvertiser.java');
const banner=fs.readFileSync('app/src/main/res/drawable-xhdpi/cinema_tv_banner.png');
let count=0;
function check(ok,msg){count++;assert(ok,msg)}
check(/android.hardware.touchscreen" android:required="false"/.test(manifest),
 'no touchscreen required for TV');
check(/CATEGORY_LEANBACK_LAUNCHER|android.intent.category.LEANBACK_LAUNCHER/.test(manifest),
 'TV launcher declared');
check(/android:banner="@drawable\/cinema_tv_banner"/.test(manifest),'TV banner linked in manifest');
check(banner.subarray(1,4).toString()==='PNG','banner is valid PNG resource');
check(banner.readUInt32BE(16)===320&&banner.readUInt32BE(20)===180,
 'TV launcher 320x180 raster banner');
check(/android.permission.CHANGE_WIFI_MULTICAST_STATE/.test(manifest),
 'mDNS discovery permission');
check(/new NsdManager.DiscoveryListener/.test(tv),'TV discovers Wi-Fi sessions');
check(/TvRoomLink\.parse\(raw\)/.test(tv),'TV validates all typed invitations');
check(/X-Cinema-Control/.test(tv)&&/Cookie/.test(tv),'native room authentication and CSRF header');
check(/DefaultHttpDataSource.Factory/.test(tv)&&/setDefaultRequestProperties/.test(tv),
 'Media3 carries session cookie for HLS segments');
check(/onKeyDown\(/.test(tv)&&/KEYCODE_MEDIA_PLAY_PAUSE/.test(tv),'TV remote media keys');
check(/void onBackPressed\(/.test(tv),'TV remote BACK leaves cinema');
check(/getPlaybackParameters/.test(tv)&&/Math.abs\(drift\)>1250/.test(tv),
 'TV playback compensates source drift');
check(/ACTION_TV_DISCOVERY/.test(host)&&/postDelayed\(hideTvRunnable,5\*60\*1000L\)/.test(host),
 'TV discovery is explicit and time limited');
check(/\.putLong\("tvDiscoverUntil",0\)/.test(host),'TV visibility cleared on room shutdown');
check(/setAttribute\("room",token\)/.test(advertiser),'mDNS only publishes routing ID');
check(!/setAttribute\("pin"|setAttribute\("owner"/.test(advertiser),
 'mDNS must never expose PIN or host secret');
check(/id="tvModeToggle"/.test(html),'web interface supports TV view');
check(/function moveRemoteFocus\(/.test(html),'web remote can move focus');
check(/body\.tv-mode.*focus-visible/.test(html),'TV focus clearly highlighted');
check(/min-width:731px/.test(html),'tablet responsive breakpoint');
console.log('PASS multidevice-contract.test.cjs: '+count+' checks');