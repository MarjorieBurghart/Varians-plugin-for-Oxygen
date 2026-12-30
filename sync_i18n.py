# SPDX-License-Identifier: Apache-2.0
"""Update only the approved short UI strings from a trusted local Varians checkout."""
import argparse
from pathlib import Path
from xml.etree import ElementTree as ET
import re
import sys
import hashlib
import json

# Shared texts checked against MarjorieBurghart/Varians 1ead2195ed66d64d750d95ae33ec8ee6a825999f
REFERENCE = "27424043a54634726815d67043c25bed3e2349916ea4f0cd6f09fa835b5afb03"

def check_local():
    catalogs = {}
    shared = []
    for path in sorted(Path(__file__).parent.joinpath("i18n").glob("*.xml")):
        root = ET.parse(path).getroot()
        if root.get("lang") != path.stem or not root.get("label"):
            raise ValueError(path)
        keys = {}
        for node in root:
            key = node.attrib["key"]
            if key in keys or len(node) or not (node.text or "").strip():
                raise ValueError((path,key))
            keys[key] = sorted(re.findall(r"{[^{}]*}",node.text))
            if not key.startswith("oxygen."):
                shared.append((path.stem,key,node.text))
        catalogs[path.stem] = keys
    if set(catalogs) != set("cs de en fr it ja ru".split()) or len(catalogs["fr"]) != 238:
        raise ValueError("language set or key count")
    for lang,keys in catalogs.items():
        if keys != catalogs["fr"]:
            raise ValueError((lang,"keys or placeholders differ"))
    raw = json.dumps(sorted(shared),ensure_ascii=False,separators=(",",":")).encode()
    digest = hashlib.sha256(raw).hexdigest()
    if len(shared)!=105 or digest != REFERENCE:
        raise ValueError(("review shared translations against upstream before updating REFERENCE",digest))
    print("OK 7 x 238 keys and placeholders, 105 shared labels match the Varians snapshot")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory",nargs="?",type=Path,help="Varians i18n directory")
    parser.add_argument("--apply",action="store_true",help="apply reviewed changes to XML files")
    args = parser.parse_args()
    if args.directory is None:
        if args.apply:
            parser.error("--apply requires a Varians directory")
        return check_local()
    changes = {}
    count = 0
    for target in sorted(Path(__file__).parent.joinpath("i18n").glob("*.xml")):
        tree = ET.parse(target)
        source = ET.parse(args.directory / target.name)
        if source.getroot().get("lang") != target.stem:
            raise ValueError(target.name)
        for node in tree.getroot():
            key = node.attrib["key"]
            if key.startswith("oxygen."):
                continue
            hits = source.findall(f"string[@key='{key}']")
            if len(hits)!=1 or not (hits[0].text or "").strip() or len(hits[0]):
                raise ValueError((target.name,key))
            value = hits[0].text
            if re.findall(r"{[^{}]*}",value) != re.findall(r"{[^{}]*}",node.text):
                raise ValueError((target.name,key,"placeholders"))
            count += 1
            if node.text != value:
                print(target.name,key,repr(node.text),"->",repr(value))
                node.text = value
                changes[target] = tree
    print(count,"shared strings checked,",len(changes),"catalogs with changes")
    if count != 105:
        raise ValueError("expected 105 shared labels")
    if args.apply:
        for path,tree in changes.items():
            tree.write(path,encoding="utf-8",xml_declaration=True)
    elif changes:
        sys.exit(1)

if __name__=="__main__":
    main()
