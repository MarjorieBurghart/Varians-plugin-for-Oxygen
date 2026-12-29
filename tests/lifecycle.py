# SPDX-License-Identifier: Apache-2.0
"""Package integration using a temporary profile, not the desktop add-on manager."""
import sys, os, shutil, tempfile, subprocess, zipfile
from pathlib import Path
from urllib.request import urlopen
from urllib.parse import urljoin
sys.dont_write_bytecode=True
sys.path.insert(0,'native')
from Cycle import NEW,OLD,check,package,kit,serve,descriptor,unpack,sha256

def site(dist,out):
    files,_=kit(dist/('Varians-Oxygen-'+NEW+'-installation.zip'),NEW)
    check(files[package(NEW)]==(dist/package(NEW)).read_bytes(),'release')
    check(files['updateSite.xml']==Path('installer/updateSite.xml').read_bytes(),'XML')
    check((sha256(files[package(NEW)]).hexdigest()+'  '+package(NEW)) in (dist/'SHA256SUMS').read_text().splitlines(),'digest')
    files.update({n:Path(n).read_bytes() for n in ('LICENSE','NOTICE')})
    files['index.html']=Path('site/index.html').read_bytes()
    check(package(NEW).encode() in files['index.html'] and b'updateSite.xml' in files['index.html'],'links')
    out.mkdir()
    for n,b in files.items(): (out/n).write_bytes(b)
    (out/'SHA256SUMS').write_text(''.join(sha256(b).hexdigest()+'  '+n+'\n' for n,b in sorted(files.items())))
    return files

def test(old,files,sdk):
    previous,_=kit(old,OLD)
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp)
        active=root/'VariansOxygen'
        prefs=root/'preferences'
        prefs.write_bytes(b'other add-on')
        def probe(v):
            if sdk:
                cp=os.pathsep.join([str(active/'lib/varians-oxygen.jar'),str(Path(sdk)/'*')])
                subprocess.run(['java','-cp',cp,'tests/Load.java',v],check=True)
            check(prefs.read_bytes()==b'other add-on','profile')
            print('Lifecycle SDK' if sdk else 'Lifecycle ZIP',v)
        server,url=serve(previous)
        def apply(v,source):
            with urlopen(url,timeout=10) as res: name=descriptor(res.read(),v)
            with urlopen(urljoin(url,name),timeout=10) as res: data=res.read()
            check(data==source[name],'integrity')
            entries=unpack(data,v)
            stage=root/'stage'
            for n,b in entries.items():
                dest=stage/n
                dest.parent.mkdir(parents=True,exist_ok=True)
                dest.write_bytes(b)
            if active.exists(): active.rename(root/'backup')
            (stage/'VariansOxygen').rename(active)
            stage.rmdir()
            if (root/'backup').exists(): shutil.rmtree(root/'backup')
            probe(v)
        try:
            probe('absent')
            apply(OLD,previous)
            for change in ({package(NEW):b'broken'}, {'updateSite.xml':files['updateSite.xml'].replace(package(NEW).encode(),b'../unsafe.zip')}):
                server.files={**files,**change}
                try: apply(NEW,files)
                except ValueError as e: check(str(e) in ('extension','integrity'),'rejection')
                else: raise AssertionError('unsafe update accepted')
                probe(OLD)
            server.files=files
            apply(NEW,files)
            shutil.rmtree(active)
            probe('absent')
            check(list(root.iterdir())==[prefs],'cleanup')
            apply(NEW,files)
        finally:
            server.shutdown()
            server.server_close()
if __name__=='__main__':
    files=site(Path(sys.argv[1]),Path(sys.argv[2]))
    if len(sys.argv)>3: test(sys.argv[3],files,sys.argv[4] if len(sys.argv)>4 else None)
