"""Generate the Structurize pack shipped inside the Voyager jar.

resources/blueprints/voyager/voyager/pack.json
resources/blueprints/voyager/voyager/voyager.png        (pack icon)
resources/blueprints/voyager/voyager/expedition/launchpad1-5.blueprint
resources/blueprints/voyager/voyager/expedition/endgate1-5.blueprint
resources/blueprints/voyager/voyager/expedition/wizardtower1-5.blueprint

A blueprint whose decoded content is unchanged is left alone on disk (gzip stamps every file with
the time it was written, so rewriting would change the bytes of every blueprint on every run).
"""
import gzip
import json
import math
import os
import shutil
import sys

import designs
import paths
import voxel
from floatcheck import attachment, floating
from walkcheck import reachable, solid, standable

PACK_NAME = "Voyager"
PACK_DIR = paths.res("blueprints", "voyager", "voyager")
FOLDER = "expedition"
BUILDING_TYPE = "voyager:voyager"
BE_TYPE = "voyager:colonybuilding"
LOOKS = (designs.launchpad, designs.endgate, designs.wizardtower)
OPEN_SKY = 12          # free blocks straight above the star circle's departure cell
# One footprint for every level and every look (fixed since the first ten designs, and the five
# Wizard's Tower levels are drawn inside it, anchors aligned; colonies have built it): the
# build tool outline never changes between upgrades and the builder clears the whole area
# from level 1. Levels 1-4 are shifted so their hut block sits exactly where level 5's does.
BOX = ((-15, 0, -16), (14, 43, 11))
GROUND = "structurize:blocksolidsubstitution"     # "a solid block of this terrain" (fills, costs materials)
KEEP = "structurize:blocksubstitution"            # "leave whatever is there" (no work, no materials)


def aligned(fn, level):
    """Level `level` of a look, moved so its anchor coincides with level 5's anchor."""
    s = fn(level)
    a5 = fn(5).anchor
    dx, dy, dz = a5[0] - s.anchor[0], 0, a5[2] - s.anchor[2]
    return s.translated(dx, dy, dz) if (dx or dz) else s


def pad_ground(s):
    """Around the design, inside the shared footprint: everything from the pad's surface level up
    is air (the builder clears trees and hills so the outline is always free), the ground itself is
    left alone (no landscaping: no filling of dips, no hauling of dirt - that is what made the
    first survival builds crawl). The design's own foundation layer is part of the design."""
    (bx0, by0, bz0), (bx1, by1, bz1) = BOX
    for x in range(bx0, bx1 + 1):
        for z in range(bz0, bz1 + 1):
            if (x, 0, z) not in s.blocks:
                s.set(x, 0, z, KEEP)


MC_ASSETS = paths.lib(os.environ.get("MC_ASSETS_JAR", "mc-extra.jar"))   # client assets jar (blockstates)
KNOWN_MOD_BLOCKS = {"structurize:blocksolidsubstitution", "structurize:blocksubstitution", "voyager:blockhutvoyager", "minecolonies:blockminecoloniesrack"}


def vanilla_blocks():
    """Every block id that has a blockstate file in the client assets - a block that is not in
    here (polished_andesite_wall, say) silently becomes air when Structurize loads the blueprint."""
    import re
    import zipfile
    ids = set()
    with zipfile.ZipFile(MC_ASSETS) as jar:
        for name in jar.namelist():
            m = re.match(r"assets/minecraft/blockstates/([a-z0-9_]+)\.json$", name)
            if m:
                ids.add("minecraft:" + m.group(1))
    return ids


def unknown_blocks(s, known):
    return sorted({voxel.parse_state(b)[0] for b in s.blocks.values() if b is not None
                   and voxel.parse_state(b)[0] not in known and voxel.parse_state(b)[0] not in KNOWN_MOD_BLOCKS})


