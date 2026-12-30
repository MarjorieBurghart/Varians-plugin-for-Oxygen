// SPDX-License-Identifier: Apache-2.0
// Local checks only. The supplied executable path is passed directly, without a shell.
'use strict';
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {randomBytes}=require('node:crypto'),{spawn}=require('node:child_process');
const version='0.42.0';
function verify(raw, name, started, expected=version) {
  const v=JSON.parse(raw);
  if(!['0.24.0','0.25.0','0.26.0','0.27.0','0.28.0','0.29.0','0.30.0','0.31.0','0.32.0','0.33.0','0.34.0','0.35.0','0.36.0','0.37.0','0.38.0','0.39.0','0.40.0','0.41.0',version].includes(expected) || v.version!==expected || v.stage!=='final' || (started>0 && (v.dragRequested!==false || v.httpsRequested!==false))
      || /SIMULATION/i.test(v.test) || !/^Oxygen 29(?:\D|$)/m.test(v.test)
      || name!=='Retour-Varians-Oxygen-'+expected+'-'+v.id+'.json'
      || !(Date.parse(v.saved)>=started && Date.parse(v.saved)<=Date.now()+5000))
    throw Error('Rapport ancien, simulé, incomplet ou incompatible.');
  const multi=v.multiFile;
  if(expected===version && started>0 && !multi)throw Error('Contrôle XInclude absent ou incomplet.');
  const result=bundle(raw);
  if((v.dragRequested && !result.gestureOK)||(v.httpsRequested && !result.httpsOK))
    throw Error('Contrôle optionnel absent ou incomplet.');
  if(!result.rows.length)throw Error(result.summary);
  return {multiFile:multi||null,status:v.screens.length>1?'OK':'PARTIEL',summary:result.summary,rows:result.rows};
}
async function run(exe) {
  if(!exe||!path.isAbsolute(exe)||!fs.statSync(exe).isFile())
    throw Error('Indiquer le chemin absolu de l’exécutable Oxygen XML Editor 29.');
  const token=process.env.VARIANS_CYCLE_TOKEN || randomBytes(16).toString('hex'),started=Date.now();
  if(!/^[a-f0-9]{32}$/.test(token)) throw Error('Identifiant de session invalide.');
  const base=path.join(os.homedir(),'Varians-Tests');
  fs.mkdirSync(base,{recursive:true});
  const dir=path.join(base,'Auto-'+token);
  fs.mkdirSync(dir,{mode:0o700});
  console.log(dir);
  const flag=path.join(dir,'request.txt');
  fs.writeFileSync(flag,version+' '+token,{flag:'wx'});
  let failure;
  try {
    const child=spawn(exe,[],{env:{...process.env,VARIANS_OXYGEN_LOCAL_TEST:token},stdio:'ignore',detached:true});
    child.once('error',e=>{failure=e});
    child.unref();
    while(Date.now()-started<1200000) {
      if(failure) throw failure;
      const files=fs.readdirSync(dir);
      if(files.includes('failure.txt')) throw Error(fs.readFileSync(path.join(dir,'failure.txt'),'utf8'));
      if(files.includes('request.txt') && Date.now()-started>180000)
        throw Error('Pas de réponse du plugin. Vérifier la version, les autres instances et le démarrage.');
      const name=files.find(n=>/^Retour-Varians-Oxygen-0\.42\.0-\d+\.json$/.test(n));
      if(name){
        const p=path.join(dir,name);
        if(fs.statSync(p).size>1000000)throw Error('Rapport trop volumineux.');
        const result=verify(fs.readFileSync(p,'utf8'),name,started);
        fs.writeFileSync(path.join(dir,'Bilan.json'),JSON.stringify(result,null,2),{flag:'wx'});
        console.log(result.summary);
        process.exitCode=result.status==='OK'?0:2;
        return;
      }
      await new Promise(resolve=>setTimeout(resolve,1000));
    }
    throw Error('Délai dépassé. Examiner le dernier relevé intermédiaire.');
  } finally { fs.rmSync(flag,{force:true}); }
}
function review(file) {
  const stat=fs.lstatSync(file);
  if(!stat.isFile() || stat.size>1000000) throw Error('Invalid report file');
  const raw=fs.readFileSync(file,'utf8');
  const report=JSON.parse(raw);
  if(!['0.24.0','0.25.0','0.26.0','0.27.0','0.28.0','0.29.0','0.30.0','0.31.0','0.32.0','0.33.0','0.34.0','0.35.0','0.36.0','0.37.0','0.38.0','0.39.0','0.40.0','0.41.0',version].includes(report.version))throw Error('Unsupported report');
  return {...verify(raw,path.basename(file),0,report.version),version:report.version,archived:true};
}
module.exports={verify,review};
async function main(){
  if(process.argv[2]==='--review'){
    const result=review(process.argv[3]);
    console.log(JSON.stringify(result,null,2));
    process.exitCode=result.status==='OK'?0:2;
  } else await run(process.argv[2]);
}
if(require.main===module) main().catch(e=>{console.error(e.message);process.exitCode=1;});
// Shared reader follows

