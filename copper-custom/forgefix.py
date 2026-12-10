#!/usr/bin/env python3
"""Forge/NeoForge 1.17+ load the classpath as Java modules, where filedialog_bridge.jar and lwjgl-tinyfd both export
org.lwjgl.util.tinyfd and the game dies with ResolutionException. Do not prepend the bridge for those launchers
(file pickers inside the game stay inactive there).   usage: forgefix.py <java dir>"""
import os, sys

path = os.path.join(sys.argv[1], "utils", "jre", "GameRunner.java")
old = "        classpath = prependFileDialogBridge(activity, classpath);\n"
new = ("        String entryPoint = String.valueOf(versionInfo.mainClass);\n"
       "        if (!entryPoint.startsWith(\"cpw.mods.\") && !entryPoint.startsWith(\"net.minecraftforge.bootstrap.\"))\n"
       "            classpath = prependFileDialogBridge(activity, classpath);\n")
src = open(path, encoding="utf-8").read()
assert src.count(old) == 1, f"{path}: bridge call not found"
open(path, "w", encoding="utf-8").write(src.replace(old, new))
print("Forge module conflict fix applied")
