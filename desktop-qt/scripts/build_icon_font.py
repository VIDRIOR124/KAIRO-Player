#!/usr/bin/env python3
"""
Download Material Symbols Rounded variable font + codepoints, keep ONLY
variable axes FILL (0..1) and wght (200..700) with GRAD=0, opsz=24, and
subset strictly to KAIRO's semantic icon catalog.

Outputs:
  - desktop-qt/fonts/kairo_symbols_rounded.ttf
  - desktop-qt/qml/KairoIconGlyphs.js
"""

import json
import os
import sys
import urllib.request
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

ROOT = Path(__file__).resolve().parent.parent
TMP_DIR = ROOT / "build" / "tmp_fonts"
OUT_TTF = ROOT / "fonts" / "kairo_symbols_rounded.ttf"
OUT_JS = ROOT / "qml" / "KairoIconGlyphs.js"

BASE_URL = "https://raw.githubusercontent.com/google/material-design-icons/master/variablefont"
TTF_NAME = "MaterialSymbolsRounded[FILL,GRAD,opsz,wght].ttf"
CP_NAME = "MaterialSymbolsRounded[FILL,GRAD,opsz,wght].codepoints"
TTF_URL = f"{BASE_URL}/MaterialSymbolsRounded%5BFILL%2CGRAD%2Copsz%2Cwght%5D.ttf"
CP_URL = f"{BASE_URL}/MaterialSymbolsRounded%5BFILL%2CGRAD%2Copsz%2Cwght%5D.codepoints"

# Map: KAIRO semantic icon name -> Material Symbols Rounded ligature name
ICON_MAP = {
    # Navigation & Library
    "home": "home",
    "search": "search",
    "music": "music_note",
    "libraryMusic": "library_music",
    "clock": "schedule",
    "user": "person",
    "disc": "album",
    "album": "album",
    "grid": "grid_view",
    "list": "view_list",
    "composer": "queue_music",
    "folder": "folder",
    "folderPlus": "create_new_folder",
    "audioFile": "audio_file",
    "layers": "layers",
    "heart": "favorite",
    "heartFilled": "favorite",
    "playlist": "playlist_play",
    "plAdd": "playlist_add",
    "radio": "radio",
    "globe": "language",
    "compass": "explore",
    "explore": "explore",
    "devices": "devices",
    "headphones": "headphones",
    "sliders": "tune",
    "tune": "tune",
    "palette": "palette",
    "settings": "settings",
    "send": "send",
    "cloud": "cloud",
    "star": "star",
    "check": "check",
    "checkCircle": "check_circle",
    "verified": "verified",
    "info": "info",
    "warning": "warning",

    # Transport & Audio Controls
    "play": "play_arrow",
    "pause": "pause",
    "prev": "skip_previous",
    "next": "skip_next",
    "shuffle": "shuffle",
    "repeat": "repeat",
    "lyrics": "lyrics",
    "lyricsSolid": "lyrics",
    "queue": "queue_music",
    "queueSolid": "queue_music",
    "volume": "volume_up",
    "volSolid": "volume_up",
    "mute": "volume_off",
    "eqSolid": "equalizer",
    "equalizer": "equalizer",
    "graphicEq": "graphic_eq",
    "wave": "graphic_eq",
    "waveBars": "equalizer",
    "speaker": "speaker",
    "highQuality": "high_quality",
    "bolt": "bolt",
    "allInclusive": "all_inclusive",
    "replay": "replay",
    "science": "science",
    "autoFix": "auto_fix_high",
    "speed": "speed",
    "memory": "memory",
    "mic": "mic",

    # Layout, Actions & Modals
    "sidebar": "left_panel_close",
    "panelRight": "right_panel_open",
    "refresh": "refresh",
    "sync": "sync",
    "restore": "restart_alt",
    "download": "download",
    "uploadFile": "upload_file",
    "paste": "content_paste",
    "back": "arrow_back",
    "chevronDown": "expand_more",
    "chevronRight": "chevron_right",
    "plus": "add",
    "addCircle": "add_circle",
    "trash": "delete",
    "close": "close",
    "sort": "sort",
    "filter": "filter_list",
    "bookmarkAdd": "bookmark_add",
    "edit": "edit",
    "openInFull": "open_in_full",
    "dragHandle": "drag_indicator",
    "update": "system_update_alt",
    "keyboard": "keyboard",
    "autoAwesome": "auto_awesome",
    "blurOn": "blur_on",
    "contrast": "contrast",
    "darkMode": "dark_mode",
    "trendingUp": "trending_up",

    # Network, NAS & Connect
    "dns": "dns",
    "code": "code",
    "lan": "lan",
    "wifi": "wifi",
    "usb": "usb",
    "pin": "pin",
    "qrCode": "qr_code_2",
    "link": "link",
    "lock": "lock",
    "shield": "shield",
    "timer": "timer",
}


