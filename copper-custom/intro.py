#!/usr/bin/env python3
"""Version 1.3 and the first-start intro (java/Intro.java).   usage: intro.py <java dir> <here> <copper dir>"""
import os, shutil, sys

java, here, root = sys.argv[1:4]

def sub(path, old, new):
    s = open(path, encoding="utf-8").read()
    assert s.count(old) == 1, f"{path}: expected exactly one {old!r}"
    open(path, "w", encoding="utf-8").write(s.replace(old, new))

sub(os.path.join(root, "app_mojo/build.gradle"), "versionName getVersionName()", 'versionName "1.3"')
os.makedirs(os.path.join(java, "intro"), exist_ok=True)
shutil.copy(os.path.join(here, "java/Intro.java"), os.path.join(java, "intro/Intro.java"))
anchor = "        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));"
sub(os.path.join(java, "fragments/MainMenuFragment.java"), anchor,
    anchor + "\n        git.artdeell.mojo.intro.Intro.showOnce(requireActivity());")
print("version 1.3 and intro added")
