#!/usr/bin/env python3
"""Minecraft in Rust, inside the app: adds Horizon's Android build (Minecraft Java rewritten in Rust, port by GoyDevv, MIT;
Horizon itself is LGPL-3.0) to this app at build time. Everything is pinned by SHA-256:
  * the native library libhorizon_android.so and engine-data.zip, taken unmodified from release v1.0.1 (arm64 and armv7 APKs),
  * the three Java files (HorizonActivity, HorizonDocumentsProvider, NativeMods) at the exact commit that APK was built from.
Then a menu button starts the game's activity (java/RustMinecraft.java).
usage: rustmc.py <res dir> <java dir> <here> <copper dir>"""
import hashlib, io, os, re, shutil, sys, time, urllib.request, zipfile

res, java, here, root = sys.argv[1:5]
main = os.path.join(root, "app_mojo/src/main")
manifest = os.path.join(main, "AndroidManifest.xml")

REL = "https://github.com/GoyDevv/Horizon-Android/releases/download/v1.0.1/Horizon-Android-v1.0.1-"
# ABI -> SHA-256 of that release APK (64-bit first: engine-data.zip and the licences are taken from it)
APKS = {
    "arm64-v8a": "712f83a8f74651e66a813e8680289e2918b932de998d28e312ece961910fb3ed",
    "armeabi-v7a": "e80173fb5af9b14a69994e8abe6a57e33e9a414d36d8c56c8bb24ae441b69a68",
}
SRC_COMMIT = "f1a105d2745a866fe287a8159738c0a20421f772"
SRC_BASE = f"https://raw.githubusercontent.com/GoyDevv/Horizon-Android/{SRC_COMMIT}/packaging/android"
SRC = {
    "HorizonActivity.java": "8dba24ac0129915e844688c39f975231de0e379bd0b9b5d0f6c92d3869965d78",
    "HorizonDocumentsProvider.java": "1d2c0522ca2901b04f7e310d6f8b9e905aa5f7eff364faff803758b30d9ff73f",
    "NativeMods.java": "2f2b5ec5db4f44746b69fcf377246a6270a016847c625a62484d443547fbea39",
}

def fetch(url, sha):
    last = None
    for _ in range(4):
        try:
            data = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "blockcomet-build"}), timeout=120).read()
            if hashlib.sha256(data).hexdigest() != sha:
                raise SystemExit(f"checksum mismatch for {url}")
            return data
        except SystemExit:
            raise
        except Exception as e:
            last = e
            time.sleep(3)
    raise SystemExit(f"could not download {url}: {last}")

def sub(path, old, new):
    s = open(path, encoding="utf-8").read()
    assert s.count(old) == 1, f"{path}: expected exactly one {old!r}, found {s.count(old)}"
    open(path, "w", encoding="utf-8").write(s.replace(old, new))

# 1. native libraries (32 and 64-bit) + engine data + licences from the pinned release
apks = {}
local = os.environ.get("HORIZON_APKS", "")
for abi, sha in APKS.items():
    if all(os.path.isfile(os.path.join(local, f"{a}.apk")) for a in APKS):  # BlockComet-branded build (CI job horizon-ui)
        print(f"Minecraft in Rust ({abi}): BlockComet build")
        apks[abi] = zipfile.ZipFile(os.path.join(local, f"{abi}.apk"))
    else:
        print(f"Minecraft in Rust ({abi}): pinned Horizon release")
        apks[abi] = zipfile.ZipFile(io.BytesIO(fetch(f"{REL}{abi}.apk", sha)))
    so_dir = os.path.join(main, "jniLibs", abi)
    os.makedirs(so_dir, exist_ok=True)
    open(os.path.join(so_dir, "libhorizon_android.so"), "wb").write(apks[abi].read(f"lib/{abi}/libhorizon_android.so"))
apk = apks["arm64-v8a"]   # engine data of both builds holds the same content (only the JSON ordering differs)
assets = os.path.join(main, "assets")
open(os.path.join(assets, "engine-data.zip"), "wb").write(apk.read("assets/engine-data.zip"))
os.makedirs(os.path.join(assets, "horizon"), exist_ok=True)
for n in ("LICENSE.txt", "THIRD_PARTY_NOTICES.md"):
    open(os.path.join(assets, "horizon", n), "wb").write(apk.read("assets/" + n))

# 2. the game's Java glue (package dev.horizon.android: the native code looks these classes up by name)
gdir = os.path.join(main, "java/dev/horizon/android")
os.makedirs(gdir, exist_ok=True)
for name, sha in SRC.items():
    open(os.path.join(gdir, name), "wb").write(fetch(f"{SRC_BASE}/java/dev/horizon/android/{name}", sha))

