'use strict';
const fs=require('node:fs');
const assert=require('node:assert/strict');
function read(p){return fs.readFileSync(p,'utf8')}
const manifest=read('app/src/main/AndroidManifest.xml');
const html=read('app/src/main/assets/watch.html');
const host=read('app/src/main/java/es/cinemazero/ShareService.java');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const advertiser=read('app/src/main/java/es/cinemazero/RoomAdvertiser.java');
const banner=read('app/src/main/res/drawable/cinema_tv_banner.xml');
let count=0;
function check(ok,msg){count++;assert(ok,msg)}
check(/android.hardware.touchscreen" android:required="false"/.test(manifest),
 'no touchscreen required for TV');
check(/CATEGORY_LEANBACK_LAUNCHER|android.intent.category.LEANBACK_LAUNCHER/.test(manifest),
 'TV launcher declared');
check(/android:banner="@drawable\/cinema_tv_banner"/.test(manifest),'TV banner linked in manifest');
check(/<vector\b/.test(banner),'Android TV launcher uses Android-native vector drawable');
check(/android:width="320dp"/.test(banner)&&/android:height="180dp"/.test(banner),
 'TV launcher uses correct 320x180 vector aspect ratio');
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
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const gradle=read('app/build.gradle');
check(/roomAdvertiser\.close\(\);roomAdvertiser=null;/.test(host),
 'TV discovery explicit teardown closes advertiser');
check(!/private synchronized void hideTvRoom\(\)\s*\{[^}]*hideTvRoom\(\)/.test(host),
 'TV discovery must never recursively call itself');
check(/new WebView\(this\)/.test(tv)&&/openWebReceiver\(\)/.test(tv),
 'TV provides integrated browser receiver for YouTube and LIVE');
check(/roomUrl\(\)\+"#pin="\+pin/.test(tv),
 'TV web receiver uses PIN fragment rather than query or HTTP header');
check(/request\.isForMainFrame\(\)/.test(tv)&&
 /endpoint\.host\.equals\(next\.getHost\(\)\)/.test(tv),
 'TV browser rejects external main-frame navigations');
check(/onPermissionRequest\(/.test(tv)&&/req\.deny\(\)/.test(tv),
 'TV web receiver does not request camera or microphone');
check(/setMediaPlaybackRequiresUserGesture\(true\)/.test(tv),
 'TV web playback cannot silently autoplay privileged sources');
check(/media3-transformer/.test(gradle)&&/new Transformer\.Builder\(this\)/.test(main),
 'Media3 automatic remux/transcode engine linked');
check(/MimeTypes\.VIDEO_H264/.test(main)&&/MimeTypes\.AUDIO_AAC/.test(main),
 'Export requests interoperable H.264 and AAC');
check(/compatibleMp4\(output\)/.test(main)&&/getUsableSpace\(\)/.test(main),
 'Export verifies codecs and spare storage before sharing');
check(/cancelVideoConversion\(\)/.test(main)&&/mediaTransformer\.cancel\(\)/.test(main),
 'Export supports explicit cancellation and original preservation');
const rtc=read('app/src/main/java/es/cinemazero/LiveRtcHost.java');
const audioCapture=read('app/src/main/java/es/cinemazero/InternalAudioCapture.java');
check(/AudioPlaybackCaptureConfiguration\.Builder\(projection\)/.test(audioCapture)&&
 /USAGE_MEDIA/.test(audioCapture)&&/USAGE_GAME/.test(audioCapture),
 'internal app audio uses Android capture API and only allowed playback usages');
check(/Build\.VERSION\.SDK_INT<29/.test(audioCapture)&&/MediaProjection projection/.test(audioCapture),
 'internal audio only Android 10+ and same screen projection');
check(/FRAME_SAMPLES=960/.test(audioCapture)&&/ENCODING_PCM_16BIT/.test(audioCapture),
 'bounded 20ms 48k PCM16 frames');
check(/changeCaptureFormat\(/.test(rtc)&&/onCapturedContentResize\(/.test(rtc)&&
 /registerDisplayListener\(/.test(rtc)&&/unregisterDisplayListener\(/.test(rtc),
 'MediaProjection dynamically adapts orientation and releases display observer');
check(/id="liveFullscreen"/.test(html)&&/id="liveLandscape"/.test(html)&&
 /id="liveRotate"/.test(html)&&/id="livePip"/.test(html)&&
 /updateLiveLayout\(/.test(html),'LAN LIVE has full viewer orientation toolkit');
check(/internalAudioReady/.test(rtc)&&/DataChannel\.State\.OPEN/.test(rtc)&&
 /bufferedAmount\(\)>160_000L/.test(rtc),
 'WebRTC audio transport drops queued packets instead of growing latency');
check(/getMediaProjection\(\)/.test(rtc)&&/internalCapture\.close\(\)/.test(rtc),
 'internal audio shares capture authorization and is stopped with LIVE');
check(/cz-internal-pcm/.test(html)&&/playLiveInternalPcm\(/.test(html)&&
 /liveAudioCtx\.close\(\)/.test(html),
 'browser has opt-in audio decoder and closes audio on disconnect');
check(/EXTRA_INTERNAL_AUDIO/.test(host)&&/selectedLiveInternal/.test(main),
 'internal audio consent choice passed through foreground service');
console.log('PASS multidevice-contract.test.cjs: '+count+' checks');