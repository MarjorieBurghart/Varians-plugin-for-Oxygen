# SPDX-License-Identifier: Apache-2.0
"""Serve two reviewed kits at one loopback URL. No access to Oxygen preferences."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from hashlib import sha256
from xml.etree import ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import sys, subprocess, threading, tempfile, json, re, time

OLD, NEW = '0.34.0','0.35.0'
PIN = '99b6480890ead3ebc206148cb241dfd984e3b8c4c036f0fd3bea7a64a7ebb8af'
NS = '{http://www.oxygenxml.com/ns/extension}'
ID = 'org.varians.oxygen.viewer'
def check(ok, label):
    if not ok:
        raise ValueError(label)
def package(v):
    return 'Varians-Oxygen-'+v+'-plugin.zip'
def unpack(data,v):
    with ZipFile(BytesIO(data)) as z:
        check(sorted(z.namelist())==sorted('VariansOxygen/'+s for s in
              ['plugin.xml','LICENSE','NOTICE','lib/varians-oxygen.jar']), 'ZIP')
        files={n:z.read(n) for n in z.namelist()}
    p=ET.fromstring(files['VariansOxygen/plugin.xml'])
    check(p.get('id')==ID and p.get('version')==v and
          p.find('extension').get('class')=='varians.OxygenExtension','plugin.xml')
    with ZipFile(BytesIO(files['VariansOxygen/lib/varians-oxygen.jar'])) as jar:
        check(jar.testzip() is None and jar.read('varians/OxygenExtension.class').startswith(bytes.fromhex('cafebabe')),'JAR')
    return files
def descriptor(xml,v):
    root=ET.fromstring(xml)
    check(root.tag==NS+'extensions' and len(root)==1,'catalogue')
    ext=root[0]
    check(ext.tag==NS+'extension' and ext.get('id')==ID and ext.findtext(NS+'type')=='plugin'
          and ext.findtext(NS+'version')==v and ext.findtext(NS+'oxy_version')=='29.0+'
          and [x.get('href') for x in ext.findall(NS+'location')]==[package(v)],'extension')
    return package(v)
def kit(path,v):
    data=Path(path).read_bytes()
    if v==OLD:
        check(sha256(data).hexdigest()==PIN,'SHA-256 0.34.0')
    with ZipFile(BytesIO(data)) as z:
        xml=z.read('updateSite.xml')
        name=descriptor(xml,v)
        plugin=z.read(name)
        unpack(plugin,v)
        return {'updateSite.xml':xml,name:plugin},z.read('native/Oxygen.cjs')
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
def inspect_jvm(pid,ticket,expected):
    check(ticket[1] in jcmd(pid,'VM.command_line').split(),'Session Java différente')
    classes=jcmd(pid,'VM.class_hierarchy').replace('/','.')
    check('ro.sync.exml.' in classes and 'javax.swing.JFrame' in classes,'JVM Oxygen non identifiée')
    check(('varians.OxygenExtension' in classes)==expected,'Chargement de Varians inattendu')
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
    report['packages']={v:sha256(f[package(v)]).hexdigest() for v,f in [(OLD,previous),(NEW,current)]}
    save()
    with tempfile.TemporaryDirectory() as tmp:
        runner=Path(tmp)/'Oxygen.cjs'
        runner.write_bytes(script)
        server,url=serve(previous)
        try:
            print('Catalogue local',url,flush=True)
            for v,files,tool in [(OLD,previous,runner),(NEW,current,root/'native/Oxygen.cjs')]:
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
                ticket=session()
                code=subprocess.run(['node',str(tool),str(exe)],env=ticket[2],timeout=1300).returncode
                check(code in (0,2),'Recette native interrompue')
                pid=find_jvm(ticket)
                inspect_jvm(pid,ticket,True)
                report['steps'][-1].update(loaded=True,desktop='partial' if code else 'ok')
                save()
                if v==OLD:
                    input('Quitter Oxygen puis Entrée pour préparer la mise à jour. ')
                    closed(pid)
            input('Help → Manage add-ons → Varians → Uninstall. Quitter entièrement puis Entrée. ')
            closed(pid)
            after,ticket=launch(exe)
            check(input('Après démarrage, vérifier Manage add-ons. Si Varians a disparu, taper ABSENT. ').strip()=='ABSENT','Liste non confirmée')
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