def walkable_departure(s):
    """MineColonies sends the Voyager to a walkable cell right next to the departure block (same
    height, not the block itself) - so one must exist, and the hut must be reachable from it."""
    deps = [p for p, tags in s.tags.items() if "departure" in tags]
    if len(deps) != 1:
        return False, f"{len(deps)} departure tags"
    x, y, z = deps[0]
    stands = [(x + dx, y, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)) if standable(s, x + dx, y, z + dz)]
    if not stands:
        return False, f"no walkable cell next to the departure point {deps[0]}"
    for stand in stands:
        ok, _ = reachable(s, stand, s.anchor)
        if ok:
            return True, f"departure {deps[0]} reachable via {stand}"
    return False, f"hut {s.anchor} not reachable from the departure point {deps[0]}"


def outside_box(s):
    """Blocks of a (level-5-aligned) design that lie outside the shared footprint BOX."""
    (x0, y0, z0), (x1, y1, z1) = BOX
    return sorted(p for p in s.blocks if not (x0 <= p[0] <= x1 and y0 <= p[1] <= y1 and z0 <= p[2] <= z1))


CANDLES = {"minecraft:candle"} | {f"minecraft:{c}_candle" for c in (
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan",
    "purple", "blue", "brown", "green", "red", "black")}
FULL_WORDS = ("_stairs", "_slab", "_wall", "_fence", "_pane", "candle", "ladder", "lantern", "rack", "_door",
              "trapdoor", "end_rod", "chain", "lectern", "enchanting", "cauldron", "brewing", "amethyst_cluster")


def wizard_tags(s):
    """The Wizard's Tower's contract with the code: one departure cell (air) with the circle's
    floor block right under it and open sky above it, at least four candles round the circle - each
    a vanilla candle written unlit, standing on a solid block - and no Launchpad or End Gate tags.
    Returns a list of problems (empty when the contract holds)."""
    bad = []
    tagged = lambda name: [p for p, tags in s.tags.items() if name in tags]
    deps, circles, candles = tagged("departure"), tagged("circle"), tagged("candle")
    if len(deps) != 1:
        bad.append(f"{len(deps)} departure tags")
    if len(circles) != 1:
        bad.append(f"{len(circles)} circle tags")
    if len(deps) == 1 and len(circles) == 1:
        (x, y, z), c = deps[0], circles[0]
        if c != (x, y - 1, z) or c not in s.blocks:
            bad.append(f"circle {c} is not the floor block under the departure cell {deps[0]}")
        if deps[0] in s.blocks:
            bad.append(f"departure cell {deps[0]} is not air")
        roof = [(x, y + k, z) for k in range(1, OPEN_SKY + 1) if (x, y + k, z) in s.blocks]
        if roof:
            bad.append(f"the sky above the departure cell is not open: {roof[:3]}")
    if len(candles) < 4:
        bad.append(f"only {len(candles)} candle tags")
    for (x, y, z) in candles:
        b = s.blocks.get((x, y, z))
        name, props = voxel.parse_state(b) if b else (None, {})
        if (name not in CANDLES or props.get("lit") != "false" or props.get("waterlogged") != "false"
                or props.get("candles") not in ("1", "2", "3", "4")):
            bad.append(f"candle tag at {(x, y, z)} is not an unlit candle: {b}")
            continue
        below = s.blocks.get((x, y - 1, z))
        if below is None or not solid(s, x, y - 1, z) or any(w in voxel.parse_state(below)[0] for w in FULL_WORDS):
            bad.append(f"candle at {(x, y, z)} does not stand on a solid block: {below}")
    for name in ("gate", "portal", "rocket"):
        if tagged(name):
            bad.append(f"{len(tagged(name))} {name} tags")
    return bad


# What a colony can afford for the Wizard's Tower: blocks per level with the foundation (the plan's
# limits for levels 1 and 5), no rare blocks, gold blocks at most a handful.
WIZARD_BLOCKS = {1: 1800, 5: 4700}
RARE_WORDS = ("gilded_blackstone", "froglight", "sponge", "beacon", "netherite", "diamond_block", "emerald_block")
GOLD_BLOCKS = 4


def wizard_materials(s, level):
    """Problems with what a level of the Wizard's Tower costs (empty when a colony can afford it)."""
    bad = []
    names = [voxel.parse_state(b)[0] for b in s.blocks.values() if b != KEEP]
    if level in WIZARD_BLOCKS and len(names) > WIZARD_BLOCKS[level]:
        bad.append(f"{len(names)} blocks, more than the {WIZARD_BLOCKS[level]} a colony is asked for at level {level}")
    rare = sorted({n for n in names if any(w in n for w in RARE_WORDS)})
    if rare:
        bad.append(f"rare blocks {rare}")
    gold = names.count("minecraft:gold_block")
    if gold > GOLD_BLOCKS:
        bad.append(f"{gold} gold blocks (at most {GOLD_BLOCKS})")
    return bad


