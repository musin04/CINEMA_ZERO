import assert from 'node:assert/strict';
import fs from 'node:fs';import vm from 'node:vm';
const source=fs.readFileSync(new URL('../watch/viewer.js',import.meta.url),'utf8');
const ctx=vm.createContext({});
vm.runInContext(source.slice(source.indexOf('function summarizeLiveStats('),source.indexOf('async function exportLiveMetrics(')),ctx);
const stats=new Map([
 ['transport',{type:'transport',selectedCandidatePairId:'pair'}],
 ['pair',{type:'candidate-pair',localCandidateId:'l',remoteCandidateId:'r',currentRoundTripTime:.045}],
 ['l',{candidateType:'host',address:'PRIVATE_IP'}],['r',{candidateType:'relay',address:'RELAY_IP'}],
 ['v',{type:'inbound-rtp',kind:'video',framesDecoded:200,framesPerSecond:25,jitter:.006,bytesReceived:20000,ssrc:123}]
]);
let s=ctx.summarizeLiveStats(stats,{totalVideoFrames:201,droppedVideoFrames:1},1500);
assert.equal(s.route,'relay');assert.equal(s.rttMs,45);assert.equal(s.jitterMs,6);assert.equal(s.framesPerSecond,25);
assert.equal(s.packetsLost,null);assert(!JSON.stringify(s).includes('PRIVATE_IP'));assert(!JSON.stringify(s).includes('RELAY_IP'));
assert.equal(ctx.summarizeLiveStats(new Map(),null,0).route,'unknown');
assert.equal(ctx.rtcConfig({iceServers:[]},true).iceTransportPolicy,'relay');
assert.equal(ctx.rtcConfig({iceServers:[]},false).iceTransportPolicy,undefined);
assert.equal(ctx.livePacketLossPercent({packetsLost:2,packetsReceived:100},{packetsLost:7,packetsReceived:195}),5);
assert.equal(ctx.livePacketLossPercent({packetsLost:7,packetsReceived:100},{packetsLost:2,packetsReceived:195}),null);
assert.equal(ctx.livePacketLossPercent({packetsLost:null,packetsReceived:100},{packetsLost:2,packetsReceived:195}),null);
assert.equal(ctx.livePacketLossPercent({packetsLost:0,packetsReceived:1},{packetsLost:0,packetsReceived:1}),null);
console.log('PASS private local WebRTC metrics and explicit relay configuration');
