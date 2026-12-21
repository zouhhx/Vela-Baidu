#!/usr/bin/env python3
"""Lossless Protobuf patcher for Baidu Map Android offline `.sty` files.

Fixes three Baidu Custom Map Editor export incompatibilities with Baidu Map-Navi SDK 9.0.2:
1. High-zoom black water: strips legacy `field 7` (`MapRes/water1/2/3`) from water polygon
   styles (and harmonizes residual template blue water fills), matching SDK 9.0.2's solid-fill
   `mode_1/map.sty` behavior across all zoom levels.
2. Oversized road labels: scales down road-name text `fontSize` (field 5) from 23..36 to
   18..23 (aligned between light and dark styles) without touching administrative division or
   anchor POI labels.
3. Dark-mode bright residual features: tones down daytime `#D3DDF0/#ADBDD8` bridge/passage
   polygons and bright daytime facility lines left over in `vela_map_dark.sty`.

Idempotent: running again on already-patched `.sty` files produces identical output.
"""

from __future__ import annotations

import os
import struct
import sys
from typing import Dict, List, Set, Tuple

# ABGR (0xAABBGGRR) color helpers
def rgba_to_abgr(r: int, g: int, b: int, a: int = 0xFF) -> int:
    return (a << 24) | (b << 16) | (g << 8) | r


LIGHT_WATER_ABGR = rgba_to_abgr(0xDD, 0xE7, 0xF0)  # #DDE7F0
DARK_WATER_ABGR = rgba_to_abgr(0x14, 0x1E, 0x2B)   # #141E2B
TEMPLATE_BLUE_WATER_ABGR = 0xFFFED5AD              # #ADD5FE residual template water

LIGHT_ROAD_TEXT_ABGR = rgba_to_abgr(0x4E, 0x58, 0x66)  # #4E5866
DARK_ROAD_TEXT_ABGR = rgba_to_abgr(0xAA, 0xB4, 0xC5)   # #AAB4C5

# Daytime bridge/passage polygon colors leaked into vela_map_dark.sty
DAY_BRIDGE_FILL_ABGR = rgba_to_abgr(0xD3, 0xDD, 0xF0)    # #D3DDF0
DAY_BRIDGE_STROKE_ABGR = rgba_to_abgr(0xAD, 0xBD, 0xD8)  # #ADBDD8
DARK_BRIDGE_FILL_ABGR = rgba_to_abgr(0x22, 0x28, 0x32)   # #222832
DARK_BRIDGE_STROKE_ABGR = rgba_to_abgr(0x2E, 0x36, 0x44) # #2E3644

DARK_BRIDGE_POLY_FIDS = {61203, 504185, 504186, 504187, 504188}
DARK_BRIGHT_FACILITY_LINE_FIDS = {
    61209,
    501759,
    501907,
    501911,
    501912,
    501913,
    501914,
    503711,
}
DARK_FACILITY_LINE_C2_ABGR = rgba_to_abgr(0x2A, 0x33, 0x42)  # #2A3342
DARK_FACILITY_LINE_C3_ABGR = rgba_to_abgr(0x1E, 0x25, 0x30)  # #1E2530

# Exact road-label feature IDs extracted from light style's #4E5866 road label rules
# (excludes administrative labels, water labels, train/airport/scenic anchors).
ROAD_LABEL_FIDS = {
    30, 31, 510, 514, 2396, 2399, 2400, 2401, 60020, 60283, 60284,
    60739, 60741, 60744, 60749, 60751, 60764, 60766, 60769, 60771, 60774,
    60776, 60779, 60781, 60784, 60799, 60800, 60801, 60802, 60804, 60806,
    60814, 60815, 60816, 60819, 60820, 60821, 60822, 60834, 60835, 60836,
    60837, 60844, 60845, 60846, 60847, 60849, 60850, 60851, 60852,
    71016, 71020, 71060, 71063, 71064, 71065, 71072, 500147, 503232,
}


def read_varint(buf: bytes, i: int) -> Tuple[int, int]:
    shift = 0
    val = 0
    while i < len(buf):
        b = buf[i]
        i += 1
        val |= (b & 0x7F) << shift
        if not (b & 0x80):
            return val, i
        shift += 7
    raise ValueError("Truncated varint")


def encode_varint(val: int) -> bytes:
    if val < 0:
        raise ValueError(f"Negative varint unsupported: {val}")
    out = bytearray()
    while True:
        b = val & 0x7F
        val >>= 7
        if val:
            out.append(b | 0x80)
        else:
            out.append(b)
            break
    return bytes(out)


