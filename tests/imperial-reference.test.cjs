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
console.log('PASS Imperial reference: real navigation, source-scoped timeline pins, evidence-based state');
