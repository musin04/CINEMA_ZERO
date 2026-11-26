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
// NEXUS 2.4: native smartphone remote + owner-authenticated continuity + silent tablet.
const handset=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const server=read('app/src/main/java/es/cinemazero/core/RoomHttpServer.java');
const room=read('app/src/main/java/es/cinemazero/core/SharedRoom.java');
const sockets=read('app/src/main/java/es/cinemazero/core/RoomSocketBridge.java');
check(/android:name="\.RemoteControlActivity"/.test(manifest)&&
 /android:exported="false"/.test(manifest),'host mobile controller stays internal');
check(/openEcosystem\(\)/.test(main)&&
 /RemoteControlActivity\.EXTRA_OWNER_INVITE/.test(main),
 'the owner home tile must open actual native controller');
check(/TvRoomLink\.parse\(invite\)/.test(handset)&&
 /ownerSecret\.matches\("\[0-9a-f\]\{64\}"\)/.test(handset),
 'native host controller verifies LAN and rejects missing owner key');
check(/X-Cinema-Owner/.test(handset)&&/X-Cinema-Control/.test(handset)&&
 /room\.access\.isOwner|room\.canControl/.test(server),
 'phone remote uses session and owner authorization');
check(/action\("control","play"/.test(handset)&&
 /action\("control","pause"/.test(handset)&&/action\("queue","next"/.test(handset),
 'phone has actual shared play, pause and next controls');
check(/private void handoff\(String id\)/.test(handset)&&
 /post\("\/api\/display",data\)/.test(handset),
 'phone can actually designate a connected TV for continuity');
check(/path\.equals\("\/api\/display\/"/.test(server)&&
 /room\.selectPrimaryDisplay\(/.test(server),
 'server includes owner-protected primary display endpoint');
check(/device=tv/.test(tv)&&
 /primaryDisplayId/.test(tv)&&/Math\.abs\(drift\)>1250/.test(tv),
 'TV identifies itself, receives selected role and retains clock correction');
check(/primaryDisplayId/.test(room)&&/deviceRevision/.test(room)&&
 /deviceRevision!=lastDevices/.test(sockets),
 'TV handoff publishes device changes independently of media playhead');
check(/id="companionIntro"/.test(html)&&
 /id="companionTitle"/.test(html)&&
 /id="companionDisplay"/.test(html)&&
 /id="companionWatchHere"/.test(html),
 'tablet companion has now-playing status and explicit watch-here option');
check(/companion:\['companionIntro','socialSection','queueSection','roomPeople'\]/.test(html)&&
 /currentScreen==='companion'\)return 'ready'/.test(html),
 'second screen keeps chat, queue and presence without local video');
check(/'device='\+\(currentScreen==='companion'\?'tablet':'browser'\)/.test(html),
 'tablet reports an explicit device role');
check(/if\(currentScreen==='companion'\)\{[\s\S]*?activeSourceId=shared\.source\.id;/.test(html)&&
 /previous==='companion'&&roomAuthorized/.test(html),
 'companion does not download video but may switch to playback explicitly');
check(/currentRoomUrl\+"&view=companion"/.test(main)&&
 /!ownerRoomUrl\.equals|Never include the owner's remote-control secret/.test(main),
 'tablet invitations must contain guest PIN, never owner credentials');
// The same APK also contains a safe tablet companion, not just a browser URL.
const tabletApp=read('app/src/main/java/es/cinemazero/TabletCompanionActivity.java');
check(/android:name="\.TabletCompanionActivity"/.test(manifest)&&
 /android:windowSoftInputMode="adjustResize"/.test(manifest),
 'the native tablet companion must be installable and keyboard-aware');
check(/TvRoomLink\.parse\(invitation\(/.test(tabletApp)&&
 /validPin\(endpoint\.pin\)/.test(tabletApp),
 'tablet accepts only tokenized private LAN rooms with six-digit PIN');
check(/endpoint\.roomUrl\(\)\+"#pin="\+endpoint\.pin\+"&view=companion"/.test(tabletApp),
 'tablet opens only the guest companion view, never host owner URL');
check(/request\.isForMainFrame\(\)/.test(tabletApp)&&
 /endpoint\.host\.equals\(uri\.getHost\(\)\)/.test(tabletApp)&&
 /endpoint\.port!=uri\.getPort\(\)/.test(tabletApp),
 'WebView must refuse off-LAN and off-room main frame navigations');
check(/setAllowFileAccess\(false\)/.test(tabletApp)&&
 /setAllowContentAccess\(false\)/.test(tabletApp)&&
 /onPermissionRequest\(PermissionRequest request\)/.test(tabletApp)&&
 /request\.deny\(\)/.test(tabletApp),
 'companion may not access local files, microphone, camera or arbitrary content');
check(/setMediaPlaybackRequiresUserGesture\(true\)/.test(tabletApp)&&
 /setDomStorageEnabled\(true\)/.test(tabletApp),
 'companion supports authenticated chat without unauthorized autoplay');
check(/private void openTabletCompanion\(\)/.test(main)&&
 /new Intent\(this,TabletCompanionActivity\.class\)/.test(main),
 'native tablet role must be reachable from the ecosystem navigation');
check(/versionCode\s+46/.test(gradle)&&
 /versionName '3\.2\.12'/.test(gradle),
 'AURA APK version must match 3.1.0');
// NEXUS 2.5 — Cast requires an official sender and *source-bound* room media.
const castApi=read('app/src/main/java/es/cinemazero/core/CastTickets.java');
check(/media3-cast/.test(gradle)&&
 /androidx\.media3\.cast\.DefaultCastOptionsProvider/.test(manifest),
 'official Google Cast sender with default media receiver');
check(/extends FragmentActivity/.test(handset)&&
 /MediaRouteButton/.test(handset)&&
 /CastButtonFactory\.setUpMediaRouteButton/.test(handset),
 'mobile uses real Cast discovery rather than fake receiver list');
check(/MediaLoadRequestData\.Builder/.test(handset)&&
 /setCurrentTime\(/.test(handset)&&
 /RemoteMediaClient/.test(handset),
 'Cast receiver loads content at the shared room playhead');
check(/post\("\/api\/cast"/.test(handset)&&
 /action","revoke"/.test(handset)&&
 /castSourceUrl/.test(handset),
 'Cast owner grants are revoked when disconnecting');
check(/new CastTickets\(\)/.test(server)&&
 /path\.equals\("\/api\/cast\/"/.test(server)&&
 /path\.equals\("\/cast\/"/.test(server),
 'LAN server supports owner-issued capability and cast-only media path');
check(/MessageDigest\.isEqual/.test(castApi)&&
 /TTL_MS=4\*60\*60\*1000L/.test(castApi)&&
 /sourceId!=itemId/.test(castApi),
 'media bearer is constant-time verified, expires and binds to exact item');
check(/streamLocal\(output,source\.file,headers\.get\("range"\),head,true\)/.test(server)&&
 /Access-Control-Allow-Origin/.test(server)&&
 /castTickets\.close\(\)/.test(server),
 'Cast receives HTTP Range/CORS while owner can revoke on room shutdown');

// Native phone viewport must not trap the reference layout inside a 265dp preview.
check(/addJavascriptInterface\(new LiveViewportBridge\(\),"CinemaLiveViewport"\)/.test(tv),
 'native LIVE receiver exposes a layout-only viewport bridge');
check(/!webReceiverActive\|\|!liveReceiverChosen\|\|endpoint==null/.test(tv)&&
 /url\.split\("\[\?#\]",2\)\[0\]\.equals\(endpoint\.roomUrl\(\)\)/.test(tv),
 'viewport expansion is limited to the current authorized LIVE receiver');
check(/menuPane\.setVisibility\(View\.GONE\)/.test(tv)&&
 /screen\.setLayoutParams\(wide\?new LinearLayout\.LayoutParams\(0,-1,1\):new LinearLayout\.LayoutParams\(-1,0,1\)\)/.test(tv),
 'phone and TV LIVE can occupy the entire native viewport');
check(/screen\.setLayoutParams\(previousReceiverLayout\)/.test(tv)&&
 /menuPane\.setVisibility\(previousMenuVisibility\)/.test(tv),
 'native chrome and layout restored after fullscreen');
check(/onConfigurationChanged\(Configuration configuration\)/.test(tv)&&
 /android:configChanges="orientation\|screenSize\|keyboardHidden\|screenLayout"/.test(manifest),
 'device rotation retains the active WebView instance');
check(/liveNativeViewport\(true\)/.test(html)&&/liveNativeViewport\(false\)/.test(html),
 'web fullscreen state is propagated to embedded Android receiver');

check(/movieFullscreen\(boolean enabled\)/.test(tv)&&/movieNativeViewport\(true\)/.test(html)&&/movieNativeViewport\(false\)/.test(html),
 'movie theater uses the actual Android viewport and restores it on exit');
check(/phoneWeb=webMovieCompatible&&!webMovieOptOut/.test(tv)&&/FEATURE_LEANBACK/.test(tv),
 'compatible phone media uses shared Imperial receiver while TV retains native Media3');
check(/webMovieOptOut=true;/.test(tv)&&/activeSource=-1;pollRoom\(true\)/.test(tv),
 'native compatibility fallback remains actionable');
check(/setPhoneWebWorkspace\(true\)/.test(tv)&&/if\(phoneWebWorkspace\)\{setPhoneWebWorkspace\(false\);return;\}/.test(tv),
 'Android workspace fills the phone and Back restores controls without replacing WebView');
check(/loaded\.split\("\[\?#\]",2\)\[0\]\.equals\(endpoint\.roomUrl\(\)\)/.test(tv)&&
 /Browser owns the media transitions and preserves chat draft/.test(tv),
 'same-room phone transitions avoid loading another browser document');
check(/ultimateSyncMini\(\)/.test(html)&&/ultimateMiniSource/.test(html)&&/ultimateVideoExpand/.test(html)&&/ultimateLiveExpand/.test(html),
 'conversation provides persistent mini-player for videos and LIVE');
console.log('PASS multidevice-contract.test.cjs: '+count+' checks');