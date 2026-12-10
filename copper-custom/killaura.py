#!/usr/bin/env python3
"""Adds kill_aura.rs to the Horizon source.  usage: killaura.py <Horizon dir>"""
import pathlib, re, shutil, sys

here = pathlib.Path(__file__).parent
src = pathlib.Path(sys.argv[1]) / "crates/horizon-client/src"

def after(path, pattern, addition):
    s = path.read_text(encoding="utf-8")
    s, n = re.subn(pattern, lambda m: m.group(0) + addition, s)
    assert n == 1, f"{path}: {pattern!r} matched {n} times"
    path.write_text(s, encoding="utf-8")

shutil.copy(here / "kill_aura.rs", src / "game/kill_aura.rs")
after(src / "game.rs", r"(?m)^mod allays;\n", "mod kill_aura;\n")
after(src / "game/hand.rs", r"pub\(super\) fn tick_hand\(&mut self\) \{\n", "        self.tick_kill_aura();\n")
after(src / "game/chat.rs", r"self\.ui\.chat\.add_recent\(&message\);\n",
      "        if self.kill_aura_command(&message) {\n            return;\n        }\n")
print("kill aura added")
