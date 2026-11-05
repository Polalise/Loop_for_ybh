#!/usr/bin/env python3
"""Shrinks loop_a_variable.ttf by dropping CJK ideographs, kana and bopomofo.

Everything else is kept (Latin, Greek, Cyrillic, symbols, all 11,172 Hangul
syllables, all jamo), together with layout features, name records and the
wght axis (100-900).

Reproduce from the original font:
  git show 3f265014:uhabits-android/src/main/res/font/loop_a_variable.ttf > orig.ttf
  python tools/subset_loop_font.py orig.ttf uhabits-android/src/main/res/font/loop_a_variable.ttf
"""
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

REMOVED_RANGES = [
    (0x2E80, 0x2FDF),    # CJK radicals, Kangxi radicals
    (0x3400, 0x4DBF),    # CJK extension A
    (0x4E00, 0x9FFF),    # CJK unified ideographs
    (0xF900, 0xFAFF),    # CJK compatibility ideographs
    (0x20000, 0x3FFFF),  # CJK extensions B and later
    (0x3040, 0x30FF),    # Hiragana, Katakana
    (0x31F0, 0x31FF),    # Katakana phonetic extensions
    (0xFF65, 0xFF9F),    # Halfwidth katakana
    (0x3100, 0x312F),    # Bopomofo
    (0x31A0, 0x31BF),    # Bopomofo extended
]


def main(src, dst):
    font = TTFont(src)
    removed = {cp for lo, hi in REMOVED_RANGES for cp in range(lo, hi + 1)}
    keep = sorted(cp for cp in font.getBestCmap() if cp not in removed)
    options = subset.Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    options.notdef_outline = True
    options.glyph_names = False
    options.legacy_kern = True
    options.hinting = True
    options.drop_tables = []
    sub = subset.Subsetter(options)
    sub.populate(unicodes=keep)
    sub.subset(font)
    font.save(dst)
    out = TTFont(dst)
    assert "fvar" in out and "gvar" in out, "variation tables missing"
    axes = {a.axisTag: (a.minValue, a.maxValue) for a in out["fvar"].axes}
    assert axes.get("wght") == (100.0, 900.0), axes
    cmap = out.getBestCmap()
    missing = [cp for cp in range(0xAC00, 0xD7A4) if cp not in cmap]
    assert not missing, f"Hangul syllables missing: {len(missing)}"
    print(f"kept {len(keep)} code points, axes {axes}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
