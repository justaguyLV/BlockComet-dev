#!/usr/bin/env python3
"""kodi_layout.py <res-dir>

The Kodi-style layout, written from scratch (no Kodi skin files, artwork or logo are used):
  - the left sidebar is a dark flat column with the app icon and name on top (like Kodi's logo row)
  - menu rows are bigger, left aligned, and the focused / pressed row is a solid accent band across the whole sidebar
  - the content pane is a flat panel with a soft blue glow, like Kodi's blue background
Only layout and drawables change: every view keeps its id, so no feature is touched.
Each anchor is checked first, so an upstream change breaks the build instead of giving a different app.
"""
import re
import sys

res = sys.argv[1]
HEAD = '<?xml version="1.0" encoding="utf-8"?>\n'
NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'


def read(p):
    return open(f"{res}/{p}", encoding="utf-8").read()


def write(p, t):
    open(f"{res}/{p}", "w", encoding="utf-8").write(t)


# 1. text and icon colour: on the accent band the text and the icon use the "on primary" colour
write("color/kodi_menu_content.xml", HEAD + f"""<selector {NS}>
    <item android:state_focused="true" android:color="?attr/colorOnPrimary" />
    <item android:state_pressed="true" android:color="?attr/colorOnPrimary" />
    <item android:state_selected="true" android:color="?attr/colorOnPrimary" />
    <item android:color="?attr/colorOnSurface" />
</selector>
""")

# 2. the focused row: a solid accent band
write("drawable/bg_kodi_focus.xml", HEAD + f"""<shape {NS}
    android:shape="rectangle">
    <solid android:color="?attr/colorPrimary" />
</shape>
""")

# 3. the sidebar background and the soft blue glow of the content pane
write("drawable/bg_kodi_sidebar.xml", HEAD + f"""<layer-list {NS}>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="?attr/colorSurfaceContainerLowest" />
        </shape>
    </item>
    <item android:gravity="end">
        <shape android:shape="rectangle">
            <size android:width="1dp" />
            <solid android:color="?attr/colorOutlineVariant" />
        </shape>
    </item>
</layer-list>
""")
write("drawable/bg_right_pane.xml", HEAD + f"""<layer-list {NS}>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="?attr/colorSurfaceContainerLow" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <gradient
                android:angle="315"
                android:startColor="#00000000"
                android:centerColor="#141E88E5"
                android:endColor="#4D1E88E5" />
        </shape>
    </item>
</layer-list>
""")

# 4. bigger, left aligned rows; the icon follows the text colour
p = "values/styles.xml"
s = read(p)
old = '<item name="android:textColor">?attr/colorOnSurface</item>'
assert old in s, "LauncherMenuButton textColor not found: upstream changed?"
s = s.replace(old, """<item name="android:textColor">@color/kodi_menu_content</item>
        <item name="android:drawableTint">@color/kodi_menu_content</item>
        <item name="android:gravity">center_vertical|start</item>
        <item name="android:textSize">@dimen/_11sdp</item>""", 1)
write(p, s)

# 5. the landscape main menu: narrower sidebar, dark sidebar, logo row on top
p = "layout-land/fragment_launcher.xml"
s = read(p)
assert 'app:layout_constraintGuide_percent="0.33"' in s, "pane guideline not found: upstream changed?"
s = s.replace('app:layout_constraintGuide_percent="0.33"', 'app:layout_constraintGuide_percent="0.30"', 1)

m = re.search(r'android:id="@\+id/left_sidebar"', s)
assert m, "left_sidebar not found: upstream changed?"
s = s[:m.end()] + '\n        android:background="@drawable/bg_kodi_sidebar"' + s[m.end():]

m = re.search(r'<LinearLayout\s+android:id="@\+id/left_sidebar_content"[^>]*>', s)
assert m, "left_sidebar_content not found: upstream changed?"
header = """
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingHorizontal="@dimen/padding_heavy"
                android:paddingVertical="@dimen/padding_large">

                <ImageView
                    android:layout_width="@dimen/_30sdp"
                    android:layout_height="@dimen/_30sdp"
                    android:contentDescription="@null"
                    android:src="@mipmap/ic_launcher" />

                <TextView
                    android:layout_width="0dp"
                    android:layout_height="wrap_content"
                    android:layout_marginStart="@dimen/padding_large"
                    android:layout_weight="1"
                    android:ellipsize="end"
                    android:maxLines="1"
                    android:text="@string/app_short_name"
                    android:textColor="?attr/colorOnSurface"
                    android:textSize="@dimen/_14sdp"
                    android:textStyle="bold" />
            </LinearLayout>
"""
s = s[:m.end()] + header + s[m.end():]
write(p, s)
print("kodi layout added")
