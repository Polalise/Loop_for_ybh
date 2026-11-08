#!/usr/bin/env python3
"""Regenerates res/font/loop_a_variable.ttf from the full Noto Sans KR variable font.

Only Han ideographs, kana, bopomofo and supplementary-plane glyphs are removed, apart from the Han
characters FreeType's auto-hinter measures. Every other code point, the wght axis and the OpenType
layout tables stay, so Hangul text renders the same.
Removed characters fall back to the system font at runtime.

Run from anywhere inside the repository:
    python tools/subset_loop_a_font.py

Requires fonttools and pillow. The full font comes from git history, so the repository does not
need to keep a second copy.
"""
import io
import subprocess
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from PIL import ImageFont

FONT_PATH = "uhabits-android/src/main/res/font/loop_a_variable.ttf"
FULL_FONT_COMMIT = "4dd10e6d"
REMOVED_RANGES = (
    (0x2E80, 0x2FDF),  # CJK radicals
    (0x3040, 0x30FF),  # Hiragana and Katakana
    (0x3100, 0x312F),  # Bopomofo
    (0x31F0, 0x31FF),  # Katakana phonetic extensions
    (0x3400, 0x4DBF),  # CJK extension A
    (0x4E00, 0x9FFF),  # CJK unified ideographs
    (0xF900, 0xFAFF),  # CJK compatibility ideographs
    (0xFF66, 0xFF9F),  # Halfwidth Katakana
    (0x10000, 0x10FFFF),  # Supplementary planes
)
# This font has no hinting bytecode, so FreeType auto-hints it. Its CJK module, which also handles
# Hangul, measures these Han characters to set widths and blue zones. Removing them changes how
# Hangul is hinted. The list follows FreeType's standard characters and blue strings; the full font
# lacks some of them, mostly simplified forms. verify() is what confirms the list is sufficient.
AUTOHINTER_HAN = (
    "田囗"
    "他们你來們到和地对對就席我时時會来為能舰說说这這齊军同已愿既星是景民照现現理用置要軍那配里開雷露面顾"
    "个为人以個大有主些因它想意生當看着者自著裡过还进進過道還"
    "她将將年得情最样樣即吗吧听呢品响嗎师師收断斷明眼間间际陈限除陳随際隨"
    "事前學或政斯新沒没然特球第經谁起例別别制动動增指朝期构物确种調调費费都"
)
# The app only lays out horizontal text.
DROPPED_TABLES = ("vmtx", "vhea", "VORG", "VVAR")
SAMPLE_TEXT = "오늘 루틴 기록 완료 Loop 12,345.67 ㎏ ㎝ · … → 뷁똠쌰 ©"
SAMPLE_WEIGHTS = (400, 600, 650, 670, 700, 720, 730)
SAMPLE_SIZES = (11, 12, 13, 14, 16, 18, 20, 24, 28, 33, 36, 42, 48, 54, 63, 72, 96)


KEPT_CODE_POINTS = frozenset(map(ord, AUTOHINTER_HAN))


def is_removed(code_point):
    if code_point in KEPT_CODE_POINTS:
        return False
    return any(start <= code_point <= end for start, end in REMOVED_RANGES)


def build_subset(full_bytes):
    # Keeping the timestamp makes repeated runs produce identical bytes.
    font = TTFont(io.BytesIO(full_bytes), recalcTimestamp=False)
    options = subset.Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.notdef_outline = True
    options.drop_tables += list(DROPPED_TABLES)
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=[u for u in font.getBestCmap() if not is_removed(u)])
    subsetter.subset(font)
    output = io.BytesIO()
    font.save(output)
    return output.getvalue()


def render(font_bytes, weight, size):
    font = ImageFont.truetype(io.BytesIO(font_bytes), size)
    font.set_variation_by_axes([weight])
    mask = font.getmask(SAMPLE_TEXT, mode="L")
    return bytes(mask), mask.size


def verify(full_bytes, subset_bytes):
    full_cmap = TTFont(io.BytesIO(full_bytes)).getBestCmap()
    subset_font = TTFont(io.BytesIO(subset_bytes))
    subset_cmap = subset_font.getBestCmap()
    expected = {u for u in full_cmap if not is_removed(u)}
    if set(subset_cmap) != expected:
        raise SystemExit(f"cmap mismatch: {len(set(subset_cmap) ^ expected)} code points")
    axes = [(a.axisTag, a.minValue, a.maxValue) for a in subset_font["fvar"].axes]
    if axes != [("wght", 100.0, 900.0)]:
        raise SystemExit(f"wght axis changed: {axes}")
    for weight in SAMPLE_WEIGHTS:
        for size in SAMPLE_SIZES:
            if render(full_bytes, weight, size) != render(subset_bytes, weight, size):
                raise SystemExit(f"rendering differs at wght {weight}, {size}px")


def main():
    root = Path(__file__).resolve().parent.parent
    full_bytes = subprocess.run(
        ["git", "show", f"{FULL_FONT_COMMIT}:{FONT_PATH}"], cwd=root, capture_output=True, check=True
    ).stdout
    subset_bytes = build_subset(full_bytes)
    verify(full_bytes, subset_bytes)
    (root / FONT_PATH).write_bytes(subset_bytes)
    print(f"{FONT_PATH}: {len(full_bytes)} -> {len(subset_bytes)} bytes")


if __name__ == "__main__":
    main()
