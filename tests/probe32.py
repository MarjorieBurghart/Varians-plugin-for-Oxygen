# SPDX-License-Identifier: Apache-2.0
"""Real JDK processes with SDK classes. No claim of running the Oxygen desktop."""
from pathlib import Path
import tempfile,subprocess,sys,os
from unittest.mock import patch
sys.dont_write_bytecode=True
sys.path.insert(0,'native')
import Cycle as c

def reject(action):
    try: action()
    except ValueError: return
    raise AssertionError('false positive')
def test(dist,sdk):
    with tempfile.TemporaryDirectory(prefix='Varians test ') as folder:
        root=Path(folder)
        (root/'Probe.java').write_text("""
public class Probe {
 public static void main(String[] args) throws Exception {
   Class.forName("javax.swing.JFrame", false, Probe.class.getClassLoader());
   Class.forName("ro.sync.exml.plugin.workspace.WorkspaceAccessPluginExtension");
   if(args.length>0) Class.forName("varians.OxygenExtension");
   System.out.println("READY");
   System.in.read();
 }
}
""")
        subprocess.run(['javac',str(root/'Probe.java')],check=True)
        jar=root/'plugin.jar'
        jar.write_bytes(c.unpack((dist/c.package(c.NEW)).read_bytes(),c.NEW)['VariansOxygen/lib/varians-oxygen.jar'])
        for loaded in (False,True,False):
            ticket=c.session()
            cp=os.pathsep.join(map(str,[root,sdk/'*']+([jar] if loaded else [])))
            cmd=['java','-cp',cp,'Probe']+(['plugin'] if loaded else [])
            with subprocess.Popen(cmd,env=ticket[2],stdin=subprocess.PIPE,stdout=subprocess.PIPE) as proc:
                try:
                    assert proc.stdout.readline().strip()==b'READY'
                    pid=c.find_jvm(ticket,30)
                    assert int(pid)==proc.pid
                    c.inspect_jvm(pid,ticket,loaded)
                    reject(lambda:c.inspect_jvm(pid,ticket,not loaded))
                    reject(lambda:c.inspect_jvm(pid,(set(),'wrong-marker',{}),loaded))
                    reject(lambda:c.closed(pid,0))
                finally:
                    proc.communicate(b'\n',timeout=10)
            c.closed(pid,10)
            print('OK JDK probe',sys.platform,'loaded',loaded)
if __name__=='__main__': test(Path(sys.argv[1]),Path(sys.argv[2]))
