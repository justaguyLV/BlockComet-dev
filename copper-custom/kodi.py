#!/usr/bin/env python3
"""kodi.py <res-dir>

The Kodi-style look: flat list rows with a coloured bar on the focused or pressed row, flat panels with small corners.
Colours come from the "Kodi" surface option added by look.py, so every colour here follows the theme.
Each file is checked first, so an upstream change breaks the build instead of silently giving a different app.
"""
import os
import sys

res = sys.argv[1]
D = res + "/drawable"


def check(name, needle):
    t = open(f"{D}/{name}", encoding="utf-8").read()
    assert needle in t, f"{name}: expected text not found, upstream changed?"


def write(name, text):
    open(f"{D}/{name}", "w", encoding="utf-8").write(text)


for name in ("bg_menu_button.xml", "bg_right_pane.xml", "bg_popup_rounded.xml", "menu_background.xml"):
    check(name, "<corners")

HEAD = '<?xml version="1.0" encoding="utf-8"?>\n'
NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'

# the focused row: container colour with a bar in the accent colour on the start side
write("bg_kodi_focus.xml", HEAD + f"""<layer-list {NS}>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="?attr/colorPrimaryContainer" />
        </shape>
    </item>
    <item android:gravity="start">
        <shape android:shape="rectangle">
            <size android:width="4dp" />
            <solid android:color="?attr/colorPrimary" />
        </shape>
    </item>
</layer-list>
""")

# menu rows: flat, no fill until focused, pressed or selected
write("bg_menu_button.xml", HEAD + f"""<ripple {NS}
    android:color="?attr/colorPrimary">
    <item>
        <selector>
            <item android:state_focused="true" android:drawable="@drawable/bg_kodi_focus" />
            <item android:state_pressed="true" android:drawable="@drawable/bg_kodi_focus" />
            <item android:state_selected="true" android:drawable="@drawable/bg_kodi_focus" />
            <item>
                <shape android:shape="rectangle">
                    <solid android:color="@android:color/transparent" />
                </shape>
            </item>
        </selector>
    </item>
    <item android:id="@android:id/mask">
        <shape android:shape="rectangle">
            <solid android:color="@android:color/white" />
        </shape>
    </item>
</ripple>
""")

# the content panel: flat, thin outline, small corners
write("bg_right_pane.xml", HEAD + f"""<shape {NS}
    android:shape="rectangle">
    <corners android:radius="6dp" />
    <solid android:color="?attr/colorSurfaceContainerLow" />
    <stroke android:width="1dp" android:color="?attr/colorOutlineVariant" />
</shape>
""")

for name in ("bg_popup_rounded.xml", "menu_background.xml"):
    write(name, HEAD + f"""<shape {NS}
    android:shape="rectangle">
    <corners android:radius="6dp" />
    <solid android:color="?attr/colorSurfaceContainerHigh" />
    <stroke android:width="1dp" android:color="?attr/colorOutlineVariant" />
</shape>
""")
print("kodi look added")
