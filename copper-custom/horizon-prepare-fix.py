#!/usr/bin/env python3
"""Mojang republished the 26.3 version file, so the current one and the one the engine pins can list different
libraries; horizon-prepare then misses jars. Download the pinned file's libraries too.  usage: <Horizon dir>"""
import pathlib, sys

path = pathlib.Path(sys.argv[1]) / "tools/android_prepare.py"
s = path.read_text(encoding="utf-8")
anchor = "    index = manifest['assetIndex']\n"
extra = """    pinned_file = ROOT / '.local/minecraft' / version / 'manifest.json'
    if pinned_file.is_file():
        have = {str(item[1]) for item in files}
        for artifact in lab.client_library_artifacts(json.loads(pinned_file.read_text())):
            target = relative(directory / 'libraries', artifact['path'])
            if str(target) not in have:
                print(f"also needed by the pinned version file: {artifact['path']}", flush=True)
                files.append((artifact['url'], target, artifact['sha1']))
    else:
        print('error: the pinned version file could not be downloaded', flush=True)
"""
assert s.count(anchor) == 1
path.write_text(s.replace(anchor, extra + anchor), encoding="utf-8")
