// SPDX-License-Identifier: Apache-2.0
const fs=require('node:fs'),assert=require('node:assert/strict');
const {verify}=require('../native/Oxygen.cjs');
const source=fs.readFileSync('native/Oxygen.cjs','utf8');
assert.equal(source.split('// Shared reader follows\n')[1],fs.readFileSync('installer/Resultats.html','utf8').split('<script>')[1].split('</script>')[0]);
const original=JSON.parse(fs.readFileSync('Simulation-Retour-0.42.0.json','utf8'));
const test={...original,dragRequested:false,httpsRequested:false,gesture:'',https:'',saved:new Date().toISOString()};
const name='Retour-Varians-Oxygen-0.42.0-'+test.id+'.json';
const check=(v,n=name,start=0)=>verify(JSON.stringify(v),n,start);
assert.throws(()=>check(test));
// Fabricated in memory for unit testing only. Never persist as evidence.
const fixture={...test,test:test.test.replace('Oxygen SIMULATION','Oxygen 29.0')};
assert.equal(check(fixture).status,'OK');
for(const invalid of [{stage:'checkpoint'},{version:'0.23.0'},{controls:''},{csv:''},{dragRequested:true},{httpsRequested:true},{test:fixture.test.replace('vue 2 ','vue 1 ')}])
  assert.throws(()=>check({...fixture,...invalid}));
assert.throws(()=>check(fixture,'wrong.json'));
assert.throws(()=>check(fixture,name,Date.now()+5000));
console.log('OK native reader unit tests only, simulated and incomplete reports rejected');

const old=JSON.stringify(fixture).replaceAll('0.42.0','0.24.0');
const oldName=name.replace('0.42.0','0.24.0');
assert.throws(()=>verify(old,oldName,0));
assert.equal(verify(old,oldName,0,'0.24.0').status,'OK');
assert.throws(()=>verify(old,oldName,0,'0.22.0'));
console.log('OK archived 0.24 reports isolated from current runs');

const previous=JSON.stringify(fixture).replaceAll('0.42.0','0.25.0');
const previousName=name.replace('0.42.0','0.25.0');
assert.throws(()=>verify(previous,previousName,0));
assert.equal(verify(previous,previousName,0,'0.25.0').status,'OK');
console.log('OK archived 0.25 reports isolated from current runs');

const archived26=JSON.stringify(fixture).replaceAll('0.42.0','0.26.0');
const name26=name.replace('0.42.0','0.26.0');
assert.throws(()=>verify(archived26,name26,0));
assert.equal(verify(archived26,name26,0,'0.26.0').status,'OK');
const archived27=JSON.stringify(fixture).replaceAll('0.42.0','0.27.0');
const name27=name.replace('0.42.0','0.27.0');
assert.throws(()=>verify(archived27,name27,0));
assert.equal(verify(archived27,name27,0,'0.27.0').status,'OK');
const archived28=JSON.stringify(fixture).replaceAll('0.42.0','0.28.0');
const name28=name.replace('0.42.0','0.28.0');
assert.throws(()=>verify(archived28,name28,0));
assert.equal(verify(archived28,name28,0,'0.28.0').status,'OK');

const archived29=JSON.stringify(fixture).replaceAll('0.42.0','0.29.0');
const name29=name.replace('0.42.0','0.29.0');
assert.throws(()=>verify(archived29,name29,0));
assert.equal(verify(archived29,name29,0,'0.29.0').status,'OK');

const archived30=JSON.stringify(fixture).replaceAll('0.42.0','0.30.0');
const name30=name.replace('0.42.0','0.30.0');
assert.throws(()=>verify(archived30,name30,0));
assert.equal(verify(archived30,name30,0,'0.30.0').status,'OK');

const archived31=JSON.stringify(fixture).replaceAll('0.42.0','0.31.0');
const name31=name.replace('0.42.0','0.31.0');
assert.throws(()=>verify(archived31,name31,0));
assert.equal(verify(archived31,name31,0,'0.31.0').status,'OK');

