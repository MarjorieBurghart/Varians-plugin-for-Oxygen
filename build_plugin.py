# SPDX-License-Identifier: Apache-2.0
"""Build from an existing, local Oxygen 29 SDK directory. No SDK code is bundled."""
import sys,os,zipfile,subprocess,io,tempfile,shutil,hashlib
from pathlib import Path
from lxml import etree
import guard
guard.sources()
sdk=Path(sys.argv[1]).resolve()
os.chdir(Path(__file__).resolve().parent)
api=sdk/'api.jar'
# Lock the build classpath to the reviewed SDK. Ignore unrelated JARs in the directory.
artifacts = []
for row in Path('sdk.sha256').read_text().splitlines():
    digest, name = row.split()
    artifact = sdk / name
    if hashlib.sha256(artifact.read_bytes()).hexdigest() != digest:
        raise ValueError(f'Unreviewed Oxygen SDK artifact {name}')
    artifacts.append(artifact)
version = etree.parse('plugin/plugin.xml').getroot().get('version')
if version != guard.VERSION or f'VERSION = "{version}"' not in Path('src/Safety.java').read_text():
    raise ValueError('Inconsistent release version')
print('OK reviewed SDK digests and release metadata', flush=True)
cp=os.pathsep.join(map(str,sorted(artifacts)))
def run(*a):
    if a[0]=='java':
        a=('java','-Dfile.encoding=UTF-8',*a[1:])
    subprocess.run(a,check=True)
def compile_to(folder,classpath,*sources):
    run('java','-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','-cp',classpath,'-d',str(folder),*sources)
def archive(folder,dest,prefix=''):
    with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED) as z:
        for path in sorted(folder.rglob('*')):
            if path.is_file():z.write(path,prefix+path.relative_to(folder).as_posix())
with zipfile.ZipFile(api) as z:
    dtd=etree.DTD(io.BytesIO(z.read('builtin/plugin.dtd')))
dtd.assertValid(etree.parse('plugin/plugin.xml',etree.XMLParser(no_network=True)))
print('OK plugin.xml conforme à la DTD du SDK 29',flush=True)
with tempfile.TemporaryDirectory() as temp:
    tmp=Path(temp);classes=tmp/'classes';checks=tmp/'checks'
    compile_to(classes,cp,*sorted(Path('src').glob('*.java')),*sorted(Path('gui').glob('*.java')))
    print('OK compilation Java des classes du plugin',flush=True)
    lib=tmp/'VariansOxygen'/'lib';lib.mkdir(parents=True)
    shutil.copy('plugin/plugin.xml',lib.parent)
    for name in ('LICENSE','NOTICE'):
        shutil.copy(name,lib.parent/name)
    compiled={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob("*") if p.is_file()}
    archive(classes,lib/'varians-oxygen.jar')
    with zipfile.ZipFile(lib/"varians-oxygen.jar","a",8) as z:
        for name in guard.CATALOGS:z.write(name,"varians/"+name)
        for name in ("LICENSE","NOTICE"):z.write(name,"META-INF/"+name)
    package=tmp/guard.PLUGIN
    archive(lib.parent,package,'VariansOxygen/')
    with zipfile.ZipFile(package) as z:
        if z.testzip() or len(z.namelist())!=4:raise ValueError('ZIP')
        z.extractall(tmp/'test')
    jar=tmp/'test/VariansOxygen/lib/varians-oxygen.jar'
    with zipfile.ZipFile(jar) as z:
        if z.testzip() or 'varians/OxygenExtension.class' not in z.namelist() or not all(n.startswith('varians/') or n in ('META-INF/LICENSE','META-INF/NOTICE') for n in z.namelist()):raise ValueError('JAR')
    print('OK relecture ZIP et JAR sans SDK embarqué',flush=True)
    runtime=os.pathsep.join([str(jar),cp])
    # Compile against the re-extracted production JAR, never against test sources.
    qa=tmp/'qa'
    compile_to(qa,runtime,*sorted(Path('qa').glob('*.java')))
    bench={p.relative_to(qa).as_posix():p.read_bytes() for p in qa.rglob("*.class")}
    preview=guard.review_recipe(package.read_bytes(),guard.sources(),bench)
    candidate=guard.readzip(preview["recette/"+guard.PREFIX+"validation.zip"])
    dtd.assertValid(etree.fromstring(candidate["VariansOxygen/plugin.xml"],etree.XMLParser(no_network=True)))
    qa_jar=tmp/"recipe.jar"
    qa_jar.write_bytes(candidate["VariansOxygen/lib/varians-oxygen.jar"])
    runtime=os.pathsep.join([runtime,str(qa_jar)])
    compile_to(checks,runtime,'tests/Robust38.java','tests/Images35.java','tests/Segments34.java','tests/Review33.java','tests/Host.java','tests/Visual.java','tests/Advanced.java','tests/GallicaTest.java','tests/Navigation.java','tests/Stability.java','tests/Localization.java')
    for test in ('Stability','Host','Robust38','Images35','Segments34','Review33','Visual','Advanced','GallicaTest','Navigation'):
        run('java','-Djava.awt.headless=true','-Djava.util.prefs.userRoot='+str(tmp/test),'-cp',str(checks)+os.pathsep+runtime,'varians.'+test)

    for code in ('fr','en','de','it','ja','cs','ru'):
        run('java','-Djava.awt.headless=true','-Duser.language='+code,'-Djava.util.prefs.userRoot='+str(tmp/code),'-cp',str(checks)+os.pathsep+runtime,'varians.Localization',code)
        if os.environ.get("VARIANS_DISPLAY_TEST")=="1":
            for resolution,scale,logical in [('1280x800','1','1280x800'),('1920x1200','2','960x600')]:
                run('xvfb-run','-a','-s','-screen 0 '+resolution+'x24','java','-Djava.awt.headless=false',
                    '-Dsun.java2d.uiScale='+scale,'-Duser.language='+code,'-Djava.util.prefs.userRoot='+str(tmp/code),
                    '-cp',str(checks)+os.pathsep+runtime,'varians.Localization',code,'display',scale,logical)
    site=etree.parse("installer/updateSite.xml").getroot()
    ns="{http://www.oxygenxml.com/ns/extension}"
    ext=site.find(ns+"extension")
    descriptor=etree.parse("plugin/plugin.xml").getroot()
    if (site.tag!=ns+"extensions" or len(site)!=1 or ext.get("id")!=descriptor.get("id")
        or ext.findtext(ns+"version")!=version or ext.findtext(ns+"type")!="plugin"
        or ext.findtext(ns+"oxy_version")!="29.0+" or ext.find(ns+"location").get("href")!=package.name):
        raise ValueError("Inconsistent update site")
    guard.publish(package,compiled,bench)
    with zipfile.ZipFile("dist/"+guard.PREFIX+"installation.zip") as kit:
        if kit.read("updateSite.xml")!=Path("installer/updateSite.xml").read_bytes() or kit.read(package.name)!=package.read_bytes():
            raise ValueError("Invalid local update site")
    print("OK local update site, metadata and embedded archive")
