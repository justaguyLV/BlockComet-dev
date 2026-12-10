#!/usr/bin/env python3
"""BlockComet 1.3: version name and the first-start intro.   usage: release13.py <java dir> <here> <copper dir>"""
import os, shutil, sys

java, here, root = sys.argv[1:4]

def sub(path, old, new):
    src = open(path, encoding="utf-8").read()
    assert src.count(old) == 1, f"{path}: expected exactly one {old!r}"
    open(path, "w", encoding="utf-8").write(src.replace(old, new))

sub(os.path.join(root, "app_mojo/build.gradle"), 'return "1.0.1-${dateToday}', 'return "1.3-${dateToday}')
os.makedirs(os.path.join(java, "intro"), exist_ok=True)
shutil.copy(os.path.join(here, "java/Intro.java"), os.path.join(java, "intro/Intro.java"))
anchor = "        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));"
sub(os.path.join(java, "fragments/MainMenuFragment.java"), anchor,
    anchor + "\n        git.artdeell.mojo.intro.Intro.show(requireActivity());")
print("1.3: version name and intro applied")
