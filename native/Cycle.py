# SPDX-License-Identifier: Apache-2.0
"""Serve two reviewed kits at one loopback URL. No access to Oxygen preferences."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from hashlib import sha256
from xml.etree import ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import sys, subprocess, threading, tempfile, json, re, time

OLD, NEW = '0.41.0','0.42.0'
PIN = '2c8fa036c8bfbf6980034258d426695e8a2c747c5d60d89e5508f3a86ec2cce1'
NS = '{http://www.oxygenxml.com/ns/extension}'
ID = 'org.varians.oxygen.viewer'
def check(ok, label):
    if not ok:
        raise ValueError(label)
def package(v):
    return 'Varians-Oxygen-'+v+'-plugin.zip'
def unpack(data,v,qa=False):
    with ZipFile(BytesIO(data)) as z:
        check(sorted(z.namelist())==sorted('VariansOxygen/'+s for s in
              ['plugin.xml','LICENSE','NOTICE','lib/varians-oxygen.jar']), 'ZIP')
        files={n:z.read(n) for n in z.namelist()}
    p=ET.fromstring(files['VariansOxygen/plugin.xml'])
    check(p.get('id')==ID and p.get('version')==v and
          p.find('extension').get('class')==('varians.RecipeExtension' if qa else 'varians.OxygenExtension'),'plugin.xml')
    with ZipFile(BytesIO(files['VariansOxygen/lib/varians-oxygen.jar'])) as jar:
        check(jar.testzip() is None and jar.read('varians/OxygenExtension.class').startswith(bytes.fromhex('cafebabe')),'JAR')
        if v==NEW:
            for cls in ('RecipeExtension','NativeRun','NativeDrag','AutoRun','AutoCheck','Probe','PaintProbe','RunJournal','RunBundle'):
                check(('varians/'+cls+'.class' in jar.namelist())==qa,'Profil '+cls)
            check(('varians/demo/A1.png' in jar.namelist())==qa,'Profil demo')
    return files
def descriptor(xml,v,qa=False):
    name=package(v).replace('-plugin.zip','-validation.zip') if qa else package(v)
    root=ET.fromstring(xml)
    check(root.tag==NS+'extensions' and len(root)==1,'catalogue')
    ext=root[0]
    check(ext.tag==NS+'extension' and ext.get('id')==ID and ext.findtext(NS+'type')=='plugin'
          and ext.findtext(NS+'version')==v and ext.findtext(NS+'oxy_version')=='29.0+'
          and [x.get('href') for x in ext.findall(NS+'location')]==[name],'extension')
    return name
def kit(path,v):
    data=Path(path).read_bytes()
    if v==OLD:
        check(sha256(data).hexdigest()==PIN,'SHA-256 0.41.0')
    with ZipFile(BytesIO(data)) as z:
        xml=z.read('updateSite.xml')
        name=descriptor(xml,v)
        plugin=z.read(name)
        unpack(plugin,v)
        return {'updateSite.xml':xml,name:plugin},None
class Handler(BaseHTTPRequestHandler):
    def handle_file(self,body):
        name=self.path[1:].split('?')[0]
        files=self.server.files
        if name not in files:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header('Cache-Control','no-store')
        self.send_header('Content-Type','application/xml' if name.endswith('.xml') else 'application/zip')
        self.send_header('Content-Length',str(len(files[name])))
        self.end_headers()
        if body:
            self.wfile.write(files[name])
            self.server.hits.add(name)
    def do_GET(self): self.handle_file(True)
    def do_HEAD(self): self.handle_file(False)
def serve(files):
    s=ThreadingHTTPServer(('127.0.0.1',0),Handler)
    s.files,s.hits=files,set()
    threading.Thread(target=s.serve_forever,daemon=True).start()
    return s,'http://127.0.0.1:%d/updateSite.xml'%s.server_port

import os, secrets, shutil

def jcmd(*args):
    return subprocess.check_output(['jcmd',*args],stderr=subprocess.DEVNULL,
                                   timeout=30).decode(errors='replace')
def pids():
    return {s.split()[0] for s in jcmd('-l').splitlines() if s.split() and s.split()[0].isdigit() and 'sun.tools.jcmd.JCmd' not in s}
def session():
    mark='-Dvarians.cycle='+secrets.token_hex(16)
    env=os.environ.copy()
    env['JAVA_TOOL_OPTIONS']=(env.get('JAVA_TOOL_OPTIONS','')+' '+mark).strip()
    return pids(),mark,env
def find_jvm(ticket,timeout=150):
    before,mark,_=ticket
    until=time.monotonic()+timeout
    while time.monotonic()<until:
        found=[]
        for pid in pids()-before:
            try:
                if mark in jcmd(pid,'VM.command_line').split():
                    found.append(pid)
            except (subprocess.CalledProcessError,subprocess.TimeoutExpired):
                continue
        check(len(found)<2,'Plusieurs JVM marquées')
        if found: return found[0]
        time.sleep(1)
    raise ValueError('Aucune JVM marquée. Fermer toute instance avant le test et vérifier le JDK.')
def inspect_jvm(pid,ticket,expected,profile=None):
    check(ticket[1] in jcmd(pid,'VM.command_line').split(),'Session Java différente')
    classes=jcmd(pid,'VM.class_hierarchy').replace('/','.')
    check('ro.sync.exml.' in classes and 'javax.swing.JFrame' in classes,'JVM Oxygen non identifiée')
    check(('varians.OxygenExtension' in classes)==expected,'Chargement de Varians inattendu')
    if profile is not None:
        check(('varians.RecipeExtension' in classes)==(profile=='qa'),'Profil de recette inattendu')
        if profile=='public':
            check(not any('varians.'+n in classes for n in ('NativeRun','AutoRun','NativeDrag','Probe','RunJournal')),'Banc de test actif')
def closed(pid,timeout=120):
    until=time.monotonic()+timeout
    while pid in pids():
        check(time.monotonic()<until,'Oxygen encore ouvert')
        time.sleep(1)
def launch(exe):
    ticket=session()
    subprocess.Popen([str(exe)],env=ticket[2])
    return find_jvm(ticket),ticket

def cycle(old,exe,report,save):
    exe=Path(exe).resolve(strict=True)
    root=Path(__file__).resolve().parent.parent
    previous,script=kit(old,OLD)
    current={n:(root/n).read_bytes() for n in ('updateSite.xml',package(NEW))}
    unpack(current[descriptor(current['updateSite.xml'],NEW)],NEW)
    folder=root/'recette'
    xml=(folder/'updateSite.xml').read_bytes()
    name=descriptor(xml,NEW,True)
    validation={'updateSite.xml':xml,name:(folder/name).read_bytes()}
    unpack(validation[name],NEW,True)
    report['recipeHash']=sha256(validation[name]).hexdigest()
    report['packages']={v:sha256(f[package(v)]).hexdigest() for v,f in [(OLD,previous),(NEW,current)]}
    save()
    server,url=serve(previous)
    try:
        print('Catalogue local',url,flush=True)
        for v,files in [(OLD,previous),(NEW,current)]:
            server.hits=set()
            server.files=files
            pid,ticket=launch(exe)
            input('Attendre l’ouverture complète de la fenêtre Oxygen puis Entrée. ')
            inspect_jvm(pid,ticket,v==NEW)
            print('Help → Install new add-ons → '+url if v==OLD else 'Help → Manage add-ons → Varians → Update')
            input('Terminer pour '+v+', quitter entièrement Oxygen puis Entrée. ')
            closed(pid)
            check(server.hits==set(files),'Catalogue ou paquet non téléchargé')
            report['steps'].append(dict(version=v,download=True,priorLoaded=v==NEW))
            save()
            if v==NEW:
                pid,ticket=launch(exe)
                check(input('Vérifier la version '+NEW+' dans Manage add-ons et le menu Varians sans recette. Taper OUI pour confirmer. ').strip()=='OUI','Production non confirmée')
                inspect_jvm(pid,ticket,True,'public')
                report['steps'][-1].update(loaded=True,desktop='public',menuConfirmed=True)
                save()
                break
            pid,ticket=launch(exe)
            input('Attendre le chargement de '+OLD+' puis Entrée. ')
            inspect_jvm(pid,ticket,True,'public')
            report['steps'][-1].update(loaded=True,desktop='public')
            save()
            input('Quitter Oxygen puis Entrée pour préparer la mise à jour. ')
            closed(pid)
        input('Help → Manage add-ons → Varians → Uninstall. Quitter entièrement puis Entrée. ')
        closed(pid)
        after,ticket=launch(exe)
        check(input('Après démarrage, vérifier Manage add-ons. Si Varians a disparu, taper ABSENT. ').strip()=='ABSENT','Liste non confirmée')
        inspect_jvm(after,ticket,False)
        time.sleep(5)
        inspect_jvm(after,ticket,False)
        report['publicRemoval']=dict(loaded=False,checks=2,absentConfirmedByUser=True)
        save()
        server.shutdown()
        server.server_close()
        server,url=serve(validation)
        print('Profil de recette uniquement. Help → Install new add-ons → '+url,flush=True)
        input('Terminer pour '+NEW+' QA, quitter entièrement Oxygen puis Entrée. ')
        closed(after)
        check(server.hits==set(validation),'Paquet de recette non téléchargé')
        ticket=session()
        token=secrets.token_hex(16)
        result=Path.home()/'Varians-Tests'/('Auto-'+token)/'Bilan.json'
        check(not result.parent.exists(),'Répertoire de résultat déjà utilisé')
        code=subprocess.run(['node',str(root/'native/Oxygen.cjs'),str(exe)],env=dict(ticket[2],VARIANS_CYCLE_TOKEN=token),timeout=1300).returncode
        check(code in (0,2),'Recette interrompue')
        pid=find_jvm(ticket)
        inspect_jvm(pid,ticket,True,'qa')
        check(result.is_file() and not result.is_symlink() and result.stat().st_size<=1000000,'Bilan de recette absent')
        outcome=json.loads(result.read_text(encoding='utf-8'))
        check(outcome.get('status')==('PARTIEL' if code else 'OK'),'Statut divergent')
        data=outcome.get('multiFile') or {}
        metrics={}
        for label in ('checks','text','author','imageHashes','capture5Ms','capture10Ms'):
            value=data.get(label)
            check(type(value) is int and value>=0,'Mesure absente '+label)
            metrics[label]=value
        check([metrics[k] for k in ('checks','text','author','imageHashes')]==[14,7,7,42],'Parcours incomplet')
        report['measurements']=metrics
        report['steps'].append(dict(version=NEW,profile='qa',download=True,loaded=True,desktop='partial' if code else 'ok'))
        save()
        input('Désinstaller Varians QA, quitter Oxygen puis Entrée. ')
        closed(pid)
        after,ticket=launch(exe)
        check(input('Vérifier le retrait de Varians QA dans Manage add-ons. Taper ABSENT. ').strip()=='ABSENT','Retrait QA non confirmé')
        inspect_jvm(after,ticket,False)
        time.sleep(5)
        inspect_jvm(after,ticket,False)
        report['removal']=dict(loaded=False,checks=2,absentConfirmedByUser=True)
        report['status']='partial' if any(s['desktop']=='partial' for s in report['steps']) else 'complete'
        save()
    finally:
        server.shutdown()
        server.server_close()
def main(old,exe):
    folder=Path.home()/'Varians-Tests'
    folder.mkdir(parents=True,exist_ok=True)
    target=folder/('Retour-Varians-Cycle-'+NEW+'-'+str(time.time_ns())+'.json')
    print('Retour local',target,flush=True)
    report=dict(status='incomplete',steps=[],version=NEW)
    def save():
        tmp=target.with_suffix('.tmp')
        tmp.write_text(json.dumps(report,indent=2),encoding='utf-8')
        tmp.replace(target)
    save()
    try:
        for tool in ('node','jcmd'):
            check(shutil.which(tool),tool+' introuvable')
        cycle(old,exe,report,save)
    except (Exception,KeyboardInterrupt) as e:
        report.update(status='incomplete',error=type(e).__name__)
        save()
        raise
    print(report['status'],target)
if __name__=='__main__':
    main(*sys.argv[1:])
