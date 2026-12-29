# SPDX-License-Identifier: Apache-2.0
"""Only reviewed inputs may enter Git and the output packages."""
from pathlib import Path
from io import BytesIO
from hashlib import sha256
from zipfile import ZipFile, ZIP_DEFLATED
import subprocess, sys, re, tempfile, os

from xml.etree import ElementTree as ET
VERSION = ET.parse(Path(__file__).parent/"plugin/plugin.xml").getroot().get("version","")
if not re.fullmatch(r"[0-9]+[.][0-9]+[.][0-9]+",VERSION):
    raise ValueError("Invalid plugin version")
PREFIX = f"Varians-Oxygen-{VERSION}-"
PLUGIN = PREFIX + "plugin.zip"
META = ("LICENSE", "NOTICE")
DEMO = ("A1.png", "B1.png", "B2.png", "Deux-temoins.xml")
CATALOGS = ["i18n/"+c+".xml" for c in "fr en de cs it ja ru".split()]
INDEX = "public.sha256"

def require(ok, name):
    if not ok:
        raise ValueError("Unreviewed or inconsistent release input: " + name)

def digest(data):
    return sha256(data).hexdigest()

def validate(files):
    pins = {}
    for line in files[INDEX].decode().splitlines():
        h, name = line.split("  ", 1)
        require(name not in pins and re.fullmatch("[0-9a-f]{64}", h), name)
        pins[name] = h
    require(set(files) == set(pins) | {INDEX}, "inventory")
    for name, h in pins.items():
        data = files[name]
        require(digest(data) == h, name)
        require(not data.startswith(b"PK") and (b"\x00" not in data or name.endswith(".png")), name)
        if name != "guard.py":
            require(b"sermons" not in name.lower().encode() + data.lower(), name)
    return files

def sources():
    files = {}
    for p in Path(".").rglob("*"):
        if p.parts[0] in (".git", "dist", "__pycache__"):
            continue
        require(not p.is_symlink(), str(p))
        if p.is_file():
            files[p.as_posix()] = p.read_bytes()
    return validate(files)

def staged():
    def git(*args):
        return subprocess.check_output(["git", *args])
    files = {}
    for row in git("ls-files","--stage","-z").split(b"\0"):
        if not row:
            continue
        fields,path = row.split(b"\t",1)
        mode,oid,stage = fields.split()
        name = path.decode()
        require(mode in (b"100644",b"100755") and stage == b"0",name)
        files[name] = git("cat-file","blob",oid.decode())
    return validate(files)

def readzip(raw):
    with ZipFile(BytesIO(raw)) as z:
        names = z.namelist()
        require(len(names)==len(set(names)) and not z.comment, "ZIP")
        return {n:z.read(n) for n in names}

def packed(files):
    out = BytesIO()
    with ZipFile(out,"w",ZIP_DEFLATED) as z:
        for name,data in sorted(files.items()):
            z.writestr(name,data)
    require(readzip(out.getvalue()) == files, "round trip")
    return out.getvalue()

BENCH = set("NativeRun NativeDrag Probe RunJournal RunBundle AutoRun AutoCheck PaintProbe RecipeExtension".split())
FORBIDDEN = BENCH | {"Inspect","ProjectEdit"}
def production(name,data):
    outer=name.split("/")[-1].split(".")[0].split("$")[0]
    require(outer not in FORBIDDEN, name)
    for symbol in [b"java/awt/Robot", b"oxygen.test", b"oxygen.report",
                   *(("varians/"+k).encode() for k in FORBIDDEN)]:
        require(symbol not in data, name+" references "+symbol.decode())

def check_plugin(raw, files, compiled):
    package = readzip(raw)
    jarname = "VariansOxygen/lib/varians-oxygen.jar"
    jar = readzip(package.pop(jarname))
    expected = {"VariansOxygen/plugin.xml":files["plugin/plugin.xml"]}
    expected.update({"VariansOxygen/"+n:files[n] for n in META})
    require(package == expected,"plugin")
    entries = {"META-INF/"+n:files[n] for n in META}
    entries.update({"varians/"+n:files[n] for n in CATALOGS})
    require("varians/OxygenExtension.class" in compiled, "entry point")
    for name,data in compiled.items():
        production(name,data)
        require(re.fullmatch(r"varians/[A-Za-z0-9_$]+\.class",name)
                and data.startswith(bytes.fromhex("cafebabe")), name)
    require(jar == {**entries,**compiled},"JAR")

def review_recipe(plugin,files,qa):
    # Reuse the exact anonymous catalogue binary, adding only the reviewed test payload.
    package=readzip(plugin)
    key="VariansOxygen/lib/varians-oxygen.jar"
    jar=readzip(package[key])
    names=set()
    for name,data in qa.items():
        require(re.fullmatch(r"varians/[A-Za-z0-9_$]+[.]class",name) and name not in jar,name)
        names.add(name.split("/")[1].split(".")[0].split("$")[0])
    require(names==BENCH,"validation classes "+repr(names ^ BENCH))
    jar.update(qa)
    jar.update({"varians/demo/"+n:files["demonstration/"+n] for n in DEMO})
    package[key]=packed(jar)
    descriptor=package["VariansOxygen/plugin.xml"].replace(b"varians.OxygenExtension",b"varians.RecipeExtension").replace(b'name="Varians pour Oxygen"',b'name="Varians QA"')
    package["VariansOxygen/plugin.xml"]=descriptor
    name=PREFIX+"validation.zip"
    xml=files["installer/updateSite.xml"].replace(PLUGIN.encode(),name.encode()).replace(b"<name>Varians pour Oxygen</name>",b"<name>Varians QA</name>")
    return {"recette/"+name:packed(package),"recette/updateSite.xml":xml}

def publish(path, compiled, qa):
    files = sources()
    plugin = path.read_bytes()
    check_plugin(plugin, files, compiled)
    kit = {PLUGIN:plugin}
    for name,data in files.items():
        if name.startswith(("Quarante/","demonstration/","Guide-","Quickstart-")) or name in (*META,"THIRD_PARTY_NOTICES.md"):
            kit[name] = data
        elif name.startswith("installer/"):
            kit[name.split("/",1)[1]] = data
    recipe=review_recipe(plugin,files,qa)
    recipe.update({n:v for n,v in files.items() if n.startswith("native/") or n in META or n=="installer/Resultats.html"})
    results = {PLUGIN:plugin, PREFIX+"recette.zip":packed(recipe), PREFIX+"installation.zip":packed(kit), PREFIX+"sources.zip":packed(files)}
    results["SHA256SUMS"] = "".join(digest(data)+"  "+name+"\n" for name,data in results.items()).encode()
    out = Path("dist")
    require(not out.is_symlink(), "dist")
    out.mkdir(exist_ok=True)
    require({p.name for p in out.iterdir()} <= results.keys(),"dist")
    with tempfile.TemporaryDirectory(dir=out) as d:
        for name,data in results.items():
            f = Path(d,name)
            f.write_bytes(data)
            os.replace(f,out/name)
    print("OK",len(files),"sources,",len(compiled),"classes,",len(kit),"installation entries")

if __name__ == "__main__":
    print("OK",len(staged() if "--index" in sys.argv else sources()),"reviewed files")
