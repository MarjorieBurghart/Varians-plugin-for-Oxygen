// SPDX-License-Identifier: Apache-2.0
const {readFileSync}=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const script=readFileSync(process.argv[2],'utf8').split('<script>')[1].split('</script>')[0];
async function test(protocol,allow){
 const url={select(){this.selected=true}},msg={},btn={};
 const location={protocol,href:pathToFileURL(process.argv[2]).href};
 let result;
 const context={location,URL,document:{querySelector:s=>({'#url':url,'#msg':msg,'#copy':btn})[s]},
 navigator:{clipboard:{writeText:async text=>{if(!allow)throw Error();result=text}}}};
 vm.runInNewContext(script,context);
 if(protocol!=='file:'){assert(btn.disabled);return}
 assert.equal(url.value,location.href.replace('Installer.html','updateSite.xml'));
 await btn.onclick();
 assert(url.selected);
 if(allow)assert.equal(result,url.value);else assert(msg.textContent.includes('Ctrl+C'));
}
(async()=>{await test('file:',true);await test('file:',false);await test('https:',false);
console.log('OK script Node, chemin local accentué, copie simulée, repli manuel et ouverture distante bloquée')})().catch(e=>{console.error(e);process.exit(1)});
