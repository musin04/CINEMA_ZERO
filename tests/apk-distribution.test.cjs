'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');

const gradle=read('app/build.gradle');
const ci=read('.github/workflows/apk.yml');
const publisher=read('.github/workflows/release-apk.yml');
const sign=read('.github/workflows/sign-release.yml');
assert.match(gradle,/versionCode\s+46/);
assert.match(gradle,/versionName '3\.2\.12'/);
assert.match(gradle,/providers\.gradleProperty\('cinemaAbiSplits'\)/);
assert.match(gradle,/universalApk true/);
for(const arch of ['arm64-v8a','armeabi-v7a','x86','x86_64']) {
  assert.ok(gradle.includes(arch),'Missing supported ABI '+arch);
}
assert.match(gradle,/minifyEnabled true/);
assert.match(gradle,/shrinkResources true/);
assert.ok(fs.existsSync('app/proguard-rules.pro'));
assert.match(read('app/proguard-rules.pro'),/org\.webrtc/);
assert.match(ci,/-PcinemaAbiSplits=true :app:assembleDebug/);
assert.match(ci,/APK_BYTES universal=/);
assert.match(ci,/app-universal-debug\.apk/);
assert.match(ci,/app-arm64-v8a-debug\.apk/);
assert.match(ci,/app-armeabi-v7a-debug\.apk/);
assert.match(ci,/app-x86_64-debug\.apk/);
assert.match(ci,/apksigner|APKSIGNER/);
assert.match(ci,/assembleRelease/);
assert.match(ci,/NEXUS-RELEASE-UNSIGNED-DO-NOT-INSTALL/);
assert.match(publisher,/github\.event\.workflow_run\.conclusion == 'success'/);
assert.match(publisher,/app-debug\.apk/);
assert.match(publisher,/app-arm64-v8a-debug\.apk/);
assert.match(publisher,/app-armeabi-v7a-debug\.apk/);
assert.match(publisher,/SHA256SUMS\.txt/);
assert.match(sign,/:app:assembleRelease/);
assert.ok(!sign.includes('cinemaAbiSplits=true'),'Signing workflow must stay universal');
console.log('APK distribution contracts PASS (universal, ARM64, ARM32, R8, signing, hashes)');