const archived32=JSON.stringify(fixture).replaceAll('0.42.0','0.32.0');
const name32=name.replace('0.42.0','0.32.0');
assert.throws(()=>verify(archived32,name32,0));
assert.equal(verify(archived32,name32,0,'0.32.0').status,'OK');

const archived33=JSON.stringify(fixture).replaceAll('0.42.0','0.33.0');
const name33=name.replace('0.42.0','0.33.0');
assert.throws(()=>verify(archived33,name33,0));
assert.equal(verify(archived33,name33,0,'0.33.0').status,'OK');

const archived34=JSON.stringify(fixture).replaceAll('0.42.0','0.34.0');
const name34=name.replace('0.42.0','0.34.0');
assert.throws(()=>verify(archived34,name34,0));
assert.equal(verify(archived34,name34,0,'0.34.0').status,'OK');

const archived35=JSON.stringify(fixture).replaceAll('0.42.0','0.35.0');
const name35=name.replace('0.42.0','0.35.0');
assert.throws(()=>verify(archived35,name35,0));
assert.equal(verify(archived35,name35,0,'0.35.0').status,'OK');

const archived36=JSON.stringify(fixture).replaceAll('0.42.0','0.36.0');
const name36=name.replace('0.42.0','0.36.0');
assert.throws(()=>verify(archived36,name36,0));
assert.equal(verify(archived36,name36,0,'0.36.0').status,'OK');

const archived37=JSON.stringify(fixture).replaceAll('0.42.0','0.37.0');
const name37=name.replace('0.42.0','0.37.0');
assert.throws(()=>verify(archived37,name37,0));
assert.equal(verify(archived37,name37,0,'0.37.0').status,'OK');

const archived38=JSON.stringify(fixture).replaceAll('0.42.0','0.38.0');
const name38=name.replace('0.42.0','0.38.0');
assert.throws(()=>verify(archived38,name38,0));
assert.equal(verify(archived38,name38,0,'0.38.0').status,'OK');

const multiFile={fragments:2,witnesses:3,checks:14,text:7,author:7,depth:2,segments:2,pivots:"A/B",imagePolicy:true,imageHashes:42,capture5Ms:120,capture10Ms:280};
assert.throws(()=>check(fixture,name,1),/XInclude/);
for (const bad of [{capture5Ms:-1},{capture10Ms:undefined},{capture10Ms:0.1},{imageHashes:41},{imagePolicy:false},{imagePolicy:undefined},{segments:1},{pivots:"A/A"},{author:0},{text:0},{depth:1},{checks:6},{fragments:1},{witnesses:1}])
  assert.throws(()=>check({...fixture,multiFile:{...multiFile,...bad}},name,1),/XInclude/);
assert.deepEqual(check({...fixture,multiFile},name,1).multiFile,multiFile);
console.log('OK native XInclude report gate, synthetic only');
const interactive={...fixture,gesture:original.gesture,dragRequested:true,httpsRequested:true,
 https:'Varians pour Oxygen 0.42.0 · HTTPS\nOK BnF-T2 500x700\nOK BnF-P 400x700\nOK IRHT 960x750\n',multiFile};
assert.match(check(interactive).summary,/images 42\/42/);
assert.throws(()=>check(interactive,name,1));
assert.throws(()=>check({...interactive,gesture:'INCOMPLET'}));
assert.throws(()=>check({...interactive,https:'HTTPS incomplet'}));
const prior=JSON.stringify({...interactive,multiFile:undefined}).replaceAll('0.42.0','0.39.0');
assert.match(verify(prior,name.replace('0.42.0','0.39.0'),0,'0.39.0').summary,/XInclude non attesté/);
console.log('OK archived interactive reports with drag and HTTPS, separate from automatic runs');
