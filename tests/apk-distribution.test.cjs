'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');

const gradle=read('app/build.gradle');
const ci=read('.github/workflows/apk.yml');
const publisher=read('.github/workflows/release-apk.yml');
const sign=read('.github/workflows/sign-release.yml');
const {readVersion}=require('../quality/version.cjs');
const version=readVersion(gradle);
// Independent version progression gate for the current candidate; other contracts use the same parser.
assert.deepEqual(version,{name:'3.2.12',code:46});
assert.deepEqual(readVersion("versionName '4.1.0'\nversionCode 46\n"),{name:'4.1.0',code:46});
for(const bad of ["versionCode 0\nversionName '4.1.0'", "versionCode 46\nversionCode 47\nversionName '4.1.0'", "versionCode 46\nversionName '04.1.0'"])assert.throws(()=>readVersion(bad));
for(const workflow of [ci,read('codemagic.yaml')]){assert(workflow.includes('node quality/version.cjs code'));assert(workflow.includes('node quality/version.cjs name'));}
assert(ci.includes('dist-pr/QUALITY-REPORT.json')&&ci.includes('dist-pr/BUILD-INFO.txt'),'PR candidate provenance retained');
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
assert.match(ci,/cp \.quality-report\.json dist-ci\/QUALITY-REPORT\.json/);
assert.match(publisher,/quality\/release-policy\.cjs/);
assert.match(publisher,/--prerelease --latest=false/);
assert.doesNotMatch(publisher,/--clobber/);
assert.match(sign,/github\.ref == 'refs\/heads\/main'/);
assert.match(sign,/NEXUS_SIGNER_SHA256/);
assert.match(sign,/--print-certs/);
assert.match(sign,/BUILD-INFO\.txt/);
const {candidateTag,verifyReport}=require('../quality/release-policy.cjs');
const crypto=require('node:crypto'),raw=read('quality/contracts.json'),manifest=JSON.parse(raw),sha='a'.repeat(40);
const report={schema:1,commit:sha,mode:'candidate',automated:'passed',productionCertified:false,contractDigest:crypto.createHash('sha256').update(raw).digest('hex'),passed:manifest.groups.flatMap(g=>['java','js'].flatMap(kind=>g[kind].map(name=>({group:g.id,kind,name})))),physicalEvidence:manifest.physicalEvidence.map(id=>({id,status:'not_verified'}))};
assert.equal(candidateTag(version.name,sha),'v'+version.name+'-beta.'+sha);
assert(verifyReport(report,raw,sha));
for(const invalid of [{...report,commit:'b'.repeat(40)},{...report,mode:'release'},{...report,contractDigest:'bad'},{...report,passed:report.passed.slice(1)},{...report,physicalEvidence:[]},{...report,productionCertified:true}])assert.throws(()=>verifyReport(invalid,raw,sha));
assert.throws(()=>candidateTag('invalid',sha));
console.log('APK distribution contracts PASS (universal, ARM64, ARM32, R8, signing, hashes, immutable beta and evidence)');

const updater=read('app/src/main/java/es/cinemazero/CinemaUpdateActivity.java'),manifestXml=read('app/src/main/AndroidManifest.xml');
for(const contract of ['setInstanceFollowRedirects(false)','MessageDigest.getInstance("SHA-256")','getPackageArchiveInfo','FLAG_DEBUGGABLE','getApkContentsSigners','canRequestPackageInstalls','version(candidate)<=version(current)','expectedName.equals(candidate.versionName)','new ScrollView(this)'])assert(updater.includes(contract),'missing updater safeguard '+contract);
assert(manifestXml.includes('android:name=".CinemaUpdateActivity" android:exported="false"'));
assert(manifestXml.includes('android:authorities="${applicationId}.updates" android:exported="false"'));
assert.match(read('app/src/main/res/xml/cinema_update_paths.xml'),/<cache-path name="verified_updates" path="cinema-updates\/"\s*\/>/);
assert(read('app/src/main/java/es/cinemazero/MainActivity.java').includes('CinemaUpdateActivity.class'));

const direct=read('.github/workflows/candidate-direct.yml');
assert(ci.includes('inputs.publish_direct')&&ci.includes("github.event_name == 'workflow_dispatch'"));
assert(direct.includes('gh release create')&&direct.includes('--draft --prerelease --latest=false'));
assert(direct.includes('quality/release-policy.cjs')&&direct.includes('gh repo view')&&!direct.includes('upload-artifact'));
assert(!direct.includes('NEXUS_KEYSTORE')&&!direct.includes('--clobber'));
for(const workflow of [ci,publisher,sign,direct])for(const line of workflow.split('\n').filter(l=>l.trim().startsWith('uses:')||l.trim().startsWith('- uses:')))if(!line.includes('uses: ./'))assert(/@[a-f0-9]{40}(?:\s|$)/.test(line),'unpinned action '+line);

for(const step of ['Preserve non-installable unsigned release for owner signing','Stage verified main installation artifacts','Publish installation APK']){
 const at=ci.indexOf('- name: '+step);assert(at>=0);assert(ci.slice(at,ci.indexOf('\n',ci.indexOf('\n',at)+1)).includes('&& !(github.event_name == \'workflow_dispatch\' && inputs.publish_direct)'),step+' must not depend on artifact quota for direct beta');
}

assert(direct.includes("github.event_name == 'push'")&&direct.includes("contains(github.event.head_commit.message, '[publish-public-beta]')"));
assert(direct.includes("github.repository == 'musin04/CINEMA_ZERO'")&&!direct.includes('pull_request:'));
assert(direct.includes(':app:assembleRelease')&&direct.includes('app-release-unsigned.apk'),'direct public beta must also verify a Release build');

assert.match(direct,/^    branches: \[feat\/cinema-pro-ecosystem-20261128\]$/m,'valid explicit candidate push filter');

assert(direct.includes('--jq .isPrivate)" = false'),'publication must match the public repository');
assert(direct.includes('fetch-depth: 0')&&direct.includes('bash quality/scan-git-secrets.sh'),'public publication requires a history scan');
assert(!/\$\{\{\s*secrets(?:\.|\[)/.test(direct)&&!direct.includes('pull_request_target:'),'public beta must not access production secrets or run privileged fork PRs');

for(const workflow of [ci,direct,sign]){
 assert(workflow.includes('node quality/verify-gradle-wrapper.cjs'));
 assert(workflow.includes('./gradlew --no-daemon :app:lintDebug :app:lintRelease'));
 assert(!workflow.includes("gradle-version: '8.11.1'"));
}
assert(sign.indexOf(':app:lintDebug')<sign.indexOf('Validate legitimate signing secrets'),'lint must run before signing secrets');
