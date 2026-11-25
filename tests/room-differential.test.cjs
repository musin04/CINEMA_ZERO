'use strict';
const {spawnSync}=require('node:child_process');
const {verifyCinemaModel}=require('./formal-room-model.test.cjs');
const {report,cases,expected}=verifyCinemaModel(true);
const classes=process.argv[2]||'.test-classes';
const probe=spawnSync('java',['-ea','-cp',classes,'RoomDifferentialProbe'],{
    input:cases.map(trace=>trace.join(',')).join('\n')+'\n',
    encoding:'utf8',timeout:180000,maxBuffer:32*1024*1024
});
if(probe.error)throw probe.error;
if(probe.status!==0)throw new Error('Concrete Java probe failed: '+probe.stderr);
const observed=probe.stdout.trimEnd().split(/\r?\n/);
if(observed.length!==cases.length)throw new Error('Unexpected trace count: '+observed.length);
let comparisons=0;
let shortest=null;
const fields=['mode','queueIndex','autoNext','pendingRevision','authenticated','guestControls',
    'revisionDelta','sourceEpochDelta','queueRevisionDelta','sourceId','denied'];
for(let i=0;i<cases.length;i++){
    const actual=observed[i].split(';');
    if(actual.length!==expected[i].length)throw new Error('Unexpected trace length: '+cases[i].join(','));
    for(let j=0;j<actual.length;j++){
        comparisons++;
        if(actual[j]!==expected[i][j]){
            const trace=cases[i].slice(0,j+1);
            const wanted=expected[i][j].split(',');
            const got=actual[j].split(',');
            const differences=fields.flatMap((field,k)=>wanted[k]===got[k]?[]:[{field,expected:wanted[k],actual:got[k]}]);
            if(!shortest||trace.length<shortest.trace.length)shortest={trace,differences};
        }
    }
}
if(shortest)throw new Error('Differential counterexample: '+JSON.stringify(shortest,null,2));
console.log(JSON.stringify({states:report.baseline.states,reachableEdges:cases.length,
    concreteTransitionComparisons:comparisons,fieldComparisons:comparisons*fields.length,
    deviations:0},null,2));
