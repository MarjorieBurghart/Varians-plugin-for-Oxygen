# SPDX-License-Identifier: Apache-2.0
"""Exercise the actual local HTML UI with a synthetic report and an invalid file."""
import base64, subprocess, tempfile
from pathlib import Path

fixture=base64.b64encode(Path("Simulation-Retour-0.41.0.json").read_bytes()).decode()
probe="""
<script>
(async()=>{
 const check=(ok,name)=>{if(!ok)throw Error(name)};
 const results=!!document.querySelector('#files');
 async function send(text){
   const dt=new DataTransfer();
   dt.items.add(new File([text],'report.json'));
   input.files=dt.files;
   await input.onchange();
 }
 try{
   check(lang===(Object.hasOwn(catalog,preferred)?preferred:'fr'),'fallback');
   if(results)await send(new TextDecoder().decode(Uint8Array.from(atob('FIXTURE'),x=>x.charCodeAt(0))));
   for(const code of ['fr','en','it','de','ja','cs','ru']){
     picker.value=code;
     picker.dispatchEvent(new Event('change'));
     check(lang===code && document.documentElement.lang===code,code);
     check(document.querySelector('[data-page]').href.endsWith('?lang='+code),'link');
     for(const el of document.querySelectorAll('[data-t]'))
       check(el.textContent && el.textContent===catalog[code][el.dataset.t],el.dataset.t);
     check(document.documentElement.scrollWidth<=innerWidth,'overflow '+code);
     if(results){
       check(output.rows.length===15 && output.rows[0].cells[1].textContent===tr('headers').split(';')[1],'table');
       check(statusBox.textContent.includes(tr('sim'))&&statusBox.textContent.includes(tr('multi')),'simulation');
     }else check(input.value.endsWith('/updateSite.xml')&&!button.disabled,'local catalog');
   }
   if(results){
     await send('invalid');
     check(output.rows.length===0 && statusBox.textContent===tr('bad'),'reject');
   }
   document.body.dataset.test='passed';
 }catch(e){document.body.dataset.test='failed '+e.message}
})();
</script>""".replace("FIXTURE",fixture)
with tempfile.TemporaryDirectory() as work:
    for name in ['Installer.html','Resultats.html']:
        page=Path(work,name)
        page.write_text(Path('installer',name).read_text().replace('</html>',probe+'</html>'))
        for width in [540,1280]:
            result=subprocess.run(['google-chrome','--headless','--disable-gpu','--disable-background-networking',
                '--user-data-dir='+work+'/profile','--window-size='+str(width)+',800','--virtual-time-budget=4000',
                '--dump-dom',page.as_uri()+'?lang=xx'],timeout=45,capture_output=True,text=True,check=True)
            if 'data-test="passed"' not in result.stdout:
                raise RuntimeError((name,width,result.stdout.partition('<body')[2][:145],result.stderr[-300:]))
            print('OK Chrome',name,width,'7 languages')

# Check the public catalogue on the same browser as the private kit.
catalogue_probe="""
<script>
(async()=>{
 try {
   const expected=new URL('updateSite.xml',location.href).href;
   if(document.querySelector('input').value!==expected)throw Error('catalogue URL');
   let copied;
   Object.defineProperty(navigator,'clipboard',{value:{writeText:async s=>{copied=s}}});
   await document.querySelector('#copy').onclick();
   if(copied!==expected)throw Error('copy');
   navigator.clipboard.writeText=async()=>{throw Error('denied')};
   await document.querySelector('#copy').onclick();
   if(!document.querySelector('output').textContent.includes('Ctrl'))throw Error('fallback');
   document.querySelector('details').open=true;
   if(document.documentElement.scrollWidth>innerWidth)throw Error('overflow');
   document.body.dataset.test='passed';
 } catch(e) { document.body.dataset.test='failed '+e.message }
})();
</script>"""
with tempfile.TemporaryDirectory() as work:
    page=Path(work,'index.html')
    page.write_text(Path('site/index.html').read_text().replace('</html>',catalogue_probe+'</html>'))
    for width in [375,1280]:
        result=subprocess.run(['google-chrome','--headless','--disable-gpu','--disable-background-networking',
            '--user-data-dir='+work+'/profile','--window-size='+str(width)+',800','--virtual-time-budget=4000',
            '--dump-dom',page.as_uri()+'?lang=en'],timeout=45,capture_output=True,text=True,check=True)
        if 'data-test="passed"' not in result.stdout:
            raise RuntimeError((width,result.stdout.partition('<body')[2][:145]))
        print('OK Chrome catalogue',width,'copy, fallback, URL')
