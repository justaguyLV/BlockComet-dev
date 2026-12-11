#!/usr/bin/env python3
"""BlockComet name, colours and logo for the Horizon launcher UI (patched before the native library is built).
usage: rebrand.py <Horizon-Android source dir>"""
import pathlib, re, sys

root = pathlib.Path(sys.argv[1])
src = root / "crates/horizon-client/src"
theme = src / "ui_theme.rs"

def sub(path, old, new):
    s = path.read_text(encoding="utf-8")
    assert s.count(old) >= 1, f"{path}: {old!r} not found"
    path.write_text(s.replace(old, new), encoding="utf-8")

# blue instead of the green default
sub(theme, "0x0D1714, 0x152620, 0x34D399, 0x0F231C, 0x163329, 0x0A120F, false,",
           "0x0B1220, 0x14203A, 0x2E8BFF, 0x0D1B33, 0x122848, 0x080E1A, false,")
for old, new in (("#0D1714", "#0B1220"), ("#152620", "#14203A"), ("#0F231C", "#0D1B33"),
                 ("#163329", "#122848"), ("#0A120F", "#080E1A")):
    sub(theme, f'"{old}"', f'"{new}"')
sub(theme, 'custom_accent_hex: "#34D399".into()', 'custom_accent_hex: "#2E8BFF".into()')
# settings already saved with the old green default move to the new blue one
s = theme.read_text(encoding="utf-8")
s, n = re.subn(r"(pub fn resolve\(&self\) -> ResolvedTheme \{\n)",
               r'\1        if self.custom_accent_hex.eq_ignore_ascii_case("#34D399") {\n            return Self::default().resolve();\n        }\n', s)
assert n == 1, "resolve() not found"
# comet + block logo instead of the H
s, n = re.subn(r"(pub fn horizon_logo\(&mut self, x: f32, y: f32, size: f32\) \{\n).*?(\n    \})",
               r'''\1        let u = size / 16.0;
        self.rounded(x, y, size, size, 3.5 * u, color::hex(0x0F7BFF, 255));
        self.rounded(x + 2.0 * u, y + 2.5 * u, 5.0 * u, 1.2 * u, 0.6 * u, color::hex(0x7DB8FF, 255));
        self.rounded(x + 3.5 * u, y + 4.6 * u, 3.5 * u, 1.2 * u, 0.6 * u, color::hex(0x7DB8FF, 255));
        self.rounded(x + 4.0 * u, y + 6.5 * u, 8.5 * u, 7.5 * u, 1.2 * u, color::hex(0x211F1B, 255));
        self.rounded(x + 4.0 * u, y + 6.5 * u, 8.5 * u, 2.8 * u, 1.2 * u, color::hex(0xB4CCF5, 255));
        self.rounded(x + 10.5 * u, y + 4.0 * u, 3.0 * u, 3.0 * u, 1.5 * u, color::hex(0xFFFFFF, 255));\2''', s, flags=re.S)
assert n == 1, "logo not found"
theme.write_text(s, encoding="utf-8")

# community links
sub(src / "android/platform.rs", "https://github.com/GoyDevv/Horizon-Android", "https://github.com/justaguyLV/BlockComet-dev")
sub(src / "android/launcher_pages.rs", "https://discord.gg/CjyWBu2mC7", "https://discord.gg/4jvJNMSQW")

# visible name: only inside string literals, so identifiers, links, paths and JNI names stay
literal = re.compile(r'"(?:[^"\\\n]|\\.)*"')

def rename(m):
    text = m.group(0)
    if "://" in text:
        return text
    text = re.sub(r"\bHorizon\b(?! Mixins)", "BlockComet", text)
    return re.sub(r"\bHORIZON\b(?![_-])", "BLOCKCOMET", text)

count = 0
skip = {"mod_api", "vanillagen", "bin"}  # mod interface, world generation and developer tools
paths = [p for p in src.rglob("*.rs") if not skip & set(p.relative_to(src).parts)]
for path in [*paths, root / "crates/horizon-threads/src/boot_paint.rs"]:
    lines = path.read_text(encoding="utf-8").split("\n")
    for i, line in enumerate(lines):
        if ("Horizon" not in line and "HORIZON" not in line) or "'\"'" in line:
            continue
        new = literal.sub(rename, line)
        if new != line:
            lines[i] = new
            count += 1
    path.write_text("\n".join(lines), encoding="utf-8")
assert count > 20, f"only {count} names replaced"

# the preset that now holds the blue colours gets a matching name
s = theme.read_text(encoding="utf-8")
assert s.count('"Emerald Forest"') >= 1, "preset name not found"
theme.write_text(s.replace('"Emerald Forest"', '"BlockComet Blue"'), encoding="utf-8")

# OpenGL ES by default. The setting gets a new key, so an already saved Vulkan choice moves to OpenGL
# once; whatever is picked in Settings afterwards is kept.
catalog = src / "android/catalog.rs"
sub(catalog, "    OpenGl,\n    #[default]\n    VulkanCompatibility,", "    #[default]\n    OpenGl,\n    VulkanCompatibility,")
sub(catalog, "    pub renderer: RendererMode,\n    pub render_scale", '    #[serde(rename = "blockcomet_renderer")]\n    pub renderer: RendererMode,\n    pub render_scale')
sub(catalog, 'value.get("renderer")', 'value.get("blockcomet_renderer")')
sub(catalog, "config.renderer = RendererMode::VulkanCompatibility;", "config.renderer = RendererMode::OpenGl;")
sub(src / "android/launcher.rs", "catalog.config.renderer = crate::catalog::RendererMode::VulkanCompatibility;",
    "catalog.config.renderer = crate::catalog::RendererMode::OpenGl;")
print(f"rebrand applied ({count} lines)")