def wizard_circle(s, level):
    """Problems with how the star circle of a Wizard's Tower level reads from above (empty when it
    is a compass rose): a lapis star of eight points round the pole star, its four long points
    longer than its four short ones; one closed thin ring of brass round the star; and every star
    of the level's map set in the floor."""
    bad = []
    (cx, cy, cz), = [q for q, tags in s.tags.items() if "circle" in tags]

    def name(x, z):
        b = s.blocks.get((x, cy, z))
        return voxel.parse_state(b)[0] if b else None
    lapis, brass = "minecraft:lapis_block", "minecraft:waxed_cut_copper"

    def run(dx, dz):
        t = 0
        while name(cx + dx * (t + 1), cz + dz * (t + 1)) == lapis:
            t += 1
        return t
    long_ = [run(dx, dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))]
    short = [run(dx, dz) for dx, dz in ((1, 1), (1, -1), (-1, 1), (-1, -1))]
    if min(long_ + short) < 1 or min(long_) <= max(short):
        bad.append(f"the compass star has not eight lapis points, four long and four short "
                   f"(long {long_}, short {short})")
    cells = {(x, z) for (x, y, z) in s.blocks if y == cy and abs(x - cx) <= 9 and abs(z - cz) <= 9}
    ring = {c for c in cells if name(*c) == brass}
    # the long points cross the ring, so where they touch it (away from the pole) they count as
    # part of the line
    wall = ring | {c for c in cells if name(*c) == lapis and math.hypot(c[0] - cx, c[1] - cz) >= 2.0
                   and any((c[0] + i, c[1] + j) in ring for i in (-1, 0, 1) for j in (-1, 0, 1))}
    # one piece: every brass block is joined to the others (no scattered tiles)
    seen, todo = set(), [next(iter(ring))] if ring else []
    while todo:
        x, z = todo.pop()
        if (x, z) in seen:
            continue
        seen.add((x, z))
        todo += [(x + i, z + j) for i in (-1, 0, 1) for j in (-1, 0, 1) if (x + i, z + j) in wall]
    if not ring or not ring <= seen:
        bad.append(f"the brass is not one connected line ({len(ring)} blocks, {len(seen & ring)} of them joined)")
    reach = [math.hypot(x - cx, z - cz) for x, z in ring] or [0.0]
    if max(reach) - min(reach) > 1.0 or min(reach) < 2.0:
        bad.append(f"the brass is not a ring round the star (from {min(reach):.1f} to {max(reach):.1f} blocks out)")
    # closed round the star: walking out from the pole on the floor one never gets past the ring
    far = max((math.hypot(x - cx, z - cz) for x, z in ring), default=0.0) + 1.0
    seen, todo = set(), [(cx, cz)]
    while todo:
        x, z = todo.pop()
        if (x, z) in seen or (x, z) in wall:
            continue
        seen.add((x, z))
        if math.hypot(x - cx, z - cz) > far:
            bad.append("the brass ring is open: the floor runs from the pole out past it")
            break
        todo += [(x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)]
    want = sum(1 for _, lv, _ in designs.WT_STARS if lv <= level)
    got = sum(1 for c in cells if name(*c) == "minecraft:glowstone")
    if got != want:
        bad.append(f"{got} glowing stars in the floor, the map of level {level} has {want}")
    return bad


def write_if_changed(s, path, file_name):
    """Write the blueprint, but keep the file on disk when its decoded content is the same."""
    tmp = paths.out(file_name + ".new")             # scratch, outside the pack
    s.to_blueprint(tmp, file_name, PACK_NAME, f"{FOLDER}/{file_name}", BUILDING_TYPE,
                   required_mods=("structurize", "minecolonies", "voyager"), be_type=BE_TYPE, box=BOX)
    with gzip.open(tmp) as f:
        new = f.read()
    old = None
    if os.path.exists(path):
        with gzip.open(path) as f:
            old = f.read()
    if old == new:
        os.remove(tmp)
        return False
    shutil.move(tmp, path)
    return True