function group(names){
 const ids=names.map(name=>name.match(/^(?:(?:Test-Oxygen|Geste-Oxygen|Test-HTTPS)-0\.42\.0-(\d+)\.txt|Mesures-Oxygen-0\.42\.0-(\d+)\.csv)$/));
 if(!ids.length||ids.some(x=>!x)||new Set(ids.map(x=>x[1]||x[2])).size!==1)throw Error('Choisir uniquement les relevés d’une même exécution.');
}
function controlLog(text,n){
 const a=typeof text==='string'?text.trim().split(/\r?\n/):[];
 let k=0;
 for(let i=1;i<=32;i++)if(a[k++]!=='vue '+i+' '+['bouton','vue','fermeture'][(i-1)%3])throw Error('Rattachement non confirmé · vue '+i);
 for(const mode of ['Text','Author']){
  for(let i=1;i<=n;i++){
   let size={};
   for(const stage of ['B1','Manuel','B2','Etroit','Retour','Page','Lignes']){
    let v=a[k++]?.split(' ');
    if(!v||v.length!==5||v[0]!==mode||v[1]!==String(i)||v[2]!==stage||
      !v.slice(3).every(x=>/^\d+$/.test(x)&&+x>8&&+x<100000))throw Error('Cadrage à vérifier · '+mode+' écran '+i+' · '+stage);
    size[stage]=+v[3];
   }
   if(size.Etroit>=size.B2||size.Retour!==size.B2)throw Error('Largeur non rétablie · '+mode+' écran '+i);
  }
  if(a[k++]!=='groupe '+mode+' '+Math.max(2,n))throw Error('Rattachement collectif non confirmé · '+mode);
 }
 if(k!==a.length)throw Error('Mesures de cadrage supplémentaires.');
 return 'Cadrage · '+(14*n)+' dessins contrôlés · rétrécissement et retour à la largeur initiale.\nRetours individuels · 11 boutons de fenêtre, 11 boutons de vue, 10 fermetures.\nRetour groupé · Text et Author, '+Math.max(2,n)+' panneaux par mode.';
}
function bundle(data){
 const v=JSON.parse(data);
 if(!v||!['0.16.0','0.17.0','0.18.0','0.19.0','0.20.0','0.21.0','0.22.0','0.23.0','0.24.0','0.25.0','0.26.0','0.27.0','0.28.0','0.29.0','0.30.0','0.31.0','0.32.0','0.33.0','0.34.0','0.35.0','0.36.0','0.37.0','0.38.0','0.39.0','0.40.0','0.41.0','0.42.0'].includes(v.version)||typeof v.id!=='string'||!/^\d+$/.test(v.id)||
   ['test','csv','gesture','https'].some(k=>typeof v[k]!=='string')||
   typeof v.dragRequested!=='boolean'||typeof v.httpsRequested!=='boolean'||
   (!v.dragRequested&&v.gesture)||(!v.httpsRequested&&v.https))throw Error('Retour JSON incohérent.');
 const old=v.version==='0.16.0';
 if(!v.test.startsWith('Varians pour Oxygen '+v.version+'\n'))throw Error('Version interne différente.');
 const label=(v.test.includes('Oxygen SIMULATION')?'SIMULATION HORS ÉCRAN\n':'')+'Essai '+v.id+' · '+v.version+'\n';
 if(!old){
  if(typeof v.stage!=='string'||!v.stage||!Array.isArray(v.screens)||!Number.isFinite(Date.parse(v.saved)))throw Error('Métadonnées de session manquantes.');
  if(v.stage!=='final'||v.test.includes('INCOMPLET')){
   const progress=v.test.split('\n').filter(l=>l.startsWith('OK vue ')).length;
   const why=v.test.split('\n').find(l=>l.startsWith('INCOMPLET'))||v.stage;
   const last=typeof v.controls==='string'?v.controls.trim().split('\n').at(-1):'';
   return {rows:[],summary:label+(last?'Dernier contrôle consigné · '+last+'\n':'')+'RELEVÉ PARTIEL · aucune validation\n'+why+'\n'+v.saved+' · '+progress+'/32 vues · '+v.screens.length+' écran(s)\n'+Math.max(0,v.csv.trim().split('\n').length-1)+' rendus simultanés consignés.'};
  }
 }
 const multi=v.multiFile;
 if(multi!=null && (multi.fragments!==2 || multi.witnesses!==3 || multi.checks!==14 ||
    multi.text!==7 || multi.author!==7 || multi.depth!==2 || multi.segments!==2 ||
    multi.pivots!=='A/B' || multi.imagePolicy!==true || multi.imageHashes!==42 ||
    ![multi.capture5Ms,multi.capture10Ms].every(n=>Number.isSafeInteger(n)&&n>=0)))
   throw Error('Contrôle XInclude absent ou incomplet.');
 const r=analyse(v.test,v.csv,v.https,v.gesture,old?null:v.screens,v.version);
 if(['0.20.0','0.21.0','0.22.0','0.23.0','0.24.0','0.25.0','0.26.0','0.27.0','0.28.0','0.29.0','0.30.0','0.31.0','0.32.0','0.33.0','0.34.0','0.35.0','0.36.0','0.37.0','0.38.0','0.39.0','0.40.0','0.41.0','0.42.0'].includes(v.version))r.summary+='\n'+controlLog(v.controls,v.screens.length);
 else r.summary+='\nVersion antérieure · nouveaux contrôles de zoom et de rattachement indisponibles.';
 if(old)r.summary+='\nAncien format · limites des écrans non consignées.';
 else r.summary+='\n'+v.screens.map(([x,y,w,h,sx,sy],i)=>'Écran '+(i+1)+' · '+w+' × '+h+' à ('+x+', '+y+') · échelle '+sx+' × '+sy).join('\n');
 if(v.dragRequested&&!v.gesture)r.summary+='\nGeste demandé et absent.';
 if(v.httpsRequested&&!v.https)r.summary+='\nHTTPS demandé et absent.';
 if(multi) r.summary+='\nXInclude · 2 segments A/B · 2 niveaux · 3 témoins · Text 7/7 · Author 7/7 · images 42/42 · 5 Mio '+multi.capture5Ms+' ms · 10 Mio '+multi.capture10Ms+' ms';
 else if(['0.39.0','0.40.0','0.41.0','0.42.0'].includes(v.version)) r.summary+='\nXInclude non attesté';
 r.summary=label+r.summary;
 return r;
}
function analyse(text,csv,https,gesture,screens=null,version='0.42.0'){
 const require=(v,m)=>{if(!v)throw Error(m)};
 const lines=s=>s.trim().replace(/^\uFEFF/,'').split(/\r?\n/);
 const t=lines(text),m=t[2]?.match(/^Oxygen (.+) \| écrans ([1-9]\d*)$/);
 require(t[0]==='Varians pour Oxygen '+version&&m&&m[1]!=='null'&&Number.isFinite(Date.parse(t[1])),'Version ou en-tête invalide.');
 const n=Number(m[2]),modes=['Text','Author'];
 require(n<=32&&!t.some(l=>l.includes('INCOMPLET')),'Parcours incomplet. Consulter la dernière ligne de Test-Oxygen.');
 for(let i=1;i<=32;i++)require(t[2+i]==='OK vue '+i+' détachée et rattachée écran '+((i-1)%n+1),'Vue '+i+' à vérifier.');
 require(t.length===36+2*n&&t.at(-1)===(n===1?'PARTIEL · un écran':'OK · parcours multiécran')+' · '+(2*n)+'/'+(2*n),'Bilan incomplet ou avertissement de restauration.');
 if(screens!==null){
  require(screens.length===n&&screens.every(s=>Array.isArray(s)&&s.length===6&&s.every(Number.isFinite)&&s.slice(0,4).every(Number.isSafeInteger)&&s[2]>=360&&s[3]>=380&&s[4]>0&&s[5]>0),'Configuration d’écran invalide.');
  require(new Set(screens.map(s=>s.slice(0,2).join(','))).size===n,'Écrans superposés.');
 }
 const scales=[];
 for(let j=0;j<2;j++){
  const places=new Set();
  for(let i=1;i<=n;i++){
   const a=t[34+j*n+i].match(/^OK (Text|Author) écran (\d+) fenêtre java\.awt\.Rectangle\[x=(-?\d+),y=(-?\d+),width=(\d+),height=(\d+)\] échelle ([0-9.]+) B1 → B2 → zoom → XML$/);
   require(a&&a[1]===modes[j]&&+a[2]===i&&a[5]>=350&&a[6]>=350&&+a[7]>0,'Trajet ou géométrie à vérifier.');
   if(screens){
    const [x,y,w,h,sx]=screens[i-1],cx=+a[3]+a[5]/2,cy=+a[4]+a[6]/2;
    require(cx>=x&&cx<x+w&&cy>=y&&cy<y+h&&+a[7]===sx,'Position ou échelle incohérente sur l’écran '+i+'.');
   }
   if(j===0)scales.push(+a[7]);
   require(scales[i-1]===+a[7],'Échelle modifiée entre les modes.');
   places.add(a[3]+','+a[4]);
  }
  require(places.size===n,'Plusieurs fenêtres ont une origine identique.');
 }
 const c=lines(csv);
 require(c.shift()==='mode;cycle;ecran;vue;delai_ns;tas_utilise_octets'&&c.length===20*n,'Il faut 10 cycles par mode et par écran.');
 const rows=[['Mode','Écran','Médiane (ms)','Maximum (ms)']],messages=[m[0],n===1?'Partiel · un seul écran.':'Parcours multiécran cohérent.', '32 détachements et rattachements · '+c.length+' rendus.'];
 const fmt=x=>x.toLocaleString('fr-FR',{maximumFractionDigits:2});
 for(const mode of modes){
  let times=Array.from({length:n},()=>[]),diff=[];
  for(let k=1;k<=10;k++){
   let cycle=[];
   for(let i=1;i<=n;i++){
    let a=c.shift().split(';');
    require(a.length===6&&a[0]===mode&&a.slice(1).every(v=>/^[1-9]\d*$/.test(v)&&Number.isSafeInteger(+v))&&+a[1]===k&&+a[2]===i&&+a[3]===i,'Cycle manquant, dupliqué ou incohérent.');
    times[i-1].push(+a[4]/1e6);cycle.push(+a[4]/1e6);
   }
   diff.push(Math.max(...cycle)-Math.min(...cycle));
  }
  if(n>1)times.push(diff);
  times.forEach((v,i)=>{v.sort((a,b)=>a-b);rows.push(["Varians · "+mode,i===n?'Écart':String(i+1),fmt((v[4]+v[5])/2),fmt(v[9])])});
 }
 let gestureOK=false;
 if(gesture){
  const g=lines(gesture);
  const a=g[1]?.match(/^sortie (robot|guidé)$/),b=g.at(-2)?.match(/^retour (robot|guidé)$/);
  let valid=g[0]==='Varians '+version+' · glisser'&&g.length===20*n+4&&a&&b&&g.at(-1)==='OK';
  let at=2,extra=[];
  for(const mode of ['Author','Text'])for(let i=1;i<=n;i++){
   let times=[];
   for(let j=1;j<=10;j++){
    const z=g[at++]?.match(/^(Author|Text) ([1-9]\d*) ([1-9]\d*) (\d+(?:\.\d+)?) ([1-9]\d*)$/);
    if(!z||z[1]!==mode||+z[2]!==i||+z[3]!==j||+z[4]!==scales[i-1]||!Number.isSafeInteger(+z[5]))valid=false;
    else times.push(+z[5]/1e6);
   }
   if(times.length===10){
    times.sort((a,b)=>a-b);
    extra.push(['Oxygen · '+mode,i+' (×'+fmt(scales[i-1])+')',fmt((times[4]+times[5])/2),fmt(times[9])]);
   }
  }
  if(valid){
   gestureOK=true;
   messages.push('Vue Oxygen 1 · sortie '+a[1]+' · retour '+b[1]+' · '+(20*n)+' rendus séquentiels.');
   rows.push(...extra);
  }else messages.push('Geste incomplet ou incohérent. Vérifier Geste-Oxygen et l’ancrage.');
 }else messages.push('Glisser-déposer Oxygen sans relevé.');
 let net='HTTPS sans relevé.';
 if(https){
  let h=lines(https);
  net=h.length===4&&h[0]==='Varians pour Oxygen '+version+' · HTTPS'&&['BnF-T2','BnF-P','IRHT'].every((name,i)=>{
    let a=h[i+1].split(' ');return a.length===3&&a[0]==='OK'&&a[1]===name&&/^[1-9]\d{2,}x[1-9]\d{2,}$/.test(a[2])
  })?'HTTPS 3/3.':'HTTPS à contrôler dans Test-HTTPS.';
 }
 return {rows,gestureOK,httpsOK:net==='HTTPS 3/3.',summary:messages.concat(net).join('\n')};
}
