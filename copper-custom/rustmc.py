#!/usr/bin/env python3
"""Adds the "Minecraft in Rust" button: opens a dialog that downloads the pinned community Android build of Horizon and
starts Android's installer (class: java/RustMinecraft.java).   usage: rustmc.py <res dir> <java dir> <here> <copper dir>"""
import os, shutil, sys
res, java, here, root = sys.argv[1:5]
manifest = os.path.join(root, "app_mojo/src/main/AndroidManifest.xml")

def sub(path, old, new):
    s = open(path, encoding="utf-8").read()
    assert s.count(old) == 1, f"{path}: expected exactly one {old!r}, found {s.count(old)}"
    open(path, "w", encoding="utf-8").write(s.replace(old, new))

os.makedirs(os.path.join(java, "rustmc"), exist_ok=True)
shutil.copy(os.path.join(here, "java/RustMinecraft.java"), os.path.join(java, "rustmc/RustMinecraft.java"))

# the button, last in the main menu list
sub(os.path.join(res, "layout/fragment_launcher.xml"),
    '\t\t</LinearLayout>\n\t</ScrollView>',
    '\n\t\t\t<com.kdt.mcgui.LauncherMenuButton\n\t\t\t\tandroid:id="@+id/rust_mc_button"\n\t\t\t\tstyle="@style/LauncherMenuButton.Universal"\n'
    '\t\t\t\tandroid:layout_width="match_parent"\n\t\t\t\tandroid:drawableStart="@drawable/ic_px_java_run"\n'
    '\t\t\t\tandroid:text="@string/blockcomet_rust_mc" />\n\t\t</LinearLayout>\n\t</ScrollView>')
sub(os.path.join(java, "fragments/MainMenuFragment.java"),
    "        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));",
    "        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));\n"
    "        view.findViewById(R.id.rust_mc_button).setOnClickListener(v -> git.artdeell.mojo.rustmc.RustMinecraft.open(requireActivity()));")

# button text
for folder, text in (("values", "Minecraft in Rust"), ("values-ar", "ماين كرافت بلغة Rust")):
    os.makedirs(os.path.join(res, folder), exist_ok=True)
    open(os.path.join(res, folder, "blockcomet_rust.xml"), "w", encoding="utf-8").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <string name="blockcomet_rust_mc">%s</string>\n</resources>\n' % text)

# manifest: permission to start the installer, and visibility of the game's package (for "Play")
sub(manifest, "    <queries>\n", '    <queries>\n        <package android:name="dev.horizon.android.dev"/>\n')
s = open(manifest, encoding="utf-8").read()
if "REQUEST_INSTALL_PACKAGES" not in s:
    sub(manifest, "    <application", '    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />\n    <application')

# FileProvider may also share the downloaded APK
paths = os.path.join(res, "xml/bc_file_paths.xml")
p = open(paths, encoding="utf-8").read()
if "rustmc" not in p:
    open(paths, "w", encoding="utf-8").write(p.replace("</paths>", '    <external-files-path name="rustmc" path="RustMC/" />\n</paths>'))
print("rust minecraft button added")