def parse_fields(buf: bytes) -> List[Tuple[int, int, object]]:
    i = 0
    n = len(buf)
    fields: List[Tuple[int, int, object]] = []
    while i < n:
        tag, i = read_varint(buf, i)
        fnum = tag >> 3
        wtype = tag & 7
        if wtype == 0:
            v, i = read_varint(buf, i)
            fields.append((fnum, 0, v))
        elif wtype == 1:
            v = buf[i : i + 8]
            i += 8
            fields.append((fnum, 1, v))
        elif wtype == 2:
            ln, i = read_varint(buf, i)
            v = buf[i : i + ln]
            i += ln
            fields.append((fnum, 2, v))
        elif wtype == 5:
            v = buf[i : i + 4]
            i += 4
            fields.append((fnum, 5, v))
        else:
            raise ValueError(f"Unsupported protobuf wire type {wtype} for field {fnum}")
    return fields


def encode_fields(fields: List[Tuple[int, int, object]]) -> bytes:
    parts: List[bytes] = []
    for fnum, wtype, val in fields:
        parts.append(encode_varint((fnum << 3) | wtype))
        if wtype == 0:
            parts.append(encode_varint(int(val)))
        elif wtype in (1, 5):
            parts.append(val)  # type: ignore[arg-type]
        elif wtype == 2:
            b = val  # type: ignore[assignment]
            parts.append(encode_varint(len(b)))
            parts.append(b)
        else:
            raise ValueError(f"Unsupported wire type {wtype}")
    return b"".join(parts)


def map_road_font_size(size: int) -> int:
    """Scale oversized road labels (>=22) into 18..21 (~0.78x) idempotently."""
    if size <= 21:
        return size
    if size <= 23:
        return 18
    if size == 24:
        return 19
    if size <= 26:
        return 20
    return 21


def collect_sids_for_fids(levels: List[bytes], target_fids: Set[int]) -> Set[int]:
    sids: Set[int] = set()
    for lb in levels:
        for fn, wt, val in parse_fields(lb):
            if fn == 1 and wt == 2:
                ef = {f: v for f, w, v in parse_fields(val) if w == 0}  # type: ignore[arg-type]
                if ef.get(1) in target_fids and 2 in ef:
                    sids.add(int(ef[2]))
    return sids


