# SPDX-License-Identifier: Apache-2.0
"""Update only the approved short UI strings from a trusted local Varians checkout."""
import argparse
from pathlib import Path
from xml.etree import ElementTree as ET
import re
import sys

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory",type=Path,help="Varians i18n directory")
    parser.add_argument("--apply",action="store_true",help="apply reviewed changes to XML files")
    args = parser.parse_args()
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
    if args.apply:
        for path,tree in changes.items():
            tree.write(path,encoding="utf-8",xml_declaration=True)
    elif changes:
        sys.exit(1)

if __name__=="__main__":
    main()
