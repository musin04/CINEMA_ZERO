import assert from 'node:assert/strict';
import {stableUpdateManifest} from '../update-manifest.mjs';
const valid={packageName:'es.cinemazero',versionCode:46,versionName:'3.2.12',size:1024,sha256:'a'.repeat(64),url:'https://downloads.example.org/cinema.apk'};
assert.deepEqual(stableUpdateManifest(JSON.stringify({...valid,secret:'never broadcast'})),{available:true,...valid});
for(const patch of [{packageName:'other'},{versionCode:'46'},{versionCode:0},{versionCode:2.5},{versionCode:2100000001},{versionName:42},{versionName:'beta'},{size:0},{size:209715201},{sha256:'bad'},{url:'http://downloads.example.org/cinema.apk'},{url:'https://user:pass@downloads.example.org/cinema.apk'},{url:'https://downloads.example.org:8080/a.apk'},{url:'https://downloads.example.org/a.apk#secret'}])assert.deepEqual(stableUpdateManifest(JSON.stringify({...valid,...patch})),{available:false});
for(const raw of ['',null,'null','[]','{','x'.repeat(16385)])assert.deepEqual(stableUpdateManifest(raw),{available:false});
console.log('PASS stable update manifest: strict metadata, no secrets, HTTPS and fail-closed channel');
