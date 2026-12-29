// SPDX-License-Identifier: Apache-2.0
const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const analyse=vm.runInNewContext(fs.readFileSync('installer/Resultats.html','utf8').split('<script>')[1].split('</script>')[0]+'\nanalyse');
const csv=fs.readFileSync('Simulation-Swing-0.27.0.csv','utf8');
function log(n){
 let t=['Varians pour Oxygen 0.27.0','2026-12-27T00:00:00Z','Oxygen SIMULATION | écrans '+n];
 for(let i=1;i<=32;i++)t.push('OK vue '+i+' détachée et rattachée écran '+((i-1)%n+1));
 for(let mode of ['Text','Author'])for(let i=1;i<=n;i++)
 t.push('OK '+mode+' écran '+i+' fenêtre java.awt.Rectangle[x='+(-1000*i)+',y=20,width=560,height=700] échelle 1.5 B1 → B2 → zoom → XML');
 t.push((n===1?'PARTIEL · un écran':'OK · parcours multiécran')+' · '+2*n+'/'+2*n);
 return t.join('\n')
}
const t=log(3),net='Varians pour Oxygen 0.27.0 · HTTPS\nOK BnF-T2 500x700\nOK BnF-P 400x700\nOK IRHT 960x750';
assert.equal(analyse(t,csv,net).rows.length,9);
assert(analyse(t,csv,net).summary.includes('3/3'));
assert(analyse(t,csv,net.replace('IRHT','autre')).summary.includes('à contrôler'));
assert(analyse(log(1),csv.split('\n').filter((s,i)=>!i||s.split(';')[2]==='1').join('\n')).summary.includes('Partiel'));
for(const v of [t.replace('vue 5','vue 4'),t.replace('Author','Text'),t.replaceAll('-2000','-1000'),t.replace('0.27.0','0.13.0'),t.replace('OK ·','INCOMPLET ·'),t.replace('échelle 1.5','échelle 0')])assert.throws(()=>analyse(v,csv));
for(const v of [csv.replace('Text;1;2','Text;1;1'),csv.replace('Author;10;','Author;1;'),csv.replace(/Text;1;1;1;\d+/,'Text;1;1;1;0'),csv.trim().split('\n').slice(0,-1).join('\n')])assert.throws(()=>analyse(t,v));
console.log('OK modèle simulé 3 écrans et 60 mesures Swing, 1 écran partiel, HTTPS distinct, 10 altérations refusées')
const group=vm.runInNewContext(fs.readFileSync('installer/Resultats.html','utf8').split('<script>')[1].split('</script>')[0]+'\ngroup');
group(['Test-Oxygen-0.27.0-123.txt','Geste-Oxygen-0.27.0-123.txt','Mesures-Oxygen-0.27.0-123.csv']);
assert.throws(()=>group(['Test-Oxygen-0.27.0-123.txt','Mesures-Oxygen-0.27.0-124.csv']));
assert.throws(()=>group(['Test-Oxygen-0.27.0-123.csv']));
const bundle=vm.runInNewContext(fs.readFileSync('installer/Resultats.html','utf8').split('<script>')[1].split('</script>')[0]+'\nbundle');
const raw=fs.readFileSync('Simulation-Retour-0.27.0.json','utf8'),v=JSON.parse(raw),g=v.gesture;
assert.equal(bundle(raw).rows.length,15);
assert(bundle(raw).summary.includes('SIMULATION HORS ÉCRAN'));
assert(bundle(raw).summary.includes('sortie robot · retour guidé'));
function result(fields){return bundle(JSON.stringify({...v,...fields}))}
assert(result({gesture:g.replace('guidé','robot')}).summary.includes('retour robot'));
assert(result({gesture:''}).summary.includes('Geste demandé et absent'));
assert(result({httpsRequested:true,https:net}).summary.includes('HTTPS 3/3'));
for(const bad of [g.replace('OK','INCOMPLET'),g.replace('robot','inconnu'),g.replace('Author 1 1 1.0','Author 1 1 1.5'),g.replace('Text 3 10','Text 2 10'),g.replace('retour guidé\n',''),g.replace(/Text 1 5 .*\n/,''),g.replace('Text 1 2 ','Text 1 1 '),g.replace(/Author 1 1 1.0 \d+/,'Author 1 1 1.0 0')]){
 const r=result({gesture:bad});assert(r.summary.includes('Geste incomplet'));assert.equal(r.rows.length,9)
}
for(const bad of [{version:'0.15.0'},{id:'a'},{dragRequested:false},{csv:null},{test:v.test.replace('échelle 1.0','échelle 1.8')}] )assert.throws(()=>result(bad));
console.log('OK export Java relu par Node, 120 rendus simulés, 8 erreurs de geste isolées, 5 retours invalides refusés')
for(const n of [1,2,3,8,32]){
 let csvMock=[csv.split('\n')[0]],gMock=['Varians 0.27.0 · glisser','sortie robot'];
 for(let mode of ['Text','Author'])for(let k=1;k<=10;k++)for(let i=1;i<=n;i++)csvMock.push([mode,k,i,i,1000000*k*i,1024].join(';'));
 for(let mode of ['Author','Text'])for(let i=1;i<=n;i++)for(let k=1;k<=10;k++)gMock.push([mode,i,k,1.5,1000000*k*i].join(' '));
 gMock.push('retour robot','OK');
 let controls=v.controls.split('\n').slice(0,32);
 for(const mode of ['Text','Author']){
  for(let i=1;i<=n;i++)for(const stage of ['B1','Manuel','B2','Etroit','Retour','Page','Lignes'])
    controls.push([mode,i,stage,stage==='Etroit'?440:520,450].join(' '));
  controls.push('groupe '+mode+' '+Math.max(2,n));
 }
 let r=result({controls:controls.join('\n'),screens:Array.from({length:n},(_,i)=>[-1000*(i+1),0,1000,900,1.5,1.5]),test:log(n),csv:csvMock.join('\n'),gesture:gMock.join('\n')});
 assert.equal(r.rows.length,1+4*n+(n===1?0:2));
 assert.equal(r.rows.at(-1)[2],(5.5*n).toLocaleString('fr-FR'));assert.equal(r.rows.at(-1)[3],String(10*n));
 assert.equal(r.summary.includes('Partiel'),n===1);
}
console.log('OK données fictives 1, 2, 3, 8 et 32 écrans, médianes et maxima')
const statusBox={},output={rows:[],replaceChildren(){this.rows=[]},insertRow(){let row=[];this.rows.push(row);return {append:x=>row.push(x.textContent)}}};
const input={files:[{name:'Simulation-Retour-0.27.0.json',size:raw.length,text:async()=>raw}]};
const technical={parentElement:{}};
const context=vm.createContext({URL,location:{href:'file:///Resultats.html'},navigator:{language:'fr'},
 document:{documentElement:{},querySelector:()=>({textContent:'Résultats'}),querySelectorAll:()=>[],
 getElementById:id=>({language:{},technical,files:input,status:statusBox,output})[id],createElement:()=>({})}});
