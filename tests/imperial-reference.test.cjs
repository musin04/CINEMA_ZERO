'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const s=fs.readFileSync('app/src/main/assets/watch.html','utf8');
const start=s.indexOf('function imperialPins('),end=s.indexOf('\n}',start)+2;
const pins=new Function(s.slice(start,end)+';return imperialPins')();
assert.deepEqual(pins([{kind:'moment',sourceId:3,positionSeconds:25},{kind:'moment',sourceId:3,positionSeconds:25},{kind:'moment',sourceId:4,positionSeconds:10},{kind:'moment',sourceId:3,positionSeconds:101},{kind:'chat',sourceId:3,positionSeconds:10}],3,100),[{time:25,percent:25}]);
assert.deepEqual(pins([],3,Infinity),[]);
assert.deepEqual(pins([{kind:'moment',sourceId:3,positionSeconds:20}],4,100),[]);
for(const id of ['imperialRailMoments','imperialRailIntelligence','imperialRailRoom','imperialRailSettings','imperialCardMoments','imperialCardIntelligence','imperialCardContinuity','imperialCardGuardian','imperialCardEverywhere','imperialCardZeroConfig','imperialCardOfflineFirst','imperialCardSocial','sideMoments','imperialDiagnostics']){
 assert.equal((s.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id+' duplicate/missing');
 assert(s.includes(id+':')||s.includes("'"+id+"'"),id+' not wired');
}
assert(s.includes('data-pane=moments'));
assert(s.includes(':not(#cinemaMoments):not(#socialStatus):not(#socialModeration)'));
assert(s.includes('id="cinemaCompass" open'));
assert(s.includes('id="imperialConnection"')&&s.includes('id="imperialAdaptive"'));
for(const id of ['imperialIntroWatch','imperialIntroChat','imperialIntroMoment','imperialIntroDevices','imperialIntroQuality','imperialIntroPrivacy','imperialInlineVolume','imperialInlineCC']){assert.equal((s.match(new RegExp('id="'+id+'"','g'))||[]).length,1);assert(s.includes(id+':')||s.includes("'"+id+"'"));}
assert(s.includes('16.5fr) minmax(0,48fr) minmax(0,14.3fr) minmax(0,17.1fr)'));
assert(s.includes("ring.setAttribute('data-health'"));
const tv=fs.readFileSync('app/src/main/java/es/cinemazero/TvRoomActivity.java','utf8');
assert(tv.includes('0xff161129,0xff725095')&&!tv.includes('0xff101A2A,0xff476783'));
assert(tv.includes('brand.setImageResource(R.drawable.cz_pro_mark)'));
const notice=fs.readFileSync('app/src/main/java/es/cinemazero/CinemaNotice.java','utf8');
assert(notice.includes('CinemaDialog.CARD,CinemaDialog.SURFACE'));
assert(s.includes('.app .live-section:fullscreen,.app .live-section.live-expanded{background:#080612!important}'));
const native=fs.readFileSync('app/src/main/java/es/cinemazero/NativePlayerActivity.java','utf8');
assert(native.includes('logo.setImageResource(R.drawable.cz_pro_mark)'));
assert(native.includes('header.setPadding(dp(18),dp(18),dp(64),dp(12))'));
assert(native.includes('new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.RIGHT)'));
assert(s.includes('gateImperialBrand')&&s.includes('max-height:100%;overflow:auto;overscroll-behavior:contain'));
const scrollStart=s.indexOf('function chatScrollTarget('),scrollEnd=s.indexOf('\n}',scrollStart)+2;
const scrollTarget=new Function(s.slice(scrollStart,scrollEnd)+';return chatScrollTarget')();
assert.equal(scrollTarget({nearBottom:true,previousTop:0,height:800,clientHeight:200}),600);
assert.equal(scrollTarget({nearBottom:false,previousTop:210,height:800,clientHeight:200,anchorBefore:100,anchorAfter:50}),160);
assert.equal(scrollTarget({nearBottom:false,previousTop:10,height:800,clientHeight:200,anchorBefore:100,anchorAfter:0}),0);
assert.equal(scrollTarget({nearBottom:false,previousTop:300,height:400,clientHeight:200}),200);
assert(s.includes('chatPending===0')&&s.includes('id="socialCatchUp"'));
console.log('PASS Imperial reference: real navigation, source-scoped timeline pins, native surfaces, compact dialogs and chat anchoring');
