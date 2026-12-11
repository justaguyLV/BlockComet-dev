#!/usr/bin/env python3
"""Adds a corner-roundness setting (Sharp / Normal / Round) to the Horizon launcher
appearance page. usage: horizon-extras.py <Horizon-Android source dir>"""
import pathlib, sys

src = pathlib.Path(sys.argv[1]) / "crates/horizon-client/src"

def sub(path, old, new, count=1):
    s = path.read_text(encoding="utf-8")
    assert s.count(old) == count, f"{path}: {old!r} found {s.count(old)}x"
    path.write_text(s.replace(old, new), encoding="utf-8")

theme = src / "ui_theme.rs"
sub(theme, "pub fn preference(dir: &Path, key: &str)", '''static UI_ROUND: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(100);
pub fn ui_round_percent() -> u32 {
    UI_ROUND.load(std::sync::atomic::Ordering::Relaxed)
}
pub fn load_ui_round(dir: &Path) {
    if let Some(p) = preference(dir, "ui_round").and_then(|v| v.parse::<u32>().ok()) {
        UI_ROUND.store(p.min(200), std::sync::atomic::Ordering::Relaxed);
    }
}
pub fn save_ui_round(dir: &Path, percent: u32) {
    UI_ROUND.store(percent.min(200), std::sync::atomic::Ordering::Relaxed);
    set_preference(dir, "ui_round", Some(&percent.to_string()));
}
pub fn preference(dir: &Path, key: &str)''')
sub(theme, "let r = (radius * self.density)", "let r = (radius * (ui_round_percent() as f32 / 100.0) * self.density)", count=3)

pages = src / "android/launcher_pages.rs"
sub(pages, "    SetThemeBackgroundMode(horizon_client::ui_theme::BackgroundMode),\n",
    "    SetThemeBackgroundMode(horizon_client::ui_theme::BackgroundMode),\n    SetUiRound(u32),\n")
sub(pages, "                cy += 50.0;\n\n                // 3. Preset Themes Grid", '''                cy += 50.0;

                // corner style: Sharp / Normal / Round
                if cy + 38.0 >= list_top && cy <= list_bottom {
                    let cur = horizon_client::ui_theme::ui_round_percent();
                    let w3 = (content_w - 12.0) / 3.0;
                    for (i, (lbl, pct)) in [("Sharp", 30u32), ("Normal", 100), ("Round", 170)]
                        .into_iter()
                        .enumerate()
                    {
                        let r = [content_x + i as f32 * (w3 + 6.0), cy, w3, 38.0];
                        button(ui, &mut self.targets, r, lbl, Action::SetUiRound(pct), cur == pct);
                        self.list_targets.push((r, Action::SetUiRound(pct)));
                    }
                }
                cy += 50.0;

                // 3. Preset Themes Grid''')
sub(pages, "            Some(Action::SetThemeBackgroundMode(mode)) => {", '''            Some(Action::SetUiRound(percent)) => {
                horizon_client::ui_theme::save_ui_round(&self.home, percent);
                horizon_client::ui_theme::reset_atlas();
                self.anim.trigger_theme_pulse();
                self.catalog.status = "Corner style updated.".into();
            }
            Some(Action::SetThemeBackgroundMode(mode)) => {''')
sub(src / "android/launcher.rs", "        horizon_client::ui_theme::set_ui_scale_percent(catalog.config.ui_scale_percent);\n        horizon_client::ui_theme::motion::set_launcher_animations_disabled(",
    "        horizon_client::ui_theme::load_ui_round(&home);\n        horizon_client::ui_theme::set_ui_scale_percent(catalog.config.ui_scale_percent);\n        horizon_client::ui_theme::motion::set_launcher_animations_disabled(")