def main():
    os.makedirs(os.path.join(PACK_DIR, FOLDER), exist_ok=True)
    with open(os.path.join(PACK_DIR, "pack.json"), "w", newline="\n") as f:
        json.dump({
            "icon": "voyager.png",
            "name": PACK_NAME,
            "authors": ["Lovkar", "Claude"],
            "desc": "Buildings for the Voyager professions. The Departure Point comes as a Launchpad with a "
                    "rocket, as an End Gate or as a Wizard's Tower with a star circle; the Observatory comes as a Copper Dome, a Stargazer's Keep, "
                    "a Sand Court, a Skyward Station or an Aperture Array. Each is the same building - pick the look you "
                    "like. Works with every colony style.",
            "mods": ["structurize", "minecolonies", "voyager"],
            "version": "1",
            "pack-format": "1",
        }, f, indent=2)
    ok = True
    known = vanilla_blocks()
    for lv in range(1, 6):
        for fn in LOOKS:
            s = aligned(fn, lv)
            out = outside_box(s)
            if out:
                print("!! blocks outside the footprint BOX on", s.name, out[:5])
                ok = False
                continue                            # a blueprint cannot hold them: nothing to write
            missing = unknown_blocks(s, known)
            if missing:
                print("!! blocks that do not exist in this Minecraft on", s.name, missing)
                ok = False
            if fn in (designs.launchpad, designs.wizardtower) and floating(s):
                print("!! floating blocks on", s.name)
                ok = False
            if attachment(s):
                print("!! unattached blocks on", s.name, attachment(s)[:3])
                ok = False
            if fn is designs.launchpad:
                # the pad must stand on its own while the rocket is away
                grounded = designs.launchpad(lv)
                for pos in [q for q, tags in grounded.tags.items() if "rocket" in tags]:
                    grounded.blocks.pop(pos, None)
                loose = floating(grounded)
                if loose:
                    print("!! floats once the rocket is gone on", s.name, loose[:5])
                    ok = False
                overlap = [q for q, tags in s.tags.items() if "rocket" in tags and q in s.blocks
                           and voxel.parse_state(s.blocks[q])[0] in ("minecraft:iron_bars", "minecraft:ladder", "minecraft:chain")]
                if overlap:
                    print("!! rocket overlaps other structures on", s.name, overlap[:5])
                    ok = False
            if fn is designs.wizardtower:
                for problem in wizard_tags(s):
                    print("!! tags:", s.name, problem)
                    ok = False
                for problem in wizard_materials(s, lv):
                    print("!! materials:", s.name, problem)
                    ok = False
                for problem in wizard_circle(s, lv):
                    print("!! star circle:", s.name, problem)
                    ok = False
            pad_ground(s)
            walk_ok, why = walkable_departure(s)
            if not walk_ok:
                print("!! walk:", s.name, why)
                ok = False
            rocket = sum(1 for tags in s.tags.values() if "rocket" in tags)
            file_name = f"{s.name}.blueprint"
            path = os.path.join(PACK_DIR, FOLDER, file_name)
            written = write_if_changed(s, path, file_name)
            back = voxel.load_blueprint(path)
            (x0, y0, z0), _ = BOX
            norm = {(x - x0, y - y0, z - z0): voxel.parse_state(b) for (x, y, z), b in s.blocks.items()}
            same = norm == {p: voxel.parse_state(b) for p, b in back.blocks.items()}
            anchor_ok = back.anchor == (s.anchor[0] - x0, s.anchor[1] - y0, s.anchor[2] - z0)
            print(f"{file_name:22s} anchor {s.anchor!s:14s} {len(s.blocks):5d} blocks  {os.path.getsize(path):6d} B  "
                  f"roundtrip={'ok' if same else 'MISMATCH'} anchor={'ok' if anchor_ok else 'BAD'} rocket={rocket} "
                  f"{'written' if written else 'unchanged'} {why}")
            ok = ok and same and anchor_ok
    print("ALL OK" if ok else "PROBLEMS")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