def patch_sty(path: str, is_dark: bool) -> Dict[str, int]:
    raw = open(path, "rb").read()
    top_fields = parse_fields(raw)
    levels = [val for fn, wt, val in top_fields if fn == 2 and wt == 2]

    road_text_sids = collect_sids_for_fids(levels, ROAD_LABEL_FIDS)  # type: ignore[arg-type]
    bridge_poly_sids = collect_sids_for_fids(levels, DARK_BRIDGE_POLY_FIDS) if is_dark else set()  # type: ignore[arg-type]
    facility_line_sids = collect_sids_for_fids(levels, DARK_BRIGHT_FACILITY_LINE_FIDS) if is_dark else set()  # type: ignore[arg-type]

    water_abgr = DARK_WATER_ABGR if is_dark else LIGHT_WATER_ABGR
    road_text_abgr = DARK_ROAD_TEXT_ABGR if is_dark else LIGHT_ROAD_TEXT_ABGR

    stats = {
        "water_f7_stripped": 0,
        "water_template_recolored": 0,
        "road_texts_resized": 0,
        "dark_bridge_polys_toned": 0,
        "dark_facility_lines_toned": 0,
    }

    new_top: List[Tuple[int, int, object]] = []
    for fn, wt, val in top_fields:
        if fn != 3 or wt != 2:
            new_top.append((fn, wt, val))
            continue

        pool_fields = parse_fields(val)  # type: ignore[arg-type]
        new_pool: List[Tuple[int, int, object]] = []

        for pfn, pwt, pval in pool_fields:
            if pwt != 2:
                new_pool.append((pfn, pwt, pval))
                continue

            if pfn == 5:
                # Polygon style: strip legacy water1/2/3 field 7; tone dark bridge polygons.
                sub = parse_fields(pval)  # type: ignore[arg-type]
                sub_map = {sf: sv for sf, sw, sv in sub}
                sid = int(sub_map.get(1, -1))
                f7 = sub_map.get(7)
                is_water_f7 = isinstance(f7, (bytes, bytearray)) and b"water" in f7
                is_dark_bridge = is_dark and (
                    sid in bridge_poly_sids
                    or sub_map.get(2) == DAY_BRIDGE_FILL_ABGR
                    or sub_map.get(3) == DAY_BRIDGE_STROKE_ABGR
                )

                if is_water_f7 or is_dark_bridge:
                    updated: List[Tuple[int, int, object]] = []
                    recolored_water = False
                    toned_bridge = False
                    for sf, sw, sv in sub:
                        if is_water_f7 and sf == 7:
                            stats["water_f7_stripped"] += 1
                            continue
                        if is_water_f7 and sf in (2, 3) and sw == 0 and sv == TEMPLATE_BLUE_WATER_ABGR:
                            updated.append((sf, sw, water_abgr))
                            recolored_water = True
                            continue
                        if is_dark_bridge and sf == 2 and sw == 0 and sv != DARK_BRIDGE_FILL_ABGR:
                            updated.append((sf, sw, DARK_BRIDGE_FILL_ABGR))
                            toned_bridge = True
                            continue
                        if is_dark_bridge and sf == 3 and sw == 0 and sv != DARK_BRIDGE_STROKE_ABGR:
                            updated.append((sf, sw, DARK_BRIDGE_STROKE_ABGR))
                            toned_bridge = True
                            continue
                        updated.append((sf, sw, sv))
                    if recolored_water:
                        stats["water_template_recolored"] += 1
                    if toned_bridge:
                        stats["dark_bridge_polys_toned"] += 1
                    new_pool.append((pfn, pwt, encode_fields(updated)))
                else:
                    new_pool.append((pfn, pwt, pval))

            elif pfn == 2:
                # Text style: shrink road labels only.
                sub = parse_fields(pval)  # type: ignore[arg-type]
                sub_map = {sf: sv for sf, sw, sv in sub}
                sid = int(sub_map.get(1, -1))
                if sid in road_text_sids and sub_map.get(2) == road_text_abgr:
                    old_fs = int(sub_map.get(5, 0))
                    new_fs = map_road_font_size(old_fs)
                    if new_fs != old_fs:
                        updated = [
                            (sf, sw, new_fs if (sf == 5 and sw == 0) else sv)
                            for sf, sw, sv in sub
                        ]
                        stats["road_texts_resized"] += 1
                        new_pool.append((pfn, pwt, encode_fields(updated)))
                        continue
                new_pool.append((pfn, pwt, pval))

            elif pfn == 4 and is_dark:
                # Line style (dark mode only): tone down bright leftover daytime facility lines.
                sub = parse_fields(pval)  # type: ignore[arg-type]
                sub_map = {sf: sv for sf, sw, sv in sub}
                sid = int(sub_map.get(1, -1))
                if sid in facility_line_sids or sub_map.get(2) == DAY_BRIDGE_STROKE_ABGR:
                    updated = []
                    changed = False
                    for sf, sw, sv in sub:
                        if sf == 2 and sw == 0 and int(sv) != 0 and sv != DARK_FACILITY_LINE_C2_ABGR:
                            updated.append((sf, sw, DARK_FACILITY_LINE_C2_ABGR))
                            changed = True
                        elif sf == 3 and sw == 0 and int(sv) != 0 and sv != DARK_FACILITY_LINE_C3_ABGR:
                            updated.append((sf, sw, DARK_FACILITY_LINE_C3_ABGR))
                            changed = True
                        else:
                            updated.append((sf, sw, sv))
                    if changed:
                        stats["dark_facility_lines_toned"] += 1
                        new_pool.append((pfn, pwt, encode_fields(updated)))
                    else:
                        new_pool.append((pfn, pwt, pval))
                else:
                    new_pool.append((pfn, pwt, pval))

            else:
                new_pool.append((pfn, pwt, pval))

        new_top.append((fn, wt, encode_fields(new_pool)))

    out_bytes = encode_fields(new_top)
    with open(path, "wb") as f:
        f.write(out_bytes)

    # Verify structural round-trip integrity immediately after writing.
    verify_top = parse_fields(out_bytes)
    assert len([1 for fn, wt, _ in verify_top if fn == 2 and wt == 2]) == len(levels)
    assert b"MapRes/water1" not in out_bytes
    assert b"MapRes/water2" not in out_bytes
    assert b"MapRes/water3" not in out_bytes
    return stats


def main() -> int:
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    assets_dir = os.path.join(repo_root, "app", "src", "main", "assets")
    targets = [
        (os.path.join(assets_dir, "vela_map_light.sty"), False),
        (os.path.join(assets_dir, "vela_map_dark.sty"), True),
    ]
    for path, is_dark in targets:
        before = os.path.getsize(path)
        stats = patch_sty(path, is_dark=is_dark)
        after = os.path.getsize(path)
        print(f"Patched {os.path.basename(path)}: {before} -> {after} bytes | {stats}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
