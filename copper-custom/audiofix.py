#!/usr/bin/env python3
"""Screen recordings had no game sound: turn on the launcher's own "force OpenSL" audio option for everyone.
The preference gets a new key, so installs that already saved the old default (off) get it too.
usage: audiofix.py <copper dir>"""
import os, sys

main = os.path.join(sys.argv[1], "app_mojo/src/main")

def sub(path, old, new):
    path = os.path.join(main, path)
    s = open(path, encoding="utf-8").read()
    assert s.count(old) == 1, f"{path}: expected exactly one {old!r}"
    open(path, "w", encoding="utf-8").write(s.replace(old, new))

sub("java/git/artdeell/mojo/prefs/LauncherPreferences.java",
    'getBoolean("alsoftForceOpenSL", false)', 'getBoolean("blockcometOpenSL", true)')
sub("res/xml/pref_experimental.xml",
    'android:defaultValue="false"\n            android:key="alsoftForceOpenSL"',
    'android:defaultValue="true"\n            android:key="blockcometOpenSL"')
print("game audio can be recorded: OpenSL on by default")
