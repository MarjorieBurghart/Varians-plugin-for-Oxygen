// SPDX-License-Identifier: Apache-2.0
const fs=require('node:fs'),assert=require('node:assert/strict');
const {verify}=require('../native/Oxygen.cjs');
const source=fs.readFileSync('native/Oxygen.cjs','utf8');
assert.equal(source.split('// Shared reader follows\n')[1],fs.readFileSync('installer/Resultats.html','utf8').split('<script>')[1].split('</script>')[0]);
const original=JSON.parse(fs.readFileSync('Simulation-Retour-0.24.0.json','utf8'));
const test={...original,dragRequested:false,httpsRequested:false,gesture:'',https:'',saved:new Date().toISOString()};
const name='Retour-Varians-Oxygen-0.24.0-'+test.id+'.json';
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
