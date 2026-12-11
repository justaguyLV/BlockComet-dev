#!/usr/bin/env python3
"""Adds screen + game-audio recording to the Horizon APK (floating button).
usage: horizon-record.py <Horizon-Android source dir>"""
import pathlib, sys, os
root = pathlib.Path(sys.argv[1]) / "packaging/android"
here = pathlib.Path(__file__).parent
jdir = root / "java/dev/horizon/android"

def sub(path, old, new):
    s = path.read_text(encoding="utf-8")
    assert s.count(old) == 1, f"{path}: {old!r} found {s.count(old)}x"
    path.write_text(s.replace(old, new), encoding="utf-8")

for n in ("HorizonRecorder.java", "HorizonRecordService.java"):
    (jdir / n).write_text((here / "horizon-java" / n).read_text(encoding="utf-8"), encoding="utf-8")

act = jdir / "HorizonActivity.java"
sub(act, "        applyHighRefreshRate(this, 0);\n    }\n\n    private void loadGame()",
    "        applyHighRefreshRate(this, 0);\n        HorizonRecorder.attachButton(this);\n    }\n\n    private void loadGame()")
sub(act, "        super.onActivityResult(request, result, data);\n",
    "        super.onActivityResult(request, result, data);\n        if (request == HorizonRecorder.REQUEST) { HorizonRecorder.onProjectionResult(this, result, data); return; }\n")
man = root / "AndroidManifest.xml"
sub(man, '    <uses-permission android:name="android.permission.VIBRATE" />',
    '    <uses-permission android:name="android.permission.VIBRATE" />\n'
    '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />\n'
    '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />\n'
    '    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />')
sub(man, "        <activity android:name=\"dev.horizon.android.HorizonActivity\"",
    '        <service android:name="dev.horizon.android.HorizonRecordService" android:exported="false" android:foregroundServiceType="mediaProjection" />\n'
    '        <activity android:name="dev.horizon.android.HorizonActivity"')