for(let js of fs.readFileSync('installer/Resultats.html','utf8').split(/<script(?: id="languages")?>/).slice(1))vm.runInContext(js.split('</script>')[0],context);
(async()=>{
 await input.onchange();assert.equal(output.rows.length,15);assert(statusBox.textContent.includes('Simulation hors écran'));assert(technical.textContent.includes('SIMULATION HORS ÉCRAN'));
 input.files[0].text=async()=>'{';await input.onchange();assert.equal(output.rows.length,0);assert(statusBox.textContent.includes('Vérifier la sélection'));assert(!technical.textContent.includes('SIMULATION'));
 console.log('OK ouverture du JSON et suppression des résultats périmés en cas de JSON tronqué, interface simulée');
})().catch(e=>{console.error(e);process.exitCode=1});

const partial=result({stage:'Navigation Text',test:v.test.split('OK Text')[0]});
assert(partial.summary.includes('aucune validation')&&partial.rows.length===0);
assert(result({test:v.test.replace('OK · parcours','INCOMPLET · parcours')}).rows.length===0);
for(const screens of [[],[v.screens[0],v.screens[0],v.screens[2]],v.screens.slice().reverse(),v.screens.map(s=>[...s.slice(0,4),2,2]),v.screens.map(s=>[...s.slice(0,5),0])])assert.throws(()=>result({screens}));
const old=JSON.parse(raw.replaceAll('0.27.0','0.16.0'));
delete old.screens;delete old.stage;delete old.saved;
assert(bundle(JSON.stringify(old)).summary.includes('Ancien format'));
console.log('OK lecture 0.16, 2 bilans partiels isolés et 5 configurations invalides refusées');

assert(bundle(raw).summary.includes('42 dessins contrôlés'));
for(const controls of [undefined,v.controls.replace('vue 3 fermeture','vue 3 vue'),v.controls.replace('groupe Author 3','groupe Author 2'),v.controls.replace('Etroit 440','Etroit 540'),v.controls.replace('Retour 520','Retour 521'),v.controls.replace('Text 1 Page','Text 1 Lignes'),v.controls+'intrus'])assert.throws(()=>result({controls}));
console.log('OK 7 traces de contrôle absentes ou altérées refusées');
assert(bundle(raw.replaceAll("0.27.0","0.23.0")).rows.length===15);
console.log("OK compatibilité 0.23.0");

assert.equal(bundle(raw.replaceAll("0.27.0","0.24.0")).rows.length,15);
