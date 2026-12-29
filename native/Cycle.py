# SPDX-License-Identifier: Apache-2.0
"""Serve two reviewed kits at one loopback URL. No access to Oxygen preferences."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from hashlib import sha256
from xml.etree import ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import sys, subprocess, threading, tempfile, json, re, time

OLD, NEW = '0.30.0','0.31.0'
PIN = '2f8020cc007c8e632b221c480eed66da1ba556912aa7d73a957aacd4a065899e'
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
        check(sha256(data).hexdigest()==PIN,'SHA-256 0.30.0')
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

def inspect_jvm(expected):
    pid=input('PID Java du processus Oxygen 29 prêt (jcmd -l) ? ').strip()
    check(re.fullmatch('[1-9][0-9]*',pid),'PID')
    text=subprocess.check_output(['jcmd',pid,'VM.class_hierarchy'],timeout=60).decode(errors='replace')
    check('ro.sync.exml.' in text and 'javax.swing.JFrame' in text,'JVM Oxygen non identifiée')
    check(('varians.OxygenExtension' in text)==expected,'Chargement de Varians inattendu')
    return pid

def main(old,exe):
    exe=Path(exe).resolve(strict=True)
    root=Path(__file__).resolve().parent.parent
    previous,script=kit(old,OLD)
    current={n:(root/n).read_bytes() for n in ('updateSite.xml',package(NEW))}
    unpack(current[descriptor(current['updateSite.xml'],NEW)],NEW)
    report=Path.home()/'Varians-Tests'/('Cycle-'+str(time.time_ns()))
    report.mkdir(parents=True)
    print(report)
    with tempfile.TemporaryDirectory() as tmp:
        runner=Path(tmp)/'Oxygen.cjs'
        runner.write_bytes(script)
        server,url=serve(previous)
        try:
            print(url)
            for v,files,tool in [(OLD,previous,runner),(NEW,current,root/'native/Oxygen.cjs')]:
                server.files=files
                print('Help → Install new add-ons → '+url if v==OLD else 'Help → Manage add-ons → Varians → Update')
                input('Terminer l’assistant pour '+v+', quitter entièrement Oxygen puis Entrée. ')
                check(server.hits==set(files),'Catalogue ou paquet non téléchargé')
                code=subprocess.run(['node',str(tool),str(exe)]).returncode
                check(code in (0,2),'Recette native interrompue')
                pid=inspect_jvm(True)
                (report/(v+'.json')).write_text(json.dumps(dict(version=v,loaded=True,desktop='partial' if code else 'ok')))
                if v==OLD:
                    input('Quitter Oxygen. Entrée pour relancer avec le nouveau catalogue. ')
                    server.hits=set()
                    server.files=current
                    subprocess.Popen([str(exe)])
            input('Help → Manage add-ons → Varians → Uninstall. Quitter entièrement puis Entrée. ')
            subprocess.Popen([str(exe)])
            after=inspect_jvm(False)
            check(after!=pid,'Redémarrage non établi')
            input('Vérifier l’absence de Varians dans Manage add-ons. ')
            check(input('Taper ABSENT pour confirmer la liste vide de Varians. ')=='ABSENT','Liste non confirmée')
            (report/'removal.json').write_text(json.dumps(dict(loaded=False,absentConfirmedByUser=True)))
        finally:
            server.shutdown()
            server.server_close()
if __name__=='__main__':
    main(*sys.argv[1:])
