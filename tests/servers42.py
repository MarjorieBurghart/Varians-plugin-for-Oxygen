# SPDX-License-Identifier: Apache-2.0
"""Exercise the actual production archive, never the active user's grant list."""
from pathlib import Path
import tempfile, subprocess, sys, os, uuid, zipfile
dist=Path(sys.argv[1])
with tempfile.TemporaryDirectory() as work:
    jar=Path(work)/'public.jar'
    with zipfile.ZipFile(next(dist.glob('*-plugin.zip'))) as z:
        jar.write_bytes(z.read('VariansOxygen/lib/varians-oxygen.jar'))
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8',
                    '-cp',str(jar),'-d',work,'tests/Servers42.java'],check=True)
    root='/org/varians/checks/'+uuid.uuid4().hex
    store=Path(work)/'loopback.p12'
    subprocess.run(['keytool','-genkeypair','-alias','loopback','-keyalg','RSA','-keysize','2048',
                    '-storetype','PKCS12','-keystore',str(store),'-storepass','local-test',
                    '-dname','CN=localhost','-ext','SAN=IP:127.0.0.1','-validity','2'],check=True)
    for phase in ['save','revoke','loopback','restart']:
        tls=['-Djavax.net.ssl.'+kind+'Store='+str(store) for kind in ('key','trust')]
        tls+=['-Djavax.net.ssl.'+kind+'StorePassword=local-test' for kind in ('key','trust')]
        subprocess.run(['java','-Djava.awt.headless=true','-Djava.util.prefs.userRoot='+work,
                        *tls,'-cp',work+os.pathsep+str(jar),'varians.Servers42',root,phase],check=True)
