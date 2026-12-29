# SPDX-License-Identifier: Apache-2.0
"""Real HTTP and packages, simulated desktop, no production reports."""
from pathlib import Path
from unittest.mock import patch
from urllib.request import urlopen
import sys,tempfile,zipfile,subprocess,json
sys.dont_write_bytecode=True
sys.path.insert(0,'native')
import Cycle as c
real=c.serve
def serve(files):
    global url
    server,url=real(files)
    return server,url
def query(prompt):
    if 'Terminer' in prompt and case!='missing':
        v=next(v for v in [c.OLD,c.NEW] if v in prompt)
        qa=' QA' in prompt
        name=c.descriptor(urlopen(url,timeout=5).read(),v,qa)
        c.unpack(urlopen(url.replace('updateSite.xml',name),timeout=5).read(),v,qa)
    if "OUI" in prompt:return "OUI"
    return 'ABSENT' if case!='unconfirmed' else ''
def inspect(pid,ticket,loaded,profile=None):
    if pid=='public':assert profile=='public'
    if profile=='qa' and case=='wrong_profile':raise ValueError('QA')
    assert loaded==next(expected)
    if pid=='final' and case=='retained': raise ValueError('retained')
with tempfile.TemporaryDirectory() as folder:
    root=Path(folder)
    with zipfile.ZipFile(Path(sys.argv[1])/('Varians-Oxygen-'+c.NEW+'-installation.zip')) as z:
        z.extractall(root)
    with zipfile.ZipFile(Path(sys.argv[1])/('Varians-Oxygen-'+c.NEW+'-recette.zip')) as z:
        z.extractall(root)
    for case in ('wrong_profile','success','partial','missing','retained','unconfirmed','failed'):
        expected=iter([False,True,True,True,False,False,True,False,False])
        status={'success':'complete','partial':'partial'}.get(case,'incomplete')
        home=root/case
        code={'failed':1,'partial':2}.get(case,0)
        with patch.object(c.time,'sleep'),patch.object(c.shutil,'which',return_value='simulated'),patch.object(c,'__file__',str(root/'native/Cycle.py')),patch.object(Path,'home',return_value=home),patch('builtins.input',side_effect=query),patch.object(c,'serve',side_effect=serve),patch.object(c,'launch',side_effect=[('start',None),('old',None),('upgrade',None),('public',None),('final',None),('done',None)]),patch.object(c,'session',return_value=(None,None,{})),patch.object(c,'closed'),patch.object(c,'inspect_jvm',side_effect=inspect),patch.object(c,'find_jvm',return_value='auto'),patch.object(subprocess,'run',return_value=subprocess.CompletedProcess([],code)):
            try: c.main(sys.argv[2],sys.executable)
            except ValueError:
                assert status=='incomplete'
            result=json.loads(next(home.rglob('Retour-*.json')).read_text())
            assert result['status']==status and ('removal' in result)==(status!='incomplete')
            if status!='incomplete':
                assert next(expected,None) is None and len(result['steps'])==3 and result['steps'][1]['menuConfirmed'] and result['steps'][2]['profile']=='qa'
        print('OK simulated cycle',case)
