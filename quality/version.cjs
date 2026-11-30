'use strict';
const fs=require('node:fs');
function readVersion(gradle){
 const names=[...gradle.matchAll(/^\s*versionName\s+'(\d+\.\d+\.\d+)'\s*$/gm)];
 const codes=[...gradle.matchAll(/^\s*versionCode\s+(\d+)\s*$/gm)];
 if(names.length!==1||codes.length!==1)throw Error('Expected exactly one Android versionName and versionCode');
 const name=names[0][1],code=Number(codes[0][1]);
 if(!Number.isSafeInteger(code)||code<1||code>2100000000||name.split('.').some(n=>!Number.isSafeInteger(Number(n))||String(Number(n))!==n))throw Error('Invalid Android version');
 return {name,code};
}
if(require.main===module){
 const field=process.argv[2];if(!['name','code'].includes(field))throw Error('Specify name or code');
 console.log(readVersion(fs.readFileSync('app/build.gradle','utf8'))[field]);
}
module.exports={readVersion};