# 3. its theme, its activity (the provider class is compiled but not exposed)
os.makedirs(os.path.join(res, "values"), exist_ok=True)
open(os.path.join(res, "values/blockcomet_horizon_theme.xml"), "w", encoding="utf-8").write(
    '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
    '    <style name="HorizonGameTheme" parent="android:style/Theme.Material.NoActionBar">\n'
    '        <item name="android:windowFullscreen">true</item>\n        <item name="android:windowActionModeOverlay">true</item>\n'
    '        <item name="android:windowNoTitle">true</item>\n        <item name="android:colorAccent">#9a86ff</item>\n    </style>\n</resources>\n')
sub(manifest, "    </application>",
    '        <activity android:name="dev.horizon.android.HorizonActivity" android:exported="false"\n'
    '            android:screenOrientation="sensorLandscape"\n'
    '            android:configChanges="orientation|screenSize|keyboardHidden|keyboard|density|screenLayout"\n'
    '            android:windowSoftInputMode="adjustResize" android:theme="@style/HorizonGameTheme">\n'
    '            <meta-data android:name="android.app.lib_name" android:value="horizon_android" />\n'
    '            <meta-data android:name="android.app.func_name" android:value="horizon_on_create" />\n'
    '        </activity>\n    </application>')

# 4. our class + the button (last in the main menu list)
# recording with game sound inside the Rust game (java/HorizonRecorder.java)
os.makedirs(os.path.join(java, "record"), exist_ok=True)
horizon_activity = os.path.join(gdir, "HorizonActivity.java")
sub(horizon_activity, "        super.onCreate(savedInstanceState);\n        applyHighRefreshRate(this, 0);\n    }\n",
    "        super.onCreate(savedInstanceState);\n        applyHighRefreshRate(this, 0);\n        git.artdeell.mojo.record.HorizonRecorder.attach(this);\n    }\n")
sub(horizon_activity, "        super.onActivityResult(request, result, data);\n",
    "        super.onActivityResult(request, result, data);\n        if (git.artdeell.mojo.record.HorizonRecorder.onResult(this, request, result, data)) return;\n")
sub(horizon_activity, "    @Override protected void onActivityResult(",
    "    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {\n"
    "        super.onRequestPermissionsResult(request, permissions, results);\n"
    "        git.artdeell.mojo.record.HorizonRecorder.onPermission(this, request, results);\n    }\n\n"
    "    @Override protected void onActivityResult(")

os.makedirs(os.path.join(java, "rustmc"), exist_ok=True)
shutil.copy(os.path.join(here, "java/RustMinecraft.java"), os.path.join(java, "rustmc/RustMinecraft.java"))
# both orientations have their own main menu: the button goes into each one
button = ('<com.kdt.mcgui.LauncherMenuButton\n\t\t\t\tandroid:id="@+id/rust_mc_button"\n\t\t\t\tstyle="@style/LauncherMenuButton.Universal"\n'
          '\t\t\t\tandroid:layout_width="match_parent"\n\t\t\t\tandroid:drawableStart="@drawable/ic_px_java_run"\n'
          '\t\t\t\tandroid:text="@string/blockcomet_rust_mc" />\n\t\t')
for folder in ("layout", "layout-land"):
    path = os.path.join(res, folder, "fragment_launcher.xml")
    xml = open(path, encoding="utf-8").read()
    found = list(re.finditer(r"</LinearLayout>\s*</ScrollView>", xml))
    assert len(found) == 1, f"{path}: menu list not found"
    at = found[0].start()
    open(path, "w", encoding="utf-8").write(xml[:at] + button + xml[at:])
sub(os.path.join(java, "fragments/MainMenuFragment.java"),
    "        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));",
    "        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));\n"
    "        View rustButton = view.findViewById(R.id.rust_mc_button);\n        if (rustButton != null) rustButton.setOnClickListener(v -> git.artdeell.mojo.rustmc.RustMinecraft.open(requireActivity()));")
for folder, text in (("values", "Minecraft in Rust"), ("values-ar", "ماين كرافت بلغة Rust")):
    os.makedirs(os.path.join(res, folder), exist_ok=True)
    open(os.path.join(res, folder, "blockcomet_rust.xml"), "w", encoding="utf-8").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <string name="blockcomet_rust_mc">%s</string>\n</resources>\n' % text)
print("Minecraft in Rust added (in-app)")
