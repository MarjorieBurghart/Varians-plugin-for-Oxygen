# SPDX-License-Identifier: Apache-2.0
"""Only reviewed inputs may enter Git and the output packages."""
from pathlib import Path
from io import BytesIO
from hashlib import sha256
from zipfile import ZipFile, ZIP_DEFLATED
import subprocess, sys, re, tempfile, os

PREFIX = "Varians-Oxygen-0.31.0-"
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

def check_plugin(raw, files, compiled):
    package = readzip(raw)
    jarname = "VariansOxygen/lib/varians-oxygen.jar"
    jar = readzip(package.pop(jarname))
    expected = {"VariansOxygen/plugin.xml":files["plugin/plugin.xml"]}
    expected.update({"VariansOxygen/"+n:files[n] for n in META})
    require(package == expected,"plugin")
    entries = {"META-INF/"+n:files[n] for n in META}
    entries.update({"varians/demo/"+n:files["demonstration/"+n] for n in DEMO})
    entries.update({"varians/"+n:files[n] for n in CATALOGS})
    require("varians/OxygenExtension.class" in compiled, "entry point")
    for name,data in compiled.items():
        require(re.fullmatch(r"varians/[A-Za-z0-9_$]+\.class",name)
                and data.startswith(bytes.fromhex("cafebabe")), name)
    require(jar == {**entries,**compiled},"JAR")

def publish(path, compiled):
    files = sources()
    plugin = path.read_bytes()
    check_plugin(plugin, files, compiled)
    kit = {PLUGIN:plugin}
    for name,data in files.items():
        if name.startswith(("Quarante/","demonstration/","native/","Guide-","Quickstart-")) or name in (*META,"THIRD_PARTY_NOTICES.md"):
            kit[name] = data
        elif name.startswith("installer/"):
            kit[name.split("/",1)[1]] = data
    results = {PLUGIN:plugin, PREFIX+"installation.zip":packed(kit), PREFIX+"sources.zip":packed(files)}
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
