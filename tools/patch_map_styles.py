#!/usr/bin/env python3
"""Lossless Protobuf patcher for Baidu Map Android offline `.sty` files.

Fixes five Baidu Custom Map Editor export incompatibilities with Baidu Map-Navi SDK 9.0.2:
1. High-zoom black water: strips legacy `field 7` (`MapRes/water1/2/3`) from water polygon
   styles (and harmonizes residual template blue water fills), matching SDK 9.0.2's solid-fill
   `mode_1/map.sty` behavior across all zoom levels.
2. Oversized road labels: scales down road-name text `fontSize` (field 5) from 23..36 to
   18..21 (aligned between light and dark styles) without touching administrative division or
   anchor POI labels.
3. Dark-mode bright residual features: tones down daytime `#D3DDF0/#ADBDD8/#AFC0DB` bridge/passage
   polygons and bright daytime facility lines left over in `vela_map_dark.sty`.
4. Missing mid-zoom road/passage definitions (`lvl_idx` 12..15, i.e. z14..z17): backfills
   `60529`, `60564–60566`, `60891`, `61726–61734`, `71553` (and `501723` at `lvl_idx` 17)
   in sorted `fid` order so SDK 9.0.2 never falls back to raw `mode_1`/`mode_21` colors
   (`#CCD5E6` / `#415168`) or retains stale dark colors across light/dark toggles.
5. High-zoom bright road median & island greenery (`z >= 18/19/20`): harmonizes unexposed
   `#A2DBBE`/`#A8EDC1`/`#B9F3CC`/`#8CDFAE`/`#70D99F` road dividers and triangular islands
   (`501723` extruded 3D medians + `501778`/`501785`/`61848–61949`/`502438`/`503675–503676`/
   `501716`) into low-saturation minimalist sage (`#DCE6DD` light / `#1F2A24` dark).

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

DARK_BRIDGE_POLY_FIDS = {
    61203,
    504181,
    504182,
    504183,
    504184,
    504185,
    504186,
    504187,
    504188,
}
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

# High-zoom fine-road median / triangular island greenery (Option A: minimalist muted sage,
# slightly deeper than park #E5EDE6 in light mode and slightly brighter than park #1A231E in dark).
LIGHT_ROAD_GREEN_ABGR = rgba_to_abgr(0xDC, 0xE6, 0xDD)      # #DCE6DD
LIGHT_MEDIAN_CURB_ABGR = rgba_to_abgr(0xDC, 0xE1, 0xE8)     # #DCE1E8
DARK_ROAD_GREEN_ABGR = rgba_to_abgr(0x1F, 0x2A, 0x24)       # #1F2A24
DARK_MEDIAN_CURB_ABGR = rgba_to_abgr(0x2C, 0x32, 0x3E)      # #2C323E

HIGH_ZOOM_MEDIAN_3D_FIDS = {501723}
HIGH_ZOOM_ROAD_GREEN_POLY_FIDS = {
    61848,
    61879,
    61943,
    61944,
    61945,
    61946,
    61947,
    61948,
    61949,
    501778,
    501785,
    502438,
    503675,
    503676,
}
HIGH_ZOOM_ROAD_GREEN_LINE_FIDS = {501716}

# Backfill rules for SDK 9.0.2 mid-zoom road/passage lines (and z19 3D road medians) missing
# from the older Custom Map Editor template:
# target_fid -> (missing_0based_lvl_indices, source_fid, source_0based_lvl_index)
# Note: 71553 borrows 61733's clean non-textured road style at z14..17 to avoid `jieti_xiao`
# bitmap artifacts at mid-zooms while staying consistent with our light/dark road palette.
LEVEL_BACKFILL_SPECS: Dict[int, Tuple[Tuple[int, ...], int, int]] = {
    60529: ((14,), 60529, 15),
    60564: ((12,), 60564, 13),
    60565: ((12,), 60565, 13),
    60566: ((12,), 60566, 13),
    60891: ((12,), 60891, 13),
    61726: ((12,), 61726, 13),
    61727: ((12, 13), 61727, 14),
    61728: ((12, 13, 14), 61728, 15),
    61729: ((12, 13), 61729, 14),
    61730: ((12, 13, 14), 61730, 15),
    61731: ((12, 13, 14, 15), 61731, 16),
    61732: ((12, 13, 14), 61732, 15),
    61733: ((12, 13, 14, 15), 61733, 16),
    61734: ((12, 13, 14, 15), 61734, 16),
    71553: ((12, 13, 14, 15), 61733, 16),
    501723: ((17,), 501723, 18),
}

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


def backfill_missing_levels(
    levels: List[bytes],
) -> Tuple[List[bytes], int]:
    """Insert missing SDK 9.0.2 mid/high-zoom `(fid, sid)` entries in sorted `fid` order."""
    parsed_levels: List[List[Tuple[int, int, object]]] = [parse_fields(lb) for lb in levels]
    level_fid_maps: List[Dict[int, int]] = []
    for lf in parsed_levels:
        fmap: Dict[int, int] = {}
        for fn, wt, val in lf:
            if fn == 1 and wt == 2:
                ef = {f: v for f, w, v in parse_fields(val) if w == 0}  # type: ignore[arg-type]
                if 1 in ef and 2 in ef:
                    fmap[int(ef[1])] = int(ef[2])
        level_fid_maps.append(fmap)

    additions_by_level: Dict[int, List[Tuple[int, int]]] = {}
    for target_fid, (target_lvl_indices, src_fid, src_lvl_idx) in LEVEL_BACKFILL_SPECS.items():
        if src_lvl_idx >= len(level_fid_maps):
            continue
        src_sid = level_fid_maps[src_lvl_idx].get(src_fid)
        if src_sid is None:
            raise ValueError(f"Backfill source missing: fid={src_fid} at lvl_idx={src_lvl_idx}")
        for lvl_idx in target_lvl_indices:
            if lvl_idx < len(level_fid_maps) and target_fid not in level_fid_maps[lvl_idx]:
                additions_by_level.setdefault(lvl_idx, []).append((target_fid, src_sid))

    added_count = 0
    out_levels: List[bytes] = []
    for lvl_idx, lf in enumerate(parsed_levels):
        additions = additions_by_level.get(lvl_idx)
        if not additions:
            out_levels.append(levels[lvl_idx])
            continue

        non_entry_fields: List[Tuple[int, int, object]] = []
        entries: List[Tuple[int, bytes]] = []
        for fn, wt, val in lf:
            if fn == 1 and wt == 2:
                ef = {f: v for f, w, v in parse_fields(val) if w == 0}  # type: ignore[arg-type]
                entries.append((int(ef[1]), val))  # type: ignore[arg-type]
            else:
                non_entry_fields.append((fn, wt, val))

        for fid, sid in additions:
            entry_bytes = encode_fields([(1, 0, fid), (2, 0, sid)])
            entries.append((fid, entry_bytes))
            added_count += 1

        entries.sort(key=lambda item: item[0])
        rebuilt: List[Tuple[int, int, object]] = [(1, 2, eb) for _, eb in entries]
        rebuilt.extend(non_entry_fields)
        out_levels.append(encode_fields(rebuilt))

    return out_levels, added_count


def patch_sty(path: str, is_dark: bool) -> Dict[str, int]:
    raw = open(path, "rb").read()
    top_fields = parse_fields(raw)
    raw_levels = [val for fn, wt, val in top_fields if fn == 2 and wt == 2]
    levels, backfilled_entries = backfill_missing_levels(raw_levels)  # type: ignore[arg-type]

    road_text_sids = collect_sids_for_fids(levels, ROAD_LABEL_FIDS)
    bridge_poly_sids = collect_sids_for_fids(levels, DARK_BRIDGE_POLY_FIDS) if is_dark else set()
    facility_line_sids = collect_sids_for_fids(levels, DARK_BRIGHT_FACILITY_LINE_FIDS) if is_dark else set()
    median_3d_sids = collect_sids_for_fids(levels, HIGH_ZOOM_MEDIAN_3D_FIDS)
    road_green_poly_sids = collect_sids_for_fids(levels, HIGH_ZOOM_ROAD_GREEN_POLY_FIDS)
    road_green_line_sids = collect_sids_for_fids(levels, HIGH_ZOOM_ROAD_GREEN_LINE_FIDS)

    water_abgr = DARK_WATER_ABGR if is_dark else LIGHT_WATER_ABGR
    road_text_abgr = DARK_ROAD_TEXT_ABGR if is_dark else LIGHT_ROAD_TEXT_ABGR
    road_green_abgr = DARK_ROAD_GREEN_ABGR if is_dark else LIGHT_ROAD_GREEN_ABGR
    median_curb_abgr = DARK_MEDIAN_CURB_ABGR if is_dark else LIGHT_MEDIAN_CURB_ABGR

    stats = {
        "water_f7_stripped": 0,
        "water_template_recolored": 0,
        "road_texts_resized": 0,
        "dark_bridge_polys_toned": 0,
        "dark_facility_lines_toned": 0,
        "level_entries_backfilled": backfilled_entries,
        "road_green_polys_toned": 0,
        "road_green_3d_toned": 0,
        "road_green_lines_toned": 0,
    }

    new_top: List[Tuple[int, int, object]] = []
    lvl_cursor = 0
    for fn, wt, val in top_fields:
        if fn == 2 and wt == 2:
            new_top.append((fn, wt, levels[lvl_cursor]))
            lvl_cursor += 1
            continue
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
                # Polygon style: strip legacy water1/2/3 field 7; tone dark bridge polygons
                # and high-zoom road island/divider greenery polygons.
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
                is_road_green = sid in road_green_poly_sids

                if is_water_f7 or is_dark_bridge or is_road_green:
                    updated: List[Tuple[int, int, object]] = []
                    recolored_water = False
                    toned_bridge = False
                    toned_green = False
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
                        if is_road_green and sf in (2, 3) and sw == 0 and sv != road_green_abgr:
                            updated.append((sf, sw, road_green_abgr))
                            toned_green = True
                            continue
                        updated.append((sf, sw, sv))
                    if recolored_water:
                        stats["water_template_recolored"] += 1
                    if toned_bridge:
                        stats["dark_bridge_polys_toned"] += 1
                    if toned_green:
                        stats["road_green_polys_toned"] += 1
                    new_pool.append((pfn, pwt, encode_fields(updated)))
                else:
                    new_pool.append((pfn, pwt, pval))

            elif pfn == 6:
                # 3D extruded style: harmonize high-zoom road median dividers (fid 501723).
                sub = parse_fields(pval)  # type: ignore[arg-type]
                sub_map = {sf: sv for sf, sw, sv in sub}
                sid = int(sub_map.get(1, -1))
                if sid in median_3d_sids:
                    updated = []
                    changed = False
                    for sf, sw, sv in sub:
                        if sf == 7 and sw == 0 and sv != road_green_abgr:
                            updated.append((sf, sw, road_green_abgr))
                            changed = True
                        elif sf in (6, 8) and sw == 0 and sv != median_curb_abgr:
                            updated.append((sf, sw, median_curb_abgr))
                            changed = True
                        else:
                            updated.append((sf, sw, sv))
                    if changed:
                        stats["road_green_3d_toned"] += 1
                        new_pool.append((pfn, pwt, encode_fields(updated)))
                    else:
                        new_pool.append((pfn, pwt, pval))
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

            elif pfn == 4:
                # Line style: tone down bright daytime facility lines (dark only) and
                # high-zoom bright green divider lines (both light and dark).
                sub = parse_fields(pval)  # type: ignore[arg-type]
                sub_map = {sf: sv for sf, sw, sv in sub}
                sid = int(sub_map.get(1, -1))
                is_dark_facility = is_dark and (
                    sid in facility_line_sids or sub_map.get(2) == DAY_BRIDGE_STROKE_ABGR
                )
                is_green_line = sid in road_green_line_sids
                if is_dark_facility or is_green_line:
                    updated = []
                    changed_facility = False
                    changed_green = False
                    for sf, sw, sv in sub:
                        if is_dark_facility and sf == 2 and sw == 0 and int(sv) != 0 and sv != DARK_FACILITY_LINE_C2_ABGR:
                            updated.append((sf, sw, DARK_FACILITY_LINE_C2_ABGR))
                            changed_facility = True
                        elif is_dark_facility and sf == 3 and sw == 0 and int(sv) != 0 and sv != DARK_FACILITY_LINE_C3_ABGR:
                            updated.append((sf, sw, DARK_FACILITY_LINE_C3_ABGR))
                            changed_facility = True
                        elif is_green_line and sf in (2, 3) and sw == 0 and sv != road_green_abgr:
                            updated.append((sf, sw, road_green_abgr))
                            changed_green = True
                        else:
                            updated.append((sf, sw, sv))
                    if changed_facility:
                        stats["dark_facility_lines_toned"] += 1
                    if changed_green:
                        stats["road_green_lines_toned"] += 1
                    if changed_facility or changed_green:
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

    # Verify structural round-trip integrity & sorted fid invariant immediately after writing.
    verify_top = parse_fields(out_bytes)
    verify_levels = [val for fn, wt, val in verify_top if fn == 2 and wt == 2]
    assert len(verify_levels) == len(levels)
    for lb in verify_levels:
        fids = [
            int(dict((f, v) for f, w, v in parse_fields(val) if w == 0)[1])  # type: ignore[arg-type]
            for fn, wt, val in parse_fields(lb)  # type: ignore[arg-type]
            if fn == 1 and wt == 2
        ]
        assert fids == sorted(fids), "Level fid entries must remain strictly sorted"
        assert len(fids) == len(set(fids)), "Duplicate fid entries detected in level"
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