def download_if_missing(url: str, dest: Path) -> None:
    if dest.exists() and dest.stat().st_size > 1000:
        print(f"Using cached {dest.name} ({dest.stat().st_size // 1024} KB)")
        return
    dest.parent.mkdir(parents=True, exist_ok=True)
    print(f"Downloading {dest.name}...")
    req = urllib.request.Request(url, headers={"User-Agent": "KAIRO-IconBuilder/1.0"})
    with urllib.request.urlopen(req, timeout=60) as resp, open(dest, "wb") as f:
        while True:
            chunk = resp.read(65536)
            if not chunk:
                break
            f.write(chunk)
    print(f"Downloaded {dest.name} ({dest.stat().st_size // 1024} KB)")


def parse_codepoints(path: Path) -> dict[str, int]:
    cps: dict[str, int] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        parts = line.strip().split()
        if len(parts) == 2:
            cps[parts[0]] = int(parts[1], 16)
    return cps


def main() -> int:
    ttf_path = TMP_DIR / TTF_NAME
    cp_path = TMP_DIR / CP_NAME
    download_if_missing(TTF_URL, ttf_path)
    download_if_missing(CP_URL, cp_path)

    cp_map = parse_codepoints(cp_path)
    missing = [f"{k}->{v}" for k, v in ICON_MAP.items() if v not in cp_map]
    if missing:
        print("ERROR: missing ligature names in codepoints:", missing, file=sys.stderr)
        return 1

    unicodes = sorted({cp_map[v] for v in ICON_MAP.values()})
    print(f"Validated {len(ICON_MAP)} semantic names -> {len(unicodes)} unique codepoints")

    # 1) Subset first for speed, retaining variation tables and dropping ligatures
    font = TTFont(str(ttf_path))
    opts = subset.Options()
    opts.layout_features = []
    opts.drop_tables += ["GSUB"]  # use direct PUA codepoints, no ligature bloat
    opts.name_IDs = ["*"]
    opts.name_legacy = True
    opts.name_languages = ["*"]
    subsetter = subset.Subsetter(options=opts)
    subsetter.populate(unicodes=unicodes)
    subsetter.subset(font)

    # 2) Fix GRAD=0 and opsz=24, keep FILL (0..1) and wght (200..700) variable!
    axes = {
        "GRAD": 0,
        "opsz": 24,
        "FILL": (0, 0, 1),
        "wght": (200, 400, 700),
    }
    inst = instantiateVariableFont(font, axes, inplace=False)

    # Rename family cleanly so DirectWrite never collides with a system font
    name_tbl = inst["name"]
    new_family = "KairoSymbolsRounded"
    for rec in name_tbl.names:
        if rec.nameID in (1, 4, 6, 16):
            val = new_family if rec.nameID in (1, 4, 16) else "KairoSymbolsRounded-Regular"
            name_tbl.setName(val, rec.nameID, rec.platformID, rec.platEncID, rec.langID)

    OUT_TTF.parent.mkdir(parents=True, exist_ok=True)
    inst.save(str(OUT_TTF))
    size_kb = OUT_TTF.stat().st_size / 1024.0
    print(f"Wrote {OUT_TTF} ({size_kb:.1f} KB)")

    # Verify axes on output font
    verify = TTFont(str(OUT_TTF))
    axis_tags = [a.axisTag for a in verify["fvar"].axes] if "fvar" in verify else []
    print(f"Output variable axes: {axis_tags}")
    print(f"Output family name: {verify['name'].getDebugName(1)}")

    # Generate QML JS pragma library map
    lines = [
        ".pragma library",
        "",
        "// Auto-generated by desktop-qt/scripts/build_icon_font.py",
        "var glyphs = ({",
    ]
    items = list(ICON_MAP.items())
    for i, (k, lig) in enumerate(items):
        code = cp_map[lig]
        comma = "," if i < len(items) - 1 else ""
        lines.append(f'    "{k}": "\\u{code:04x}"{comma}')
    lines += [
        "});",
        "",
        "function has(name) {",
        "    return glyphs.hasOwnProperty(name);",
        "}",
        "",
        "function glyph(name) {",
        "    return glyphs[name] || \"\";",
        "}",
        "",
    ]
    OUT_JS.write_text("\n".join(lines), encoding="utf-8")
    print(f"Wrote {OUT_JS} ({len(items)} entries)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
