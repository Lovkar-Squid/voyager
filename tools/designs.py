"""The three Departure Point looks (Launchpad, End Gate, Wizard's Tower), levels 1-5, as voxels.

Front of every building is SOUTH (+z): the control room with the hut block
(voyager:blockhutvoyager, the 'departure console') stands at the south edge,
the pad / gate / star circle extends north.  The worker leaves from the block tagged
'departure'.  y=0 is the foundation layer (solid substitution), the pad
surface is y=1 and people walk on y=2.
"""
import math

from voxel import Structure

HUT = "voyager:blockhutvoyager[facing=north]"  # the console faces south, into the room
RACK = "minecolonies:blockminecoloniesrack"
FOUNDATION = "structurize:blocksolidsubstitution"


# ---------------------------------------------------------------- helpers
def stairs(block_id, facing, half="bottom"):
    return f"{block_id}[facing={facing},half={half},shape=straight,waterlogged=false]"


def slab(block_id, kind="bottom"):
    return f"{block_id}[type={kind},waterlogged=false]"


def connected(block_id, *dirs):
    props = {"north": "false", "south": "false", "east": "false", "west": "false", "waterlogged": "false"}
    for d in dirs:
        props[d] = "true"
    return block_id + "[" + ",".join(f"{k}={v}" for k, v in props.items()) + "]"


def wall_post(block_id):
    return f"{block_id}[north=none,south=none,east=none,west=none,up=true,waterlogged=false]"


def door(block_id, facing, half, hinge="left"):
    return f"{block_id}[facing={facing},half={half},hinge={hinge},open=false,powered=false]"


def ladder(facing):
    return f"minecraft:ladder[facing={facing},waterlogged=false]"


def rod(facing="up"):
    return f"minecraft:end_rod[facing={facing}]"


def lantern(kind="minecraft:lantern", hanging=False):
    return f"{kind}[hanging={'true' if hanging else 'false'},waterlogged=false]"


def cone(s, cx, cz, y, r, block, tip_block, stair_block, layers_per_step=2):
    """Tapering nose: solid discs shrinking by one block every `layers_per_step` layers,
    rim of each step dressed with stairs facing the axis. Returns the y above the tip."""
    rr = r
    while rr > 1.0:
        for i in range(layers_per_step):
            s.disc(cx, cz, y, rr, block)
            if i == layers_per_step - 1:
                # stairs on the rim of the next (smaller) step
                nxt = rr - 1.0
                for x in range(int(cx - rr) - 1, int(cx + rr) + 2):
                    for z in range(int(cz - rr) - 1, int(cz + rr) + 2):
                        d = math.hypot(x - cx, z - cz)
                        if nxt < d <= rr:
                            dx, dz = x - cx, z - cz
                            facing = ("west" if dx > 0 else "east") if abs(dx) >= abs(dz) else ("north" if dz > 0 else "south")
                            s.set(x, y + 1, z, stairs(stair_block, facing))
            y += 1
        rr -= 1.0
    s.disc(cx, cz, y, 1.0, block)
    s.set(cx, y + 1, cz, tip_block)
    s.set(cx, y + 2, cz, tip_block)
    return y + 3


def hollow_disc(s, cx, cz, y, r, block, inner=None):
    """Ring of a disc in the xz plane: blocks with inner < d <= r."""
    lo = r - 1.0 if inner is None else inner
    s.disc(cx, cz, y, r, block, ring=True, inner=lo)


def bars_line(s, x0, z0, x1, z1, y):
    """Straight run of iron bars (pipe/railing) with the right connections."""
    if x0 == x1:
        za, zb = sorted((z0, z1))
        for z in range(za, zb + 1):
            dirs = []
            if z > za: dirs.append("north")
            if z < zb: dirs.append("south")
            s.set(x0, y, z, connected("minecraft:iron_bars", *dirs))
    else:
        xa, xb = sorted((x0, x1))
        for x in range(xa, xb + 1):
            dirs = []
            if x > xa: dirs.append("west")
            if x < xb: dirs.append("east")
            s.set(x, y, z0, connected("minecraft:iron_bars", *dirs))


def railing(s, x0, z0, x1, z1, y, block="minecraft:iron_bars", gaps=()):
    """Rectangle of bars/panes on the given y (edge of a platform)."""
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            if (x, z) in gaps:
                continue
            dirs = []
            if x > x0: dirs.append("west")
            if x < x1: dirs.append("east")
            s.set(x, y, z, connected(block, *dirs))
    for z in range(z0 + 1, z1):
        for x in (x0, x1):
            if (x, z) in gaps:
                continue
            s.set(x, y, z, connected(block, "north", "south"))


# ================================================================ LAUNCHPAD
LP = {
    "pad": "minecraft:light_gray_concrete",
    "pad2": "minecraft:smooth_stone",
    "rim": "minecraft:polished_andesite",
    "stripe": "minecraft:yellow_concrete",
    "stripe2": "minecraft:black_concrete",
    "mount": "minecraft:polished_blackstone_bricks",
    "mount_stairs": "minecraft:polished_blackstone_brick_stairs",
    "trench": "minecraft:magma_block",
    "body": "minecraft:white_concrete",
    "band": "minecraft:light_gray_concrete",
    "stripe_r": "minecraft:red_concrete",
    "nose": "minecraft:red_concrete",
    "window": "minecraft:light_blue_stained_glass",
    "skirt": "minecraft:polished_blackstone",
    "skirt2": "minecraft:blackstone",
    "nozzle": "minecraft:iron_block",
    "frame": "minecraft:stone_bricks",
    "frame2": "minecraft:polished_andesite",
    "lattice": "minecraft:iron_bars",
    "deck": "minecraft:smooth_stone_slab",
    "wall": "minecraft:stone_bricks",
    "trim": "minecraft:polished_andesite",
    "corner": "minecraft:iron_block",
    "roof": "minecraft:smooth_stone_slab",
    "roof_edge": "minecraft:smooth_stone",
    "glass": "minecraft:glass",
    "floor": "minecraft:polished_andesite",
    "door": "minecraft:dark_oak_door",
    "tank": "minecraft:light_gray_concrete",
    "tank_cap": "minecraft:iron_block",
    "tank_band": "minecraft:waxed_cut_copper",
    "booster": "minecraft:white_concrete",
    "booster_top": "minecraft:light_gray_concrete",
}


HATCH = "minecraft:warped_door"


def tag_rocket(s, before):
    """Tag every block the rocket builder added as 'rocket' - the building hides exactly these
    while the Voyager is away and puts them back on landing."""
    for pos in s.blocks:
        if pos not in before:
            s.tag(*pos, "rocket")


def rocket(s, p, cx, cz, y0, r, height, level, fins=("north", "east", "west")):
    """Rocket standing on the mount: engine skirt at y0 (its top is the cabin floor), hull
    radius r (2.5 -> 5 wide), a wooden hatch on the south side at walking height with a step
    up from the mount ring, and the departure point inside the cabin. South stays free of fins."""
    ri = int(r)  # integer half-width
    # hold-down clamps: four iron posts on the mount the skirt edge rests on - they stay on the
    # pad when the rocket leaves, so they are placed before the rocket blocks get tagged
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        s.set(cx + dx * ri, y0 - 1, cz + dz * ri, p["nozzle"])
    before = set(s.blocks)
    # engine skirt (cabin floor) and nozzles in the trench below
    s.disc(cx, cz, y0, r, p["skirt2"])
    s.disc(cx, cz, y0 - 1, r - 1, p["nozzle"])
    if r >= 3.5:
        for dx, dz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
            s.set(cx + dx, y0 - 1, cz + dz, p["nozzle"])
    # hull: hollow above the skirt
    top = y0 + height
    for y in range(y0 + 1, top + 1):
        hollow_disc(s, cx, cz, y, r, p["body"])
        if (y - y0) % 6 == 0:
            hollow_disc(s, cx, cz, y, r, p["band"])
    hollow_disc(s, cx, cz, y0 + 1, r, p["skirt"])   # dark ring around the cabin
    # red racing stripes east/west + a red band under the nose
    for y in range(y0 + 4, top - 3):
        s.set(cx + ri, y, cz, p["stripe_r"])
        s.set(cx - ri, y, cz, p["stripe_r"])
    hollow_disc(s, cx, cz, top, r, p["stripe_r"])
    # porthole rings (two heights) on the four sides
    for wy in (top - 4, top - 9):
        if wy > y0 + 4:
            for dx, dz in ((0, -1), (0, 1), (-1, 0), (1, 0)):
                s.set(cx + dx * ri, wy, cz + dz * ri, p["window"])
    # hatch on the south side at cabin-floor height, step up to it from the mount ring
    hz = cz + ri
    s.set(cx, y0 + 1, hz, door(HATCH, "north", "lower"))
    s.set(cx, y0 + 2, hz, door(HATCH, "north", "upper"))
    s.set(cx, y0, hz + 1, stairs(p["mount_stairs"], "north"))
    s.tag(cx, y0 + 1, cz, "departure")
    # nose cone: quartz-stair dressed taper, red tip, antenna on top
    y = cone(s, cx, cz, top + 1, r - 0.5, p["body"], p["nose"], "minecraft:quartz_stairs")
    s.set(cx, y, cz, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]" if level < 3 else rod("up"))
    # fins: stepped triangles (never south - that is where the crew walks in)
    fh = 3 if r < 3.5 else 4 if r < 4.5 else 5
    dirs = {"east": (1, 0), "west": (-1, 0), "south": (0, 1), "north": (0, -1)}
    for dx, dz in (dirs[f] for f in fins):
        for i in range(fh):
            reach = fh - i
            for k in range(1, reach + 1):
                s.set(cx + dx * (ri + k), y0 + i, cz + dz * (ri + k), p["stripe_r"])
    tag_rocket(s, before)
    return top


def gantry(s, p, x, z, y0, height, arm_to_x, level):
    """Service tower 3x3: corner posts + iron-bar lattice, platforms every 5 blocks
    with a walkway arm toward the rocket (arm_to_x = x of the rocket hull edge)."""
    # corner posts
    for dx in (0, 2):
        for dz in (0, 2):
            s.column(x + dx, z + dz, y0, y0 + height, p["frame"] if (dx == dz) else p["frame2"])
    # lattice walls (bars) between posts
    for y in range(y0 + 1, y0 + height):
        s.set(x + 1, y, z, p["frame2"])
        s.set(x + 1, y, z + 2, connected(p["lattice"], "east", "west"))
        s.set(x, y, z + 1, connected(p["lattice"], "north", "south"))
        s.set(x + 2, y, z + 1, connected(p["lattice"], "north", "south"))
    # platforms + arms
    direction = 1 if arm_to_x > x else -1
    for y in range(y0 + 5, y0 + height, 5):
        s.box(x, y, z, x + 2, y, z + 2, slab(p["deck"], "top"))
        # ladder hole in the middle
        s.set(x + 1, y, z + 1, None)
        ax = x + 2 + 1 if direction > 0 else x - 1
        while (direction > 0 and ax < arm_to_x) or (direction < 0 and ax > arm_to_x):
            s.set(ax, y, z + 1, slab(p["deck"], "top"))
            s.set(ax, y + 1, z, connected(p["lattice"], "east", "west"))
            s.set(ax, y + 1, z + 2, connected(p["lattice"], "east", "west"))
            ax += direction
    # ladder up the middle
    for y in range(y0 + 1, y0 + height + 1):
        s.set(x + 1, y, z + 1, ladder("south"))
    # top deck with floodlights
    s.box(x, y0 + height, z, x + 2, y0 + height, z + 2, p["frame2"])
    s.set(x, y0 + height + 1, z, "minecraft:sea_lantern")
    s.set(x + 2, y0 + height + 1, z + 2, "minecraft:sea_lantern")
    s.set(x + 1, y0 + height + 1, z + 1, wall_post("minecraft:andesite_wall"))
    s.set(x + 1, y0 + height + 2, z + 1, "minecraft:red_concrete")


def fuel_tank(s, p, cx, cz, y0, height):
    r = 1.5
    s.disc(cx, cz, y0, r, p["tank_cap"])
    for y in range(y0 + 1, y0 + height):
        s.disc(cx, cz, y, r, p["tank_band"] if y in (y0 + 2, y0 + height - 2) else p["tank"])
    s.disc(cx, cz, y0 + height, r, p["tank_cap"])
    s.set(cx, y0 + height + 1, cz, p["tank_cap"])
    s.set(cx, y0 + height + 2, cz, wall_post("minecraft:andesite_wall"))


def place_racks(s, x0, z0, x1, z1, y, height, floors, hut_x, door_x):
    """Storage for the haul: racks along the south wall and the east wall of the ground floor
    (pairs form double racks), the north corners of every upper floor. Kept free: the cell inside
    each door and the one south of the north door, the console row, the ladder corner."""
    keep_free = {(x0 + 1, z0 + 1), (x0 + 1, z0 + 2), (door_x, z1 - 1),
                 (hut_x - 1, z0 + 1), (hut_x, z0 + 1), (hut_x + 1, z0 + 1)}
    if floors > 1:
        keep_free.add((x1 - 1, z1 - 1))
    cells = [(x, z1 - 1) for x in range(x0 + 1, x1)]                 # south wall
    cells += [(x1 - 1, z) for z in range(z0 + 1, z1 - 1)]             # east wall
    for x, z in cells:
        if (x, z) in keep_free or s.get(x, y + 1, z) is not None:
            continue
        s.set(x, y + 1, z, RACK)
    for f in range(1, floors):
        fy = y + f * (height + 1)
        for x, z in ((x0 + 1, z0 + 1), (x0 + 2, z0 + 1), (x1 - 1, z0 + 1), (x1 - 2, z0 + 1)):
            if x0 < x < x1 and (x, z) != (x1 - 1, z1 - 1):
                s.set(x, fy + 1, z, RACK)


def control_room(s, p, x0, z0, x1, z1, y, height, level, floors=1):
    """Mission control: stone brick bunker with a glass band, flat roof, antenna, console inside.
    Door on the south wall (z1). Returns the console position."""
    s.box(x0, y, z0, x1, y, z1, p["floor"])
    for f in range(floors):
        fy = y + f * (height + 1)
        s.walls(x0, fy + 1, z0, x1, fy + height, z1, p["wall"])
        # glass band at eye level on all sides (keep corners)
        for x in range(x0 + 1, x1):
            s.set(x, fy + 2, z0, p["glass"]); s.set(x, fy + 2, z1, p["glass"])
            if height >= 4:
                s.set(x, fy + 3, z0, p["glass"]); s.set(x, fy + 3, z1, p["glass"])
        for z in range(z0 + 1, z1):
            s.set(x0, fy + 2, z, p["glass"]); s.set(x1, fy + 2, z, p["glass"])
            if height >= 4:
                s.set(x0, fy + 3, z, p["glass"]); s.set(x1, fy + 3, z, p["glass"])
        for cx in (x0, x1):
            for cz in (z0, z1):
                s.column(cx, cz, fy + 1, fy + height, p["corner"] if level >= 3 else p["trim"])
        if f < floors - 1:
            s.box(x0, fy + height + 1, z0, x1, fy + height + 1, z1, p["floor"])
            s.set(x1 - 1, fy + height + 1, z1 - 1, None)  # stair hole
            for i in range(height):
                s.set(x1 - 1, fy + 1 + i, z1 - 1, ladder("west"))
    top = y + floors * (height + 1)
    # roof: slab with a raised edge
    s.box(x0, top, z0, x1, top, z1, slab(p["roof"], "bottom"))
    s.walls(x0, top, z0, x1, top, z1, p["roof_edge"])
    # doors: centre of the south wall (the front door) and the west end of the north wall
    # (out onto the pad, toward the rocket) so the crew never has to climb the railing
    dx = (x0 + x1) // 2
    s.set(dx, y + 1, z1, door(p["door"], "south", "lower"))
    s.set(dx, y + 2, z1, door(p["door"], "south", "upper"))
    s.set(dx - 1, y + 2, z1, p["wall"]); s.set(dx + 1, y + 2, z1, p["wall"])
    s.set(dx - 2, y + 1, z1 + 1, lantern()); s.set(dx + 2, y + 1, z1 + 1, lantern())
    s.set(x0 + 1, y + 1, z0, door(p["door"], "north", "lower"))
    s.set(x0 + 1, y + 2, z0, door(p["door"], "north", "upper"))
    s.set(x0 + 2, y + 2, z0, p["wall"])
    # console (the hut block) against the north wall, racks in the corners, ceiling lamp
    hut_x, hut_z = (x0 + x1) // 2, z0 + 1
    s.set_anchor(hut_x, y + 1, hut_z, HUT)
    if hut_x - 1 > x0 + 1:   # keep the cell behind the north door free in the small rooms
        s.set(hut_x - 1, y + 1, hut_z, "minecraft:lectern[facing=south,has_book=false,powered=false]")
    s.set(hut_x + 1, y + 1, hut_z, "minecraft:crafting_table" if level < 3 else "minecraft:cartography_table")
    place_racks(s, x0, z0, x1, z1, y, height, floors, hut_x, dx)
    for f in range(floors):
        fy = y + f * (height + 1)
        s.set(hut_x, fy + height, (z0 + z1) // 2, "minecraft:sea_lantern")
    # antenna mast on the roof (north-east corner)
    mx, mz = x1 - 1, z0 + 1
    mh = 3 + level
    s.column(mx, mz, top + 1, top + mh, connected(p["lattice"]))
    s.set(mx, top + mh + 1, mz, rod("up") if level >= 3 else "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    if level >= 3:  # radar dish: ring of slabs on a post, kept inside the roof edge
        px, pz = x0 + 2, z0 + 2
        s.column(px, pz, top + 1, top + 2, wall_post("minecraft:andesite_wall"))
        s.disc(px, pz, top + 3, 1.5, slab("minecraft:polished_andesite_slab", "bottom"))
        s.set(px, top + 3, pz, "minecraft:polished_andesite")
        s.set(px, top + 4, pz, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    return hut_x, hut_z


def _launchpad(level):
    if level == 5:
        return launchpad_5()
    p = LP
    s = Structure(f"launchpad{level}")
    half = {1: 6, 2: 7, 3: 8, 4: 9, 5: 10}[level]           # pad 13/15/17/19/21 wide
    r = {1: 2.5, 2: 2.5, 3: 3.5, 4: 3.5, 5: 4.5}[level]       # hull radius
    height = {1: 11, 2: 14, 3: 17, 4: 21, 5: 25}[level]       # hull height above skirt
    ri = int(r)
    # the pad is a little deeper than wide: the rocket and its fins at the north end, the
    # control room at the south end (levels 1-2 need the extra rows for a proper room)
    x0, x1, z0, z1 = -half, half, -(half + 4 if level <= 2 else half + 2), half
    # foundation and pad
    s.box(x0, 0, z0, x1, 0, z1, FOUNDATION)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 1, z, p["pad"] if (x // 2 + z // 2) % 2 == 0 else p["pad2"])
    s.walls(x0, 1, z0, x1, 1, z1, p["rim"])
    # rocket sits toward the north edge (fins need ri + fh blocks of clearance)
    fh = 3 if r < 3.5 else 4 if r < 4.5 else 5
    rcx, rcz = 0, z0 + ri + fh + 1
    m = ri + 3
    # launch mount: dark square, hazard stripes, raised ring, flame trench
    s.box(rcx - m, 1, rcz - m, rcx + m, 1, rcz + m, "minecraft:gray_concrete")
    for i, x in enumerate(range(rcx - m, rcx + m + 1)):
        for z in (rcz - m, rcz + m):
            s.set(x, 1, z, p["stripe"] if i % 2 == 0 else p["stripe2"])
    for i, z in enumerate(range(rcz - m, rcz + m + 1)):
        for x in (rcx - m, rcx + m):
            s.set(x, 1, z, p["stripe"] if i % 2 == 0 else p["stripe2"])
    hollow_disc(s, rcx, rcz, 2, r + 1.5, p["mount"], inner=r)
    s.disc(rcx, rcz, 1, r + 0.4, p["trench"])
    # stairs onto the mount ring from the south
    s.set(rcx, 2, rcz + ri + 2, stairs(p["mount_stairs"], "north"))
    # fins: three at level 1; from level 2 the gantry stands east, so no east fin; from level 4
    # the side boosters take the east/west places
    fins = ("north", "east", "west") if level == 1 else ("north", "west") if level < 4 else ("north",)
    top = rocket(s, p, rcx, rcz, 3, r, height, level, fins=fins)
    # control building at the south edge
    cw = {1: 3, 2: 3, 3: 3, 4: 3, 5: 4}[level]
    cd = {1: 4, 2: 4, 3: 3, 4: 4, 5: 4}[level]
    ccx = 0 if level <= 2 else x0 + cw + 2
    cz1 = z1 - 1
    cz0 = cz1 - cd
    floors = 1 if level <= 3 else 2
    control_room(s, p, ccx - cw, cz0, ccx + cw, cz1, 1, 3 if level <= 2 else 4, level, floors=floors)
    # walkway from the door to the mount
    for z in range(rcz + ri + 3, cz0):
        s.set(ccx, 1, z, "minecraft:gray_concrete")
    if ccx != rcx:
        for x in range(min(ccx, rcx), max(ccx, rcx) + 1):
            s.set(x, 1, rcz + ri + 3, "minecraft:gray_concrete")
    # gantry tower(s)
    if level >= 2:
        gx = rcx + ri + 3
        gantry(s, p, gx, rcz - 1, 2, height - 1, rcx + ri, level)
    if level >= 4:
        gx = rcx - ri - 5
        gantry(s, p, gx, rcz - 1, 2, height - 5, rcx - ri, level)
    # fuel tanks east of the control room, with a pipe to the mount
    if level >= 3:
        tx, tz = x1 - 2, cz0 - 3
        fuel_tank(s, p, tx, tz, 2, 5 if level == 3 else 7)
        bars_line(s, tx - 2, tz, rcx + m + 1, tz, 2)
        if level >= 4:
            fuel_tank(s, p, tx, tz - 5, 2, 6)
            bars_line(s, tx - 2, tz - 5, tx - 2, tz, 2)
    # side boosters (part of the rocket: they leave with it)
    if level >= 4:
        before = set(s.blocks)
        for bx in (rcx - ri - 1, rcx + ri + 1):
            bz = rcz
            s.disc(bx, bz, 3, 1.5, p["skirt"])
            for y in range(4, 4 + height // 2):
                s.disc(bx, bz, y, 1.5, p["booster"])
            s.disc(bx, bz, 4 + height // 2, 1.5, p["booster_top"])
            s.set(bx, 5 + height // 2, bz, p["booster_top"])
            s.set(bx, 6 + height // 2, bz, p["nose"])
        tag_rocket(s, before)
    # perimeter railing with a gap at the front door, pad lights
    if level >= 2:
        gaps = {(x, z1) for x in range(ccx - 1, ccx + 2)}
        railing(s, x0, z0, x1, z1, 2, gaps=gaps)
    for cx in (x0 + 1, x1 - 1):
        for cz in (z0 + 1, z1 - 1):
            if level >= 3:
                s.column(cx, cz, 2, 4, wall_post("minecraft:andesite_wall"))
                s.set(cx, 5, cz, "minecraft:sea_lantern")
                if level >= 4:
                    s.set(cx, 6, cz, rod("up"))
            else:
                s.set(cx, 2, cz, lantern())
    # runway lights along the west edge
    if level >= 3:
        for z in range(z0 + 3, z1 - 2, 3):
            s.set(x0 + 1, 1, z, "minecraft:sea_lantern")
            s.set(x1 - 1, 1, z, "minecraft:sea_lantern")
    return s


# ================================================================ END GATE
EG_LOW = {  # before the first expedition: overworld stand-ins in End colours
    "pad": "minecraft:smooth_sandstone",
    "pad2": "minecraft:sandstone",
    "rim": "minecraft:magenta_terracotta",
    "ring": "minecraft:magenta_terracotta",
    "ring2": "minecraft:obsidian",
    "ring_accent": "minecraft:amethyst_block",
    "portal": "minecraft:purple_stained_glass",
    "portal2": "minecraft:magenta_stained_glass",
    "portal3": "minecraft:black_stained_glass",
    "pillar": "minecraft:smooth_sandstone",
    "pillar_cap": "minecraft:amethyst_block",
    "light": "minecraft:lantern",
    "wall": "minecraft:smooth_sandstone",
    "wall2": "minecraft:magenta_terracotta",
    "trim": "minecraft:magenta_terracotta",
    "roof": "minecraft:deepslate_tiles",
    "roof_block": "minecraft:deepslate_tiles",
    "roof_stairs": "minecraft:deepslate_tile_stairs",
    "glass": "minecraft:purple_stained_glass",
    "floor": "minecraft:smooth_sandstone",
    "door": "minecraft:dark_oak_door",
    "stairs": "minecraft:smooth_sandstone_stairs",
    "dais": "minecraft:magenta_terracotta",
    "lamp": "minecraft:sea_lantern",
}
EG_HI = dict(EG_LOW, **{  # built from what the Voyager brings home
    "pad": "minecraft:end_stone_bricks",
    "pad2": "minecraft:end_stone",
    "rim": "minecraft:purpur_block",
    "ring": "minecraft:purpur_block",
    "ring2": "minecraft:obsidian",
    "ring_accent": "minecraft:crying_obsidian",
    "portal3": "minecraft:black_stained_glass",
    "pillar": "minecraft:purpur_pillar[axis=y]",
    "pillar_cap": "minecraft:amethyst_block",
    "light": "minecraft:soul_lantern",
    "wall": "minecraft:end_stone_bricks",
    "wall2": "minecraft:purpur_block",
    "trim": "minecraft:purpur_pillar[axis=y]",
    "roof": "minecraft:purpur_block",
    "roof_block": "minecraft:purpur_block",
    "roof_stairs": "minecraft:purpur_stairs",
    "floor": "minecraft:end_stone_bricks",
    "stairs": "minecraft:end_stone_brick_stairs",
    "dais": "minecraft:purpur_block",
})


def vertical_ring(s, block, cx, cy, cz, R, thickness=1.0):
    """Ring in the x/y plane at depth z=cz."""
    for x in range(int(cx - R) - 1, int(cx + R) + 2):
        for y in range(int(cy - R) - 1, int(cy + R) + 2):
            d = math.hypot(x - cx, y - cy)
            if R - thickness < d <= R:
                s.set(x, y, cz, block)


def vertical_disc(s, block, cx, cy, cz, R, inner=-1):
    for x in range(int(cx - R) - 1, int(cx + R) + 2):
        for y in range(int(cy - R) - 1, int(cy + R) + 2):
            d = math.hypot(x - cx, y - cy)
            if inner < d <= R:
                s.set(x, y, cz, block)


def tag_portal(s, cx, cy, gz, R):
    """Tag every pane of the portal film: the building puts an invisible light in front of or
    behind each one, so the gate glows at night without a single visible lamp."""
    for x in range(int(cx - R) - 1, int(cx + R) + 2):
        for y in range(int(cy - R) - 1, int(cy + R) + 2):
            b = s.get(x, y, gz)
            if b and "stained_glass" in b and math.hypot(x - cx, y - cy) <= R:
                s.tag(x, y, gz, "portal")


def spike(s, cx, cy, gz, ox, oy, length, skip_below=None):
    """End-rod spike radiating from the ring along (ox, oy): walks a 4-connected
    path outward from the centre, skips the ring blocks and places `length` rods
    right after the last ring block so nothing floats."""
    if abs(ox) < 1e-9 and abs(oy) < 1e-9:
        return
    facing = ("east" if ox > 0 else "west") if abs(ox) >= abs(oy) else ("up" if oy > 0 else "down")
    if facing == "down" and skip_below is not None:
        return
    x, y = 0, 0
    path = [(0, 0)]
    for _ in range(60):
        # move one cell along the axis that keeps us closest to the ideal ray
        nx, ny = x + (1 if ox > 0 else -1 if ox < 0 else 0), y + (1 if oy > 0 else -1 if oy < 0 else 0)
        cand = []
        if nx != x:
            cand.append((nx, y))
        if ny != y:
            cand.append((x, ny))
        # distance of the candidate from the ray direction (cross product)
        best = min(cand, key=lambda c: abs(c[0] * oy - c[1] * ox))
        x, y = best
        path.append((x, y))
    placed, seen_ring = 0, False
    for dx, dy in path:
        px, py = cx + dx, round(cy) + dy
        if s.get(px, py, gz) is not None:
            seen_ring = True
            continue
        if not seen_ring:
            continue
        if skip_below is not None and py < skip_below:
            return
        s.set(px, py, gz, rod(facing))
        placed += 1
        if placed >= length:
            return


def gate(s, p, cx, gz, y0, R, level):
    """The ring gate standing at z=gz, resting on the pad (y0 = walking level)."""
    cy = y0 + R - 0.5
    thick = 1.0 if level <= 2 else 1.5 if level <= 4 else 2.0
    vertical_ring(s, p["ring"], cx, cy, gz, R + 0.5, thick)
    if level >= 3:  # obsidian outer rim + inner purpur
        vertical_ring(s, p["ring2"], cx, cy, gz, R + 0.5, 0.6)
    # glowing accents at the eight compass points of the ring
    for k in range(8):
        a = k * math.pi / 4
        x = cx + round(math.cos(a) * R); y = round(cy + math.sin(a) * R)
        s.set(x, y, gz, p["ring_accent"])
    if level >= 3:  # end-rod spikes at the four compass points (not below the pad)
        for k in range(0, 8, 2):
            a = k * math.pi / 4
            spike(s, cx, cy, gz, math.cos(a), math.sin(a), 1, skip_below=y0)
    # portal: concentric glass rings just inside the ring
    inner_r = R + 0.5 - thick
    vertical_disc(s, p["portal"], cx, cy, gz, inner_r)
    if inner_r >= 3.5:
        vertical_disc(s, p["portal2"], cx, cy, gz, inner_r - 2.0)
    if inner_r >= 5.0:
        vertical_disc(s, p["portal3"], cx, cy, gz, inner_r - 4.0)
    tag_portal(s, cx, cy, gz, inner_r)
    # feet
    for sx in (-1, 1):
        fx = cx + sx * round(R)
        s.box(fx - 1, y0, gz - 1, fx + 1, y0, gz + 1, p["ring"] if level <= 2 else p["ring2"])
        s.box(fx - 1, y0 + 1, gz - 1, fx + 1, y0 + 1, gz + 1, p["ring"])
    # bottom of the ring buried in the dais: dais 2 wide in front, 1 step up
    return cy


def observatory(s, p, x0, z0, x1, z1, y, height, level):
    """The control house: deepslate/purpur hut with a pitched slab roof, console inside."""
    s.box(x0, y, z0, x1, y, z1, p["floor"])
    s.walls(x0, y + 1, z0, x1, y + height, z1, p["wall"])
    for cx in (x0, x1):
        for cz in (z0, z1):
            s.column(cx, cz, y + 1, y + height, p["trim"])
    for x in range(x0 + 2, x1 - 1, 2):
        s.set(x, y + 2, z0, p["glass"]); s.set(x, y + 2, z1, p["glass"])
    for z in range(z0 + 2, z1 - 1, 2):
        s.set(x0, y + 2, z, p["glass"]); s.set(x1, y + 2, z, p["glass"])
    # pyramid roof of stairs (one block overhang), block core, spire
    ry = y + height + 1
    lvl = 0
    while x0 - 1 + lvl <= x1 + 1 - lvl and z0 - 1 + lvl <= z1 + 1 - lvl:
        ax0, az0, ax1, az1 = x0 - 1 + lvl, z0 - 1 + lvl, x1 + 1 - lvl, z1 + 1 - lvl
        s.box(ax0, ry + lvl, az0, ax1, ry + lvl, az1, p["roof_block"])
        for x in range(ax0, ax1 + 1):
            s.set(x, ry + lvl, az0, stairs(p["roof_stairs"], "south"))
            s.set(x, ry + lvl, az1, stairs(p["roof_stairs"], "north"))
        for z in range(az0 + 1, az1):
            s.set(ax0, ry + lvl, z, stairs(p["roof_stairs"], "east"))
            s.set(ax1, ry + lvl, z, stairs(p["roof_stairs"], "west"))
        lvl += 1
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    s.set(mx, ry + lvl - 1, mz, p["roof_block"])
    s.set(mx, ry + lvl, mz, p["pillar_cap"])
    s.set(mx, ry + lvl + 1, mz, rod("up") if level >= 3 else lantern())
    # door south, lamps
    dx = mx
    s.set(dx, y + 1, z1, door(p["door"], "south", "lower"))
    s.set(dx, y + 2, z1, door(p["door"], "south", "upper"))
    s.set(dx - 2, y + 1, z1 + 1, lantern(p["light"]))
    s.set(dx + 2, y + 1, z1 + 1, lantern(p["light"]))
    # console, racks, decor
    hut_x, hut_z = mx, z0 + 1
    s.set_anchor(hut_x, y + 1, hut_z, HUT)
    s.set(hut_x - 1, y + 1, hut_z, "minecraft:enchanting_table" if level >= 2 else "minecraft:lectern[facing=south,has_book=false,powered=false]")
    s.set(hut_x + 1, y + 1, hut_z, "minecraft:bookshelf")
    s.set(x0 + 1, y + 1, z1 - 1, RACK)
    s.set(x1 - 1, y + 1, z0 + 1, RACK)
    if level >= 3:
        s.set(x0 + 1, y + 1, z0 + 1, RACK)
    s.set(mx, y + height, mz, p["lamp"])
    return hut_x, hut_z


def _endgate(level):
    if level == 5:
        return endgate_5()
    p = EG_LOW if level <= 2 else EG_HI
    s = Structure(f"endgate{level}")
    half = {1: 6, 2: 7, 3: 8, 4: 9, 5: 10}[level]
    R = {1: 4.5, 2: 5.5, 3: 6.5, 4: 7.5, 5: 8.5}[level]
    x0, x1, z0, z1 = -half, half, -(half + 1), half
    s.box(x0, 0, z0, x1, 0, z1, FOUNDATION)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 1, z, p["pad"] if (x // 2 + z // 2) % 2 == 0 else p["pad2"])
    s.walls(x0, 1, z0, x1, 1, z1, p["rim"])
    # the gate across the north third
    gz = z0 + 4
    cy = gate(s, p, 0, gz, 2, R, level)
    s.tag(0, int(cy), gz, "gate")   # heart of the ring, where the vortex spins
    # dais in front of the gate: raised platform with steps on the south side
    dw = round(R)
    s.box(-dw, 1, gz - 1, dw, 1, gz + 2, p["dais"])
    s.box(-dw + 1, 2, gz + 1, dw - 1, 2, gz + 2, p["dais"])
    for x in range(-dw + 1, dw):
        s.set(x, 2, gz + 3, stairs(p["stairs"], "north"))
    s.tag(0, 3, gz + 2, "departure")
    # flanking pillars with lights (and rods at high levels)
    ph = {1: 5, 2: 6, 3: 8, 4: 9, 5: 11}[level]
    for sx in (-1, 1):
        px = sx * (half - 1)
        pz = gz + 2
        s.column(px, pz, 2, 2 + ph, p["pillar"])
        s.set(px, 3 + ph, pz, p["pillar_cap"])
        s.set(px, 4 + ph, pz, rod("up") if level >= 3 else lantern(p["light"]))
        if level >= 4:
            s.column(px, pz + 5, 2, 2 + ph - 3, p["pillar"])
            s.set(px, ph, pz + 5, p["pillar_cap"])
            s.set(px, ph + 1, pz + 5, rod("up"))
    # observatory at the south edge
    cw = {1: 3, 2: 3, 3: 3, 4: 3, 5: 4}[level]
    cd = {1: 4, 2: 4, 3: 3, 4: 4, 5: 4}[level]
    ccx = 0 if level <= 2 else x0 + cw + 2
    cz1 = z1 - 1
    cz0 = cz1 - cd
    observatory(s, p, ccx - cw, cz0, ccx + cw, cz1, 1, 3 if level <= 2 else 4, level)
    # path from the door to the steps
    for z in range(gz + 4, cz0):
        s.set(ccx, 1, z, p["dais"])
    if ccx != 0:
        for x in range(min(ccx, 0), max(ccx, 0) + 1):
            s.set(x, 1, gz + 4, p["dais"])
    # chorus garden and end-stone islets from level 3
    if level >= 3:
        gx0 = ccx + cw + 2
        i = 0
        for gx in range(gx0, x1, 2):
            gzz = cz0 + (i % 3) - 1
            s.set(gx, 1, gzz, "minecraft:end_stone")
            h = 2 + (i % 3)
            s.column(gx, gzz, 2, 1 + h, CHORUS)
            s.set(gx, 2 + h, gzz, CHORUS_FLOWER)
            i += 1
    if level >= 5:  # floating islets beside the gate
        for sx in (-1, 1):
            ix, iz, iy = sx * (round(R) + 1), gz - 3, int(cy) + 3
            s.disc(ix, iz, iy, 1.5, "minecraft:end_stone")
            s.disc(ix, iz, iy - 1, 0.8, "minecraft:end_stone")
            s.column(ix, iz, iy + 1, iy + 2, CHORUS)
            s.set(ix, iy + 3, iz, CHORUS_FLOWER)
    # pad lights
    for cx in (x0 + 1, x1 - 1):
        for cz in (z0 + 1, z1 - 1):
            if level >= 3:
                s.column(cx, cz, 2, 3, p["pillar"])
                s.set(cx, 4, cz, p["pillar_cap"])
                s.set(cx, 5, cz, rod("up"))
            else:
                s.set(cx, 1, cz, p["lamp"])
    if level >= 2:
        for x in range(x0 + 3, x1 - 2, 3):
            s.set(x, 1, z0 + 1, p["lamp"])
            s.set(x, 1, z1 - 1, p["lamp"])
    return s



# ================================================================ LEVEL 5 SHOWPIECES
def floodlight_tower(s, p, x, z, y0, height):
    s.box(x, y0, z, x + 1, y0 + height, z + 1, p["frame"])
    for cx in (x, x + 1):
        for cz in (z, z + 1):
            s.set(cx, y0 + height + 1, cz, "minecraft:sea_lantern")
    s.set(x, y0 + height + 2, z, rod("up"))
    s.set(x + 1, y0 + height + 2, z + 1, rod("up"))


def water_tower(s, p, cx, cz, y0):
    for dx in (-1, 1):
        for dz in (-1, 1):
            s.column(cx + dx, cz + dz, y0, y0 + 6, wall_post("minecraft:andesite_wall"))
    s.disc(cx, cz, y0 + 7, 2.5, p["tank_cap"])
    for y in range(y0 + 8, y0 + 12):
        s.disc(cx, cz, y, 2.5, p["body"])
    s.disc(cx, cz, y0 + 12, 2.5, p["tank_cap"])
    s.disc(cx, cz, y0 + 13, 1.5, p["tank_cap"])
    s.set(cx, y0 + 14, cz, "minecraft:sea_lantern")


def big_tower(s, p, x, z, y0, height, arm_to_x, crane_len):
    """Full-height service tower with arms every 5 and a crane boom on top."""
    gantry(s, p, x, z, y0, height, arm_to_x, 5)
    direction = -1 if arm_to_x < x else 1
    # crane boom over the rocket
    by = y0 + height + 2
    s.column(x + 1, z + 1, y0 + height + 1, by, p["corner"])
    bx = x + 1
    for k in range(crane_len):
        s.set(bx + direction * k, by, z + 1, p["corner"] if k % 2 == 0 else p["frame2"])
    end_x = bx + direction * (crane_len - 1)
    s.set(bx - direction, by, z + 1, p["corner"])  # counterweight
    s.set(bx - direction * 2, by, z + 1, "minecraft:red_concrete")
    for k in range(1, 4):
        s.set(end_x, by - k, z + 1, "minecraft:chain[axis=y,waterlogged=false]")
    s.set(end_x, by - 4, z + 1, p["corner"])
    s.set(bx, by + 1, z + 1, "minecraft:red_concrete")
    s.set(bx, by + 2, z + 1, rod("up"))


def mission_control(s, p, x0, z0, x1, z1, y, level):
    """Three floors, glass bands, a glass dome, big dish and antenna array. Console on the ground floor."""
    hut_x, hut_z = control_room(s, p, x0, z0, x1, z1, y, 4, level, floors=3)
    top = y + 3 * 5
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    # glass dome on the roof centre
    for i, rr in enumerate((3.5, 3.0, 2.5, 1.5)):
        hollow_disc(s, mx, mz, top + 1 + i, rr, p["glass"], inner=rr - 1.2)
    s.disc(mx, mz, top + 5, 0.9, p["glass"])
    s.set(mx, top + 6, mz, rod("up"))
    # big dish east of the dome
    dx_, dz_ = x1 - 3, z0 + 3
    s.column(dx_, dz_, top + 1, top + 3, wall_post("minecraft:andesite_wall"))
    s.disc(dx_, dz_, top + 4, 2.5, slab("minecraft:polished_andesite_slab", "bottom"))
    s.disc(dx_, dz_, top + 4, 1.2, "minecraft:polished_andesite")
    s.set(dx_, top + 5, dz_, p["corner"])
    s.set(dx_, top + 6, dz_, rod("up"))
    # antenna array west
    for i, ax in enumerate((x0 + 1, x0 + 3)):
        h = 6 + i * 2
        s.column(ax, z1 - 1, top + 1, top + h, connected(p["lattice"]))
        s.set(ax, top + h + 1, z1 - 1, rod("up"))
    return hut_x, hut_z


def launchpad_5():
    p = LP
    s = Structure("launchpad5")
    x0, x1, z0, z1 = -12, 12, -15, 11
    s.box(x0, 0, z0, x1, 0, z1, FOUNDATION)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 1, z, p["pad"] if (x // 3 + z // 3) % 2 == 0 else p["pad2"])
    s.walls(x0, 1, z0, x1, 1, z1, p["rim"])
    # heavy-lift rocket: first stage r 4.5, second stage r 3.5, capsule r 2.5
    r1, r2, r3 = 4.5, 3.5, 2.5
    ri = 4
    rcx, rcz = 0, z0 + 10
    m = ri + 5
    s.box(rcx - m, 1, rcz - m, rcx + m, 1, rcz + m, "minecraft:gray_concrete")
    for i, x in enumerate(range(rcx - m, rcx + m + 1)):
        for z in (rcz - m, rcz + m):
            s.set(x, 1, z, p["stripe"] if i % 2 == 0 else p["stripe2"])
    for i, z in enumerate(range(rcz - m, rcz + m + 1)):
        for x in (rcx - m, rcx + m):
            s.set(x, 1, z, p["stripe"] if i % 2 == 0 else p["stripe2"])
    # flame trench cross + raised mount ring
    s.box(rcx - 1, 1, rcz - ri - 3, rcx + 1, 1, rcz + ri + 3, p["trench"])
    s.box(rcx - ri - 3, 1, rcz - 1, rcx + ri + 3, 1, rcz + 1, p["trench"])
    s.disc(rcx, rcz, 1, r1 + 0.4, p["trench"])
    hollow_disc(s, rcx, rcz, 2, r1 + 2.5, p["mount"], inner=r1 + 0.4)
    s.set(rcx, 2, rcz + ri + 3, stairs(p["mount_stairs"], "north"))
    s.set(rcx, 2, rcz + ri + 2, p["mount"])
    y0 = 3
    h1, h2, h3 = 14, 13, 5
    # booster base plates belong to the pad (they stay when the rocket leaves)
    for dx, dz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        s.disc(rcx + dx * (ri + 1), rcz + dz * (ri + 1), y0 - 1, 1.5, p["mount"])
    rocket_before = set(s.blocks)
    # first stage: skirt = cabin floor, hull above
    s.disc(rcx, rcz, y0, r1, p["skirt2"])
    s.disc(rcx, rcz, y0 - 1, r1 - 1, p["nozzle"])
    for y in range(y0 + 1, y0 + h1 + 1):
        hollow_disc(s, rcx, rcz, y, r1, p["band"] if (y - y0) % 6 == 0 else p["body"])
    hollow_disc(s, rcx, rcz, y0 + 1, r1, p["skirt"])
    # Saturn-style roll pattern on the lower first stage: black quadrants
    for y in range(y0 + 2, y0 + 6):
        for (x, yy, z), b in list(s.blocks.items()):
            if yy == y and b == p["body"] and math.hypot(x - rcx, z - rcz) > r1 - 1.0 and abs(x - rcx) <= ri and abs(z - rcz) <= ri:
                if ((x - rcx) > 0) != ((z - rcz) > 0):
                    s.set(x, yy, z, p["stripe2"])
    for y in range(y0 + 7, y0 + h1 - 1):
        s.set(rcx + ri, y, rcz, p["stripe_r"]); s.set(rcx - ri, y, rcz, p["stripe_r"])
    hollow_disc(s, rcx, rcz, y0 + h1, r1, p["stripe_r"])
    # interstage taper and second stage
    y = y0 + h1 + 1
    s.disc(rcx, rcz, y, r1 - 0.5, p["band"]); y += 1
    for yy in range(y, y + h2):
        hollow_disc(s, rcx, rcz, yy, r2, p["band"] if (yy - y) % 5 == 4 else p["body"])
    for yy in range(y + 2, y + h2 - 2):
        s.set(rcx + 3, yy, rcz, p["stripe_r"]); s.set(rcx - 3, yy, rcz, p["stripe_r"])
    for dx, dz in ((0, -1), (0, 1), (-1, 0), (1, 0)):
        s.set(rcx + dx * 3, y + h2 - 3, rcz + dz * 3, p["window"])
    y += h2
    s.disc(rcx, rcz, y, r2, p["stripe_r"]); y += 1      # red bulkhead: the capsule stands on it
    # capsule
    for yy in range(y, y + h3):
        hollow_disc(s, rcx, rcz, yy, r3, p["body"])
    for dx, dz in ((0, -1), (0, 1), (-1, 0), (1, 0)):
        s.set(rcx + dx * 2, y + 1, rcz + dz * 2, p["window"])
        s.set(rcx + dx * 2, y + 2, rcz + dz * 2, p["window"])
    y += h3
    y = cone(s, rcx, rcz, y, r3 - 0.5, p["body"], p["nose"], "minecraft:quartz_stairs")
    s.set(rcx, y, rcz, rod("up"))
    top_y = y
    # hatch at cabin-floor height, step up from the mount ring, departure inside the cabin
    s.set(rcx, y0 + 1, rcz + ri, door(HATCH, "north", "lower"))
    s.set(rcx, y0 + 2, rcz + ri, door(HATCH, "north", "upper"))
    s.set(rcx, y0, rcz + ri + 1, stairs(p["mount_stairs"], "north"))
    s.tag(rcx, y0 + 1, rcz, "departure")
    # four strap-on boosters on the diagonals (south stays free for the crew)
    bh = h1 - 4
    for dx, dz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        bx, bz = rcx + dx * (ri + 1), rcz + dz * (ri + 1)
        s.disc(bx, bz, y0, 1.5, p["skirt2"]); s.disc(bx, bz, y0 + 1, 1.5, p["skirt"])
        for yy in range(y0 + 2, y0 + bh):
            s.disc(bx, bz, yy, 1.5, p["band"] if (yy - y0) % 6 == 0 else p["booster"])
        s.disc(bx, bz, y0 + bh, 1.5, p["stripe_r"])
        s.disc(bx, bz, y0 + bh + 1, 1.0, p["booster_top"])
        s.set(bx, y0 + bh + 2, bz, p["booster_top"])
        s.set(bx, y0 + bh + 3, bz, p["nose"])
    tag_rocket(s, rocket_before)
    # towers: east full height with crane, west two thirds
    # crane boom stops two blocks short of the capsule (r3), so the hook never hangs on the rocket
    big_tower(s, p, rcx + ri + 5, rcz - 1, 2, y0 + h1 + h2 + 2, rcx + ri + 2, ri + 3)
    gantry(s, p, rcx - ri - 7, rcz - 1, 2, y0 + h1 + 2, rcx - ri - 2, 5)
    # mission control south-west
    cw, cd = 4, 4
    ccx = x0 + cw + 1
    cz1 = z1 - 1
    cz0 = cz1 - cd
    mission_control(s, p, ccx - cw, cz0, ccx + cw, cz1, 1, 5)
    # roads: door -> mount, yellow centre line
    for z in range(rcz + ri + 4, cz0):
        s.set(ccx, 1, z, "minecraft:gray_concrete")
    for x in range(ccx, rcx + 1):
        s.set(x, 1, rcz + ri + 4, "minecraft:gray_concrete")
        if x % 2 == 0:
            s.set(x, 1, rcz + ri + 5, p["stripe"])
    # fuel farm east with pipes
    tx = x1 - 3
    for i, tz in enumerate((cz1 - 2, cz1 - 7, cz1 - 12)):
        fuel_tank(s, p, tx, tz, 2, 7)
        if i < 2:
            bars_line(s, tx, tz - 2, tx, tz - 3, 2)
    bars_line(s, tx - 2, cz1 - 7, rcx + m + 1, cz1 - 7, 2)
    bars_line(s, rcx + m + 1, cz1 - 7, rcx + m + 1, rcz + m + 1, 2)
    # water tower north-west, floodlight towers at the corners
    water_tower(s, p, x0 + 3, z0 + 3, 2)
    for cx in (x0 + 1, x1 - 2):
        for cz in (z0 + 1, z1 - 2):
            if (cx, cz) == (x0 + 1, z0 + 1):
                continue
            floodlight_tower(s, p, cx, cz, 2, 7)
    # railing and runway lights
    gaps = {(x, z1) for x in range(ccx - 1, ccx + 2)}
    railing(s, x0, z0, x1, z1, 2, gaps=gaps)
    for z in range(z0 + 4, z1 - 3, 3):
        s.set(x0 + 1, 1, z, "minecraft:sea_lantern"); s.set(x1 - 1, 1, z, "minecraft:sea_lantern")
    for x in range(x0 + 4, x1 - 3, 3):
        s.set(x, 1, z0 + 1, "minecraft:sea_lantern")
    return s


CHORUS = "minecraft:chorus_plant"
CHORUS_FLOWER = "minecraft:chorus_flower[age=5]"   # age 5 = grown out: never ticks, so the trees keep their shape


def chorus_tree(s, x, y, z, height, seed=0, dirs=((1, 0), (-1, 0), (0, 1), (0, -1))):
    """A chorus plant that survives Minecraft's rules: the stem stands on end stone, branches
    grow only from the TOP block of the stem (a plant block with plant above and below may not
    have side branches), one branch keeps climbing. `dirs` limits the branch directions so
    neighbouring plants never touch."""
    top = y + height
    s.column(x, z, y, top, CHORUS)
    dirs = list(dirs)
    count = min(len(dirs), 2 + (seed % 2))
    for k in range(count):
        dx, dz = dirs[(seed + k) % len(dirs)]
        bx, bz = x + dx, z + dz
        s.set(bx, top, bz, CHORUS)
        if k == 0 and height >= 3:
            s.set(bx, top + 1, bz, CHORUS)
            s.set(bx, top + 2, bz, CHORUS_FLOWER)
        else:
            s.set(bx, top + 1, bz, CHORUS_FLOWER)


def connect_chorus(s):
    """Give every chorus plant its connection state so it renders joined up the moment it is placed."""
    plants = [p for p, b in s.blocks.items() if b.startswith(CHORUS)]
    for (x, y, z) in plants:
        props = []
        for name, (dx, dy, dz) in (("down", (0, -1, 0)), ("up", (0, 1, 0)), ("north", (0, 0, -1)),
                                   ("south", (0, 0, 1)), ("west", (-1, 0, 0)), ("east", (1, 0, 0))):
            n = s.get(x + dx, y + dy, z + dz) or ""
            joined = n.startswith("minecraft:chorus") or (name == "down" and n == "minecraft:end_stone")
            props.append(f"{name}={'true' if joined else 'false'}")
        s.set(x, y, z, CHORUS + "[" + ",".join(props) + "]")


def islet(s, cx, cz, y, r):
    s.disc(cx, cz, y, r, "minecraft:end_stone")
    s.disc(cx, cz, y - 1, r - 1.0, "minecraft:end_stone")
    if r >= 2.5:
        s.disc(cx, cz, y - 2, max(r - 2.0, 0.5), "minecraft:end_stone")
    chorus_tree(s, cx, y + 1, cz, 3 if r < 2.5 else 4, seed=abs(cx * 7 + cz))


def spire_tower(s, p, x, z, y0, height):
    s.box(x, y0, z, x + 1, y0 + 2, z + 1, p["wall"])
    for cx in (x, x + 1):
        for cz in (z, z + 1):
            s.column(cx, cz, y0 + 3, y0 + height, p["pillar"])
    s.box(x, y0 + height + 1, z, x + 1, y0 + height + 1, z + 1, p["pillar_cap"])
    s.set(x, y0 + height + 2, z, rod("up")); s.set(x + 1, y0 + height + 2, z + 1, rod("up"))


def round_observatory(s, p, cx, cz, y, level):
    """Round two-floor tower with a stair-dressed dome and an amethyst spire."""
    r = 3.5
    s.disc(cx, cz, y, r, p["floor"])
    for yy in range(y + 1, y + 9):
        hollow_disc(s, cx, cz, yy, r, p["wall"])
    for yy in (y + 2, y + 6):
        for dx, dz in ((0, -1), (-1, 0), (1, 0)):
            s.set(cx + dx * 3, yy, cz + dz * 3, p["glass"])
    s.disc(cx, cz, y + 5, r, p["floor"])  # first floor
    s.set(cx + 2, y + 5, cz + 1, None)     # ladder hole, ladder leans on the wall block east of it
    for i in range(4):
        s.set(cx + 2, y + 1 + i, cz + 1, ladder("west"))
    s.disc(cx, cz, y + 9, r + 0.5, p["wall2"])  # eave disc = ceiling of the top floor
    yy = cone(s, cx, cz, y + 10, r, p["roof_block"], p["pillar_cap"], p["roof_stairs"], layers_per_step=1)
    s.set(cx, yy, cz, rod("up"))
    # door south + lamps
    s.set(cx, y + 1, cz + 3, door(p["door"], "south", "lower"))
    s.set(cx, y + 2, cz + 3, door(p["door"], "south", "upper"))
    s.set(cx - 2, y + 1, cz + 4, lantern(p["light"])); s.set(cx + 2, y + 1, cz + 4, lantern(p["light"]))
    # console against the north wall, racks, lore
    s.set_anchor(cx, y + 1, cz - 2, HUT)
    s.set(cx - 1, y + 1, cz - 2, "minecraft:enchanting_table")
    s.set(cx + 1, y + 1, cz - 2, "minecraft:bookshelf")
    s.set(cx - 2, y + 1, cz, RACK); s.set(cx + 2, y + 1, cz - 1, RACK); s.set(cx - 2, y + 1, cz + 1, RACK)
    s.set(cx, y + 4, cz, p["lamp"]); s.set(cx, y + 8, cz, p["lamp"])
    s.set(cx - 1, y + 6, cz - 1, "minecraft:bookshelf"); s.set(cx + 1, y + 6, cz - 1, "minecraft:bookshelf")
    s.set(cx, y + 6, cz - 2, "minecraft:lectern[facing=south,has_book=true,powered=false]")


def endgate_5():
    p = EG_HI
    s = Structure("endgate5")
    x0, x1, z0, z1 = -14, 14, -16, 11
    s.box(x0, 0, z0, x1, 0, z1, FOUNDATION)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 1, z, p["pad"] if (x // 3 + z // 3) % 2 == 0 else p["pad2"])
    s.walls(x0, 1, z0, x1, 1, z1, p["rim"])
    R = 10.5
    gz = z0 + 5
    y0 = 2
    cy = y0 + R - 0.5
    # void pool under the ring line
    s.box(x0 + 1, 1, gz - 2, x1 - 1, 1, gz + 2, "minecraft:black_stained_glass")
    # the great ring: purpur core, obsidian rim, crying-obsidian chevrons with end-rod spikes
    vertical_ring(s, p["ring"], 0, cy, gz, R + 0.5, 2.0)
    s.tag(0, int(cy), gz, "gate")
    vertical_ring(s, p["ring2"], 0, cy, gz, R + 0.5, 0.7)
    for zz in (gz - 1, gz + 1):  # ring depth: purpur behind and in front of the rim
        vertical_ring(s, p["ring"], 0, cy, zz, R + 0.5, 1.2)
    for k in range(8):
        a = k * math.pi / 4
        x = round(math.cos(a) * R); y = round(cy + math.sin(a) * R)
        s.box(x - (1 if math.cos(a) < 0 else 0), y - (1 if math.sin(a) < 0 else 0), gz - 1, x + (0 if math.cos(a) < 0 else 1), y + (0 if math.sin(a) < 0 else 1), gz + 1, p["ring_accent"])
    for k in range(8):
        a = k * math.pi / 4
        spike(s, 0, cy, gz, math.cos(a), math.sin(a), 2, skip_below=y0)
    inner_r = R + 0.5 - 2.0
    vertical_disc(s, p["portal"], 0, cy, gz, inner_r)
    vertical_disc(s, p["portal2"], 0, cy, gz, inner_r - 2.5)
    vertical_disc(s, "minecraft:purple_stained_glass", 0, cy, gz, inner_r - 4.5)
    vertical_disc(s, p["portal3"], 0, cy, gz, inner_r - 6.0)
    tag_portal(s, 0, cy, gz, inner_r)
    # feet
    for sx in (-1, 1):
        fx = sx * 10
        s.box(fx - 2, y0, gz - 2, fx + 2, y0 + 1, gz + 2, p["ring2"])
        s.box(fx - 1, y0 + 2, gz - 1, fx + 1, y0 + 2, gz + 1, p["ring"])
    # three-tier dais with steps, departure on top
    s.box(-8, 1, gz + 1, 8, 2, gz + 5, p["dais"])
    s.box(-6, 3, gz + 1, 6, 3, gz + 4, p["dais"])
    s.box(-4, 4, gz + 1, 4, 4, gz + 3, p["dais"])
    for x in range(-8, 9):
        s.set(x, 2, gz + 6, stairs(p["stairs"], "north"))
    for x in range(-6, 7):
        s.set(x, 3, gz + 5, stairs(p["stairs"], "north"))
    for x in range(-4, 5):
        s.set(x, 4, gz + 4, stairs(p["stairs"], "north"))
    s.tag(0, 5, gz + 2, "departure")
    for x in (-4, 4):
        s.set(x, 5, gz + 3, rod("up"))
    # floating islets with chorus trees
    islet(s, -10, gz - 3, 16, 2.5)
    islet(s, 10, gz - 2, 21, 2.5)
    islet(s, -9, gz + 8, 13, 1.5)
    islet(s, 9, gz + 9, 24, 1.5)
    # corner spire towers
    for cx in (x0 + 1, x1 - 2):
        for cz in (z0 + 1, z1 - 2):
            spire_tower(s, p, cx, cz, 2, 10)
    # round observatory south-west, chorus garden south-east
    round_observatory(s, p, x0 + 6, z1 - 5, 1, 5)
    for i, gx in enumerate(range(3, x1 - 2, 2)):
        gzz = z1 - 3 - (i % 3)
        s.set(gx, 1, gzz, "minecraft:end_stone")
        chorus_tree(s, gx, 2, gzz, 2 + (i % 3), seed=i, dirs=((0, 1), (0, -1)))
    # path and rim lights
    for z in range(gz + 7, z1 - 5):
        s.set(x0 + 6, 1, z, p["dais"])
    for x in range(x0 + 6, 1):
        s.set(x, 1, gz + 7, p["dais"])
    for x in range(x0 + 4, x1 - 3, 4):
        s.set(x, 2, z0 + 1, p["pillar"]); s.set(x, 3, z0 + 1, rod("up"))
    return s


# ================================================================ WIZARD'S TOWER
# A round stone tower in a walled garden: the study (the hut block) on its ground floor, a porch
# over the south door, a second door in the north wall that opens on the star circle, and a teal
# witch's hat of warped planks with a dark timber eave. North-east of it lies the star circle: a
# round floor of dark stone in clean rings with a compass star of lapis and brass (waxed cut
# copper) and a few glowing stars set flush in it, ringed by rough standing stones that each carry
# a candle. Not a portal: nothing stands on edge over the circle and nothing spans it - the sky
# above its centre stays open, because that is where the Voyager rises and leaves as a shooting
# star. The whole look grows with the level: a hedge wizard's two-storey tower at level 1, the
# jettied timber storey at 2, the balcony with its brass telescope, dormers and the alchemy shed at
# 3, the stair turret with its bridge and an oriel at 4, and at 5 the showpiece with the library
# wing and the observation deck. Levels 1-2 are overworld materials only; from level 3 a few End
# accents appear (end rods among the stars of the circle, a purpur tile in the shed).
WT_P = {
    "roof": "minecraft:warped_planks",
    "roof_stairs": "minecraft:warped_stairs",
    "roof_slab": "minecraft:warped_slab",
    "eave": "minecraft:dark_oak_planks",
    "eave_stairs": "minecraft:dark_oak_stairs",
    "eave_slab": "minecraft:dark_oak_slab",
    "post": "minecraft:stripped_dark_oak_log[axis=y]",
    "beam": "minecraft:dark_oak_planks",
    "infill": "minecraft:calcite",
    "floor": "minecraft:spruce_planks",
    "fence": "minecraft:dark_oak_fence",
    "door": "minecraft:spruce_door",
    "shutter": "minecraft:spruce_trapdoor",
    "trim": "minecraft:stone_brick_stairs",
    "sill": "minecraft:stone_brick_slab",
    "plinth": "minecraft:cobblestone_stairs",
    "plinth2": "minecraft:mossy_cobblestone_stairs",
    "lawn": "minecraft:grass_block[snowy=false]",
    "soil": "minecraft:coarse_dirt",
    "rim": "minecraft:deepslate_tiles",
    "field": "minecraft:polished_blackstone",
    "brass": "minecraft:waxed_cut_copper",
    "blue": "minecraft:lapis_block",
    "star": "minecraft:glowstone",
    "pole": "minecraft:sea_lantern",
}
WT_PITCH = 5            # one storey: a floor and four blocks of room
CANDLE_UNLIT = "minecraft:candle[candles=3,lit=false,waterlogged=false]"   # the code lights these
CANDLE_DECOR = "minecraft:candle[candles={n},lit=true,waterlogged=false]"
CHAIN = "minecraft:chain[axis=y,waterlogged=false]"
DIRS = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}
OPPOSITE = {"north": "south", "south": "north", "east": "west", "west": "east"}


def _noise(x, y, z, salt=0):
    """A fixed pseudo-random 0..99 per block, so the weathering is the same on every build."""
    h = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ (salt * 40503)
    h &= 0xFFFFFFFF
    h = (((h >> 16) ^ h) * 0x45D9F3B) & 0xFFFFFFFF
    h = (((h >> 16) ^ h) * 0x45D9F3B) & 0xFFFFFFFF
    return ((h >> 16) ^ h) % 100


def _stone(x, y, z):
    """The tower's wall: stone bricks with a sparing mix of mossy, cracked and tuff bricks
    (texture, not noise), the moss thicker near the ground."""
    v = _noise(x, y, z)
    moss = 12 if y < 6 else 5
    if v < moss:
        return "minecraft:mossy_stone_bricks"
    if v < moss + 6:
        return "minecraft:cracked_stone_bricks"
    if v < moss + 9:
        return "minecraft:tuff_bricks"
    return "minecraft:stone_bricks"


def _cobble(x, y, z):
    return "minecraft:mossy_cobblestone" if _noise(x, y, z, 3) < 40 else "minecraft:cobblestone"


def _paving(x, z):
    v = _noise(x, 1, z, 2)
    return ("minecraft:mossy_stone_bricks" if v < 22 else "minecraft:cracked_stone_bricks" if v < 32
            else "minecraft:cobblestone" if v < 45 else "minecraft:stone_bricks")


def _ring(cx, cz, r, inner):
    """Cells (x, z) of the ring inner < d <= r round (cx, cz)."""
    cells = []
    for x in range(int(math.floor(cx - r)) - 1, int(math.ceil(cx + r)) + 2):
        for z in range(int(math.floor(cz - r)) - 1, int(math.ceil(cz + r)) + 2):
            if inner < math.hypot(x - cx, z - cz) <= r:
                cells.append((x, z))
    return cells


def _toward(cx, cz, x, z):
    """Facing of a stair on a ring whose high side looks at the axis (a roof or a corbel)."""
    dx, dz = x - cx, z - cz
    return ("west" if dx > 0 else "east") if abs(dx) >= abs(dz) else ("north" if dz > 0 else "south")


def _line(x0, z0, x1, z1):
    """Cells of a thin (8-connected) line, ends included."""
    n = max(abs(x1 - x0), abs(z1 - z0))
    return [(round(x0 + (x1 - x0) * i / n), round(z0 + (z1 - z0) * i / n)) for i in range(n + 1)] if n else [(x0, z0)]


def _piers(cx, cz, r):
    """The eight ring cells at the compass points (posts of a timber frame)."""
    return {(cx + round(math.cos(a * math.pi / 4) * (r - 0.5)), cz + round(math.sin(a * math.pi / 4) * (r - 0.5)))
            for a in range(8)}


def _perp(d):
    return "east" if d in ("north", "south") else "south"


def _trapdoor(facing, open_=True, half="bottom"):
    return (f"{WT_P['shutter']}[facing={facing},half={half},open={'true' if open_ else 'false'},"
            f"powered=false,waterlogged=false]")


# ---------------------------------------------------------------- finishing passes
_NOT_FULL = ("_stairs", "_slab", "_wall", "_fence", "_pane", "iron_bars", "candle", "ladder", "lantern", "_door",
             "trapdoor", "end_rod", "chain", "lectern", "enchanting", "cauldron", "brewing", "amethyst_cluster",
             "lightning_rod", "potted", "flower_pot", "carpet", "vine", "leaves", "fern", "berry", "mushroom",
             "flower", "allium", "bluet", "lily", "campfire", "rack", "blockhut", "pumpkin", "_button", "torch")


def _full(b):
    if not b:
        return False
    name = b.split("[")[0]
    return not any(w in name for w in _NOT_FULL)


def _stair_props(b):
    name, rest = b.split("[", 1)
    props = dict(kv.split("=") for kv in rest[:-1].split(","))
    return name, props


def shape_stairs(s):
    """Give every stair the corner shape Minecraft gives it next to its neighbours, so roofs and
    corbel rings turn their corners cleanly (the game would reshape them on the first update)."""
    stairs_at = {p: _stair_props(b) for p, b in s.blocks.items() if b.split("[")[0].endswith("_stairs")}
    cw = {"north": "east", "east": "south", "south": "west", "west": "north"}
    ccw = {v: k for k, v in cw.items()}
    for (x, y, z), (name, pr) in stairs_at.items():
        f, half = pr["facing"], pr["half"]

        def nb(direction):
            dx, dz = DIRS[direction]
            return stairs_at.get((x + dx, y, z + dz))

        def can_take(direction):
            o = nb(direction)
            return o is None or o[1]["facing"] != f or o[1]["half"] != half
        shape = "straight"
        front = nb(f)
        back = nb(OPPOSITE[f])
        if front and front[1]["half"] == half and front[1]["facing"] not in (f, OPPOSITE[f]) \
                and can_take(OPPOSITE[front[1]["facing"]]):
            shape = "outer_left" if front[1]["facing"] == ccw[f] else "outer_right"
        elif back and back[1]["half"] == half and back[1]["facing"] not in (f, OPPOSITE[f]) \
                and can_take(back[1]["facing"]):
            shape = "inner_left" if back[1]["facing"] == ccw[f] else "inner_right"
        s.blocks[(x, y, z)] = f"{name}[facing={f},half={half},shape={shape},waterlogged=false]"


def connect_all(s):
    """Join fences, walls and panes to their neighbours the way the game draws them."""
    for (x, y, z), b in list(s.blocks.items()):
        name = b.split("[")[0]
        kind = ("fence" if name.endswith("_fence") else "wall" if name.endswith("_wall")
                else "pane" if name.endswith("_pane") else None)
        if kind is None:
            continue
        sides = {}
        for d, (dx, dz) in DIRS.items():
            o = s.get(x + dx, y, z + dz)
            oname = (o or "").split("[")[0]
            if kind == "fence":
                ok = oname.endswith("_fence") or oname.endswith("_fence_gate") or _full(o)
            elif kind == "wall":
                ok = oname.endswith("_wall") or oname.endswith("_fence_gate") or oname.endswith("_pane") or _full(o)
            else:
                ok = oname.endswith("_pane") or oname.endswith("_wall") or _full(o)
            sides[d] = ok
        if kind == "wall":
            straight = (sides["north"] and sides["south"] and not sides["east"] and not sides["west"]) or \
                       (sides["east"] and sides["west"] and not sides["north"] and not sides["south"])
            up = not straight or s.get(x, y + 1, z) is not None
            props = {d: ("low" if v else "none") for d, v in sides.items()}
            props["up"] = "true" if up else "false"
            props["waterlogged"] = "false"
            s.blocks[(x, y, z)] = name + "[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]"
        else:
            s.blocks[(x, y, z)] = connected(name, *[d for d, v in sides.items() if v])


# ---------------------------------------------------------------- the hat
def wt_hat(s, cx, cz, top, rt, H, lean=(0.0, 0.0), brim=2.0, finial=True, eave_lanterns=0):
    """A witch's hat of warped planks on a ring wall of radius `rt` whose top course is `top`:
    a dark timber eave on corbels under a flat brim `brim` blocks wide, then a steep concave cone -
    wide at the brim, quickly narrowing, then a long thin point that leans by `lean` (dx, dz) at
    the tip - and a finial of amethyst and a lightning rod. Hollow inside, so the top room rises
    into it. Returns the y of the lowest solid block of the point (a chain can hang from it)."""
    p = WT_P
    for x, z in _ring(cx, cz, rt + 1.0, rt):            # corbels under the eave
        s.set(x, top, z, stairs(p["eave_stairs"], _toward(cx, cz, x, z), "top"))
    for x, z in _ring(cx, cz, rt + brim, rt + 1.0):     # the eave board
        s.set(x, top, z, slab(p["eave_slab"], "top"))
    # the radius of every layer: the brim, then a concave curve down to a needle
    r1 = rt - 0.8                       # the cone starts inside the wall: a flat brim round it
    radii = [rt + brim]
    for h in range(1, H + 1):
        t = (h - 1) / max(1, H - 1)
        radii.append(0.45 + (r1 - 0.45) * (1.0 - t) ** 1.55)
    radii.append(0.0)

    def centre(h):
        k = max(0.0, (h - 0.45 * H) / (0.55 * H)) ** 2.0
        return cx + lean[0] * k, cz + lean[1] * k
    core = None
    for h in range(H + 1):
        y = top + 1 + h
        ox, oz = centre(h)
        nx, nz = centre(h + 1)
        rr, nxt = radii[h], radii[h + 1]
        shift = math.hypot(nx - ox, nz - oz)
        inner = min(rr - 1.3, nxt - 1.0 - shift)
        cells = _ring(ox, oz, max(rr, 0.5), inner) or [(round(ox), round(oz))]
        for x, z in cells:
            e = math.hypot(x - nx, z - nz) - nxt
            if rr <= 1.0 or e <= 0.1:
                b = p["roof"]
            elif e > 1.1:
                b = slab(p["roof_slab"])
            else:
                b = stairs(p["roof_stairs"], _toward(ox, oz, x, z))
            s.set(x, y, z, b)
        if rr < 1.6:
            core = y if core is None else core
            s.set(round(ox), y, round(oz), p["roof"])
        if (round(nx), round(nz)) != (round(ox), round(oz)) and h < H:
            s.set(round(nx), y, round(nz), p["roof"])          # the point steps aside: keep it joined
    tx, tz = (round(v) for v in centre(H))
    ty = top + 1 + H
    s.set(tx, ty, tz, p["roof"])
    if finial == "rod":
        s.set(tx, ty + 1, tz, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    elif finial:
        s.set(tx, ty + 1, tz, "minecraft:amethyst_block")
        s.set(tx, ty + 2, tz, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    # lanterns on chains under the eave
    for k in range(eave_lanterns):
        a = math.pi / 4 + k * 2 * math.pi / eave_lanterns
        x, z = cx + round(math.cos(a) * (rt + 1.2)), cz + round(math.sin(a) * (rt + 1.2))
        if s.get(x, top, z) and s.get(x, top - 1, z) is None and s.get(x, top - 2, z) is None:
            s.set(x, top - 1, z, CHAIN)
            s.set(x, top - 2, z, lantern(hanging=True))
    return core if core is not None else ty


def wt_dormer(s, cx, cz, top, rt, d):
    """A gabled dormer window in the hat, facing `d`."""
    p = WT_P
    (dx, dz), pp = DIRS[d], _perp(d)
    px, pz = DIRS[pp]
    k0 = int(rt) + 1
    for k in range(int(rt) - 2, k0 + 1):
        bx, bz = cx + dx * k, cz + dz * k
        front = k == k0
        for o in (-1, 0, 1):
            x, z = bx + px * o, bz + pz * o
            for y in (top + 1, top + 2):
                if o == 0:
                    s.set(x, y, z, connected("minecraft:glass_pane", pp, OPPOSITE[pp]) if front else None)
                else:
                    s.set(x, y, z, p["post"] if front else p["roof"])
            if o == 0:
                s.set(x, top + 3, z, p["roof"])
                s.set(x, top + 4, z, slab(p["roof_slab"]))
            else:
                face = OPPOSITE[pp] if o > 0 else pp
                s.set(x, top + 3, z, stairs(p["roof_stairs"], face))
    s.set(cx + dx * (k0 + 1), top + 1, cz + dz * (k0 + 1), slab(p["eave_slab"], "top"))


# ---------------------------------------------------------------- the tower
def wt_tower(s, cx, cz, r, storeys, level, jetty, skip=(), study_glass=("blue", "yellow")):
    """The round tower: a cobble base course on a battered plinth, weathered stone brick walls
    with string courses on corbels between the storeys, windows with depth (a sill, a hood and
    open shutters), and with `jetty` a top storey jettied out on corbels as a timber frame (dark
    posts and beams, pale calcite infill). `skip` holds (storey, direction) pairs that get no
    window (doors, a ladder, a bridge). Returns (top, floors, rt): the eave course, the floor
    heights and the radius of the top storey's wall."""
    p = WT_P
    top = 1 + storeys * WT_PITCH
    floors = [1 + k * WT_PITCH for k in range(storeys)]
    jy = floors[-1] if jetty else top
    rt = r + 1.0 if jetty else r
    ir = int(r)
    for x, z in _ring(cx, cz, r + 1.0, -1.0):
        s.set(x, 1, z, _cobble(x, 1, z))
    for x, z in _ring(cx, cz, r - 1.0, -1.0):
        s.set(x, 1, z, p["floor"])
    wall = _ring(cx, cz, r, r - 1.0)
    for y in range(2, jy):
        for x, z in wall:
            s.set(x, y, z, _cobble(x, y, z) if y <= 3 else _stone(x, y, z))
    # the plinth: a sloped course of cobble stairs (on a cobble course from level 3), open in front
    # of the two doors
    for x, z in _ring(cx, cz, r + 1.0, r):
        if abs(x - cx) <= 2 and abs(z - cz) > r - 1:
            continue
        y = 3 if level >= 3 else 2
        if level >= 3:
            s.set(x, 2, z, _cobble(x, 2, z))
        s.set(x, y, z, stairs(p["plinth2"] if _noise(x, y, z, 5) < 40 else p["plinth"], _toward(cx, cz, x, z)))
    # floors, string courses on corbels outside each, the jetty's corbels under the top storey
    for fy in floors[1:]:
        s.disc(cx, cz, fy, r - 1.0, p["floor"])
        for x, z in _ring(cx, cz, r + 1.0, r):
            s.set(x, fy, z, stairs(p["trim"], _toward(cx, cz, x, z), "top"))
        if fy == jy:
            for x, z in wall:
                s.set(x, fy, z, p["beam"])
    # the jettied storey
    if jetty:
        jring = _ring(cx, cz, rt, r)
        posts = _piers(cx, cz, rt)
        for y in range(jy + 1, top):
            for x, z in jring:
                if (x, z) in posts:
                    b = p["post"]
                elif y in (jy + 1, top - 1):
                    b = p["beam"]
                else:
                    b = p["infill"]
                s.set(x, y, z, b)
    # windows
    for k, fy in enumerate(floors):
        jet = jetty and fy == jy
        for d, (dx, dz) in DIRS.items():
            if (k, d) in skip:
                continue
            pp = _perp(d)
            px, pz = DIRS[pp]
            if jet:
                out = int(rt)
                for o in (-1, 1):
                    wx, wz = cx + dx * out + px * o, cz + dz * out + pz * o
                    if (wx, wz) not in _ring(cx, cz, rt, r):
                        continue
                    for wy in (fy + 2, fy + 3):
                        s.set(wx, wy, wz, connected("minecraft:glass_pane", pp, OPPOSITE[pp]))
                    s.set(wx + dx, fy + 1, wz + dz, slab(p["eave_slab"], "top"))
                    if _noise(wx, fy, wz, 21) < 70:
                        s.set(wx + dx, fy + 2, wz + dz, "minecraft:potted_" + ("red_tulip", "allium", "fern",
                                                                               "blue_orchid")[_noise(wx, fy, wz, 22) % 4])
                continue
            wx, wz = cx + dx * ir, cz + dz * ir
            ox, oz = wx + dx, wz + dz
            for i, wy in enumerate((fy + 2, fy + 3)):
                glass = "minecraft:glass_pane"
                if k == 0:
                    glass = f"minecraft:{study_glass[i]}_stained_glass_pane"
                s.set(wx, wy, wz, connected(glass, pp, OPPOSITE[pp]))
            s.set(ox, fy + 1, oz, slab(p["sill"], "top"))
            s.set(ox, fy + 4, oz, stairs(p["trim"], OPPOSITE[d]))
            for o in (-1, 1):
                sx, sz = ox + px * o, oz + pz * o
                if _full(s.get(sx - dx, fy + 2, sz - dz)) and _full(s.get(sx - dx, fy + 3, sz - dz)):
                    for wy in (fy + 2, fy + 3):
                        s.set(sx, wy, sz, _trapdoor(d))
    # the eave: a timber wall plate under the hat
    for x, z in _ring(cx, cz, rt, rt - 1.0):
        s.set(x, top, z, p["beam"])
    return top, floors, rt


def wt_doors(s, cx, cz, r, level):
    """The south door under a gabled porch with a lantern, the north door to the circle under a
    stone hood."""
    p = WT_P
    ir = int(r)
    sz_ = cz + ir
    s.set(cx, 2, sz_, door(p["door"], "south", "lower"))
    s.set(cx, 3, sz_, door(p["door"], "south", "upper"))
    for x in range(cx - 2, cx + 3):
        for z in (sz_ + 1, sz_ + 2):
            s.set(x, 1, z, _paving(x, z))
            for y in range(2, 5):
                if s.get(x, y, z) and z == sz_ + 1:
                    s.set(x, y, z, None)
    for x in (cx - 2, cx + 2):
        for y in (2, 3, 4):
            s.set(x, y, sz_ + 2, p["post"])
    for z in (sz_ + 1, sz_ + 2, sz_ + 3):
        s.set(cx - 2, 5, z, stairs(p["roof_stairs"], "east"))
        s.set(cx + 2, 5, z, stairs(p["roof_stairs"], "west"))
        s.set(cx - 1, 5, z, p["roof"] if z < sz_ + 3 else stairs(p["roof_stairs"], "east"))
        s.set(cx + 1, 5, z, p["roof"] if z < sz_ + 3 else stairs(p["roof_stairs"], "west"))
        s.set(cx, 5, z, p["roof"])
        s.set(cx - 1, 6, z, stairs(p["roof_stairs"], "east"))
        s.set(cx + 1, 6, z, stairs(p["roof_stairs"], "west"))
        s.set(cx, 6, z, p["roof"])
        s.set(cx, 7, z, slab(p["roof_slab"]))
    for x in (cx - 1, cx, cx + 1):
        s.set(x, 4, sz_ + 2, p["beam"])
    s.set(cx, 4, sz_ + 1, lantern(hanging=True))
    s.set(cx + 1, 2, sz_ + 1, "minecraft:potted_red_mushroom" if level < 3 else "minecraft:potted_fern")
    s.set(cx - 1, 2, sz_ + 1, "minecraft:barrel[facing=up,open=false]")
    s.set(cx - 1, 3, sz_ + 1, "minecraft:potted_blue_orchid")
    # the north door
    nz = cz - ir
    s.set(cx, 2, nz, door(p["door"], "north", "lower"))
    s.set(cx, 3, nz, door(p["door"], "north", "upper"))
    for x in (cx - 1, cx, cx + 1):
        s.set(x, 4, nz - 1, stairs(p["trim"], "south"))
    s.set(cx + 1, 3, nz - 1, lantern(hanging=True))


# ---------------------------------------------------------------- inside
def _inner_cells(s, cx, cz, r, y, keep=()):
    """Free floor cells against the inside of the wall (not in front of a door or opening)."""
    cells = []
    for x, z in _ring(cx, cz, r - 1.0, r - 2.0):
        if (x, z) in keep or s.get(x, y, z) is not None or s.get(x, y + 1, z) is not None:
            continue
        if not _full(s.get(x, y - 1, z)):
            continue
        ok = False
        for dx, dz in DIRS.values():
            n = s.get(x + dx, y, z + dz) or ""
            if math.hypot(x + dx - cx, z + dz - cz) > r - 1.0:
                if not n or "door" in n or "pane" in n:
                    ok = False
                    break
                ok = True
        if ok:
            cells.append((x, z))
    cells.sort(key=lambda c: math.atan2(c[1] - cz, c[0] - cx))
    return cells


def _furnish(s, cells, y, items):
    """Put `items` (block states; a tuple stacks blocks) on `cells` in order. Returns the rest."""
    i = 0
    for item in items:
        if i >= len(cells):
            raise ValueError("no room for " + str(item))
        x, z = cells[i]
        i += 1
        for k, b in enumerate(item if isinstance(item, tuple) else (item,)):
            s.set(x, y + k, z, b)
    return cells[i:]


def wt_interior(s, cx, cz, r, rt, floors, top, level, racks, ladder_x, keep=()):
    """The rooms: the study with the hut block, a workroom with the brewing stand, a map room, a
    library under the hat (in the jettied storey, whose wall is at `rt`); a ladder up the inside of
    the west wall, a lantern in every room. Returns the racks that found no room here."""
    ir = int(r)
    shelf = "minecraft:bookshelf"
    # the ladder up the west wall (it passes through every floor)
    for y in range(2, floors[-1] + 1):
        s.set(ladder_x, y, cz, ladder("east"))
    # the study: the hut block against the north wall beside the door to the circle
    hx, hz = WT_HUT
    s.set_anchor(hx, 2, hz, HUT)
    # the cells in front of the two doors and at the foot of the ladder stay free
    keep = set(keep) | {(cx, cz - ir + 1), (cx, cz + ir - 1), (ladder_x + 1, cz), (ladder_x, cz)}
    cells = _inner_cells(s, cx, cz, r, 2, keep)
    study_racks = min(racks, 2)
    items = [RACK] * study_racks + [(shelf, CANDLE_DECOR.format(n=2)), "minecraft:lectern[facing=north,has_book=true,powered=false]",
                                    (shelf, shelf), "minecraft:barrel[facing=up,open=false]"]
    cells = [c for c in cells if c != (hx, hz)]
    # racks first, from the south-west round to the hut, then shelves, a lectern and a barrel
    _furnish(s, cells[::-1], 2, items[: min(len(items), len(cells))])
    rest = racks - study_racks
    roles = []
    n = len(floors)
    for k in range(1, n):
        if k == n - 1:
            roles.append("library")
        elif k == 1:
            roles.append("workroom")
        else:
            roles.append("maproom")
    for k, role in zip(range(1, n), roles):
        fy = floors[k]
        cells = _inner_cells(s, cx, cz, rt if k == n - 1 else r, fy + 1, keep)
        if role == "workroom":
            items = ["minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]",
                     "minecraft:cauldron", ("minecraft:barrel[facing=up,open=false]", CANDLE_DECOR.format(n=3)),
                     (shelf, "minecraft:potted_brown_mushroom")]
            if rest > 0:
                items.insert(1, RACK)
                rest -= 1
            items.append("minecraft:barrel[facing=up,open=false]")
            _furnish(s, cells[::2], fy + 1, items[: len(cells[::2])])
        elif role == "maproom":
            items = ["minecraft:cartography_table", "minecraft:lectern[facing=north,has_book=true,powered=false]",
                     (shelf, CANDLE_DECOR.format(n=2)), (shelf, shelf), "minecraft:barrel[facing=up,open=false]"]
            _furnish(s, cells[1::2], fy + 1, items[: len(cells[1::2])])
        else:
            for x, z in cells:
                s.set(x, fy + 1, z, shelf)
                if _noise(x, fy, z, 7) < 45:
                    s.set(x, fy + 2, z, shelf)
                elif _noise(x, fy, z, 8) < 55:
                    s.set(x, fy + 2, z, CANDLE_DECOR.format(n=1 + _noise(x, fy, z, 9) % 3))
            if level >= 2:   # diamonds and obsidian: from level 2, as on the End Gate
                s.set(cx + 1, fy + 1, cz, "minecraft:enchanting_table")
            else:
                s.set(cx + 1, fy + 1, cz, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]")
                s.set(cx + 1, fy + 1, cz + 1, "minecraft:cauldron")
            s.set(cx, fy + 1, cz + 1, "minecraft:lectern[facing=north,has_book=true,powered=false]")
    # light: a lantern on a chain in every room, the top one from the hat's point
    for k in range(len(floors) - 1):
        s.set(cx, floors[k + 1] - 1, cz, lantern(hanging=True))
    return rest


def wt_balcony(s, cx, cz, r, fy, level, deck=False):
    """A timber balcony on the north face on corbels, with a railing, lanterns under it, a door
    out from the room and a brass telescope trained north over the circle."""
    p = WT_P
    depth = 3.0 if deck else 2.0
    span = math.radians(68 if deck else 48)
    cells = [(x, z) for x, z in _ring(cx, cz, r + depth, r)
             if abs(math.atan2(x - cx, -(z - cz))) <= span]
    rail = []
    for x, z in cells:
        s.set(x, fy, z, p["beam"])
        if math.hypot(x - cx, z - cz) > r + depth - 1.0 or abs(math.atan2(x - cx, -(z - cz))) > span - 0.2:
            rail.append((x, z))
        elif math.hypot(x - cx, z - cz) <= r + 1.0:
            s.set(x, fy - 1, z, stairs(p["trim"], _toward(cx, cz, x, z), "top"))
    for x, z in rail:
        s.set(x, fy + 1, z, p["fence"])
        if _noise(x, fy, z, 9) < 30 and s.get(x, fy - 1, z) is None:
            s.set(x, fy - 1, z, lantern(hanging=True))
    nz = cz - int(r)
    s.set(cx, fy + 1, nz, door(p["door"], "north", "lower"))
    s.set(cx, fy + 2, nz, door(p["door"], "north", "upper"))
    # the telescope: a dark tripod post, a copper tube pointing north, an eyepiece
    tx, tz = cx + (2 if deck else 1), cz - int(r) - (2 if deck else 1)
    s.set(tx, fy + 1, tz, p["fence"])
    s.set(tx, fy + 2, tz, "minecraft:waxed_cut_copper_slab[type=top,waterlogged=false]")
    s.set(tx, fy + 2, tz - 1, "minecraft:lightning_rod[facing=north,powered=false,waterlogged=false]")
    s.set(tx, fy + 2, tz + 1, "minecraft:lightning_rod[facing=south,powered=false,waterlogged=false]")
    if deck:   # a second, smaller glass and a star chart on a lectern
        s.set(cx - 2, fy + 1, cz - int(r) - 2, "minecraft:lectern[facing=north,has_book=true,powered=false]")
        s.set(cx - 3, fy + 1, cz - int(r) - 1, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")


def wt_oriel(s, cx, cz, r, fy):
    """A corbelled bay window on the south face of a storey, with its own little teal roof."""
    p = WT_P
    wz = cz + int(r)
    oz = wz + 1
    for x in range(cx - 2, cx + 3):
        s.set(x, fy, oz, p["beam"])
        s.set(x, fy - 1, oz, stairs(p["trim"], "north", "top"))
        for y in range(fy + 1, fy + 4):
            if abs(x - cx) == 2:
                s.set(x, y, oz, p["post"])
            else:
                s.set(x, y, oz, connected("minecraft:glass_pane", "east", "west") if y > fy + 1 else p["beam"])
        s.set(x, fy + 4, oz, stairs(p["roof_stairs"], "north"))
        s.set(x, fy + 4, oz + 1, slab(p["roof_slab"]))
    s.set(cx, fy - 2, oz, stairs(p["trim"], "north", "top"))
    for x in range(cx - 1, cx + 2):
        for y in range(fy + 1, fy + 4):
            s.set(x, y, wz, None)                      # the bay opens into the room
        s.set(x, fy + 4, wz, _stone(x, fy + 4, wz))


def wt_turret(s, tx, tz, top, bridge_y, level, east_door=False):
    """A round stair turret with its own small hat: a ladder inside, a door to the yard, a
    doorway onto the bridge at `bridge_y`, and an open lookout under the hat."""
    p = WT_P
    r = 2.5
    for x, z in _ring(tx, tz, r, -1.0):
        s.set(x, 1, z, _cobble(x, 1, z))
    for x, z in _ring(tx, tz, r - 1.0, -1.0):
        s.set(x, 1, z, p["floor"])
    ring = _ring(tx, tz, r, r - 1.0)
    for y in range(2, top):
        for x, z in ring:
            s.set(x, y, z, _cobble(x, y, z) if y <= 3 else _stone(x, y, z))
    for y in range(2, top):
        s.set(tx, y, tz - 1, ladder("south"))
    s.disc(tx, tz, bridge_y, r - 1.0, p["floor"])
    s.set(tx, bridge_y, tz - 1, ladder("south"))
    s.set(tx, 2, tz + 2, door(p["door"], "south", "lower"))
    s.set(tx, 3, tz + 2, door(p["door"], "south", "upper"))
    if east_door:
        s.set(tx + 2, 2, tz, door(p["door"], "east", "lower"))
        s.set(tx + 2, 3, tz, door(p["door"], "east", "upper"))
    for y in (bridge_y + 1, bridge_y + 2):
        s.set(tx - 2, y, tz, None)
    for y in range(6, top - 3, 5):          # slit windows with sills
        for d in ("south", "east") if not east_door else ("south",):
            dx, dz = DIRS[d]
            pp = _perp(d)
            s.set(tx + dx * 2, y, tz + dz * 2, connected("minecraft:glass_pane", pp, OPPOSITE[pp]))
            s.set(tx + dx * 3, y - 1, tz + dz * 3, slab(p["sill"], "top"))
    for y in (bridge_y, top - 5):
        for x, z in _ring(tx, tz, r + 1.0, r):
            if s.get(x, y, z) is None:
                s.set(x, y, z, stairs(p["trim"], _toward(tx, tz, x, z), "top"))
    _vines(s, tx, tz, r, 4, 9, 33, share=30)
    # the lookout: a floor with a hatch, four posts and the hat on them
    s.disc(tx, tz, top, r, p["beam"])
    s.set(tx, top, tz - 1, ladder("south"))
    s.set(tx, top - 1, tz - 1, ladder("south"))
    for x, z in _ring(tx, tz, r + 1.0, r):
        s.set(x, top, z, stairs(p["trim"], _toward(tx, tz, x, z), "top"))
    for y in (top + 1, top + 2):
        for x, z in ring:
            if (x - tx, z - tz) in ((2, 1), (-2, -1), (1, -2), (-1, 2)):
                s.set(x, y, z, p["post"])
            elif abs(x - tx) == 2 or abs(z - tz) == 2:
                s.set(x, y, z, p["fence"] if y == top + 1 else None)
    for x, z in ring:
        s.set(x, top + 3, z, p["beam"])
    wt_hat(s, tx, tz, top + 3, r, 7, lean=(0.0, -0.7), brim=1.5, finial="rod")


def wt_bridge(s, x0, x1, z, y):
    """A short timber bridge with a railing between the tower and the turret, on corbels."""
    p = WT_P
    for x in range(x0, x1 + 1):
        s.set(x, y, z, p["beam"])
        for side in (z - 1, z + 1):                    # a railing, posts and a little teal roof
            s.set(x, y, side, slab(p["eave_slab"], "top"))
            s.set(x, y + 1, side, p["fence"])
            s.set(x, y + 2, side, p["fence"] if x in (x0, x1) else None)
            s.set(x, y + 3, side, stairs(p["roof_stairs"], "north" if side > z else "south"))
        s.set(x, y + 3, z, p["roof"])
        s.set(x, y + 4, z, slab(p["roof_slab"]))
    s.set(x0, y - 1, z, stairs(p["trim"], "west", "top"))
    s.set(x1, y - 1, z, stairs(p["trim"], "east", "top"))
    s.set(x0 - 1, y + 1, z, door(p["door"], "east", "lower"))
    s.set(x0 - 1, y + 2, z, door(p["door"], "east", "upper"))


# ---------------------------------------------------------------- outbuildings
def _timber_walls(s, x0, z0, x1, z1, y0, heights):
    """Walls of a small timber-framed building: a cobble sill course, dark posts at the corners
    and every third block, calcite between. `heights(x, z)` is the top of the wall there."""
    p = WT_P
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x not in (x0, x1) and z not in (z0, z1):
                continue
            h = heights(x, z)
            for y in range(y0, h + 1):
                corner = x in (x0, x1) and z in (z0, z1)
                post = corner or ((x - x0) % 3 == 0 and z in (z0, z1)) or ((z - z0) % 3 == 0 and x in (x0, x1))
                if y == y0:
                    b = _cobble(x, y, z)
                elif post:
                    b = p["post"]
                elif y == h:
                    b = p["beam"]
                else:
                    b = p["infill"]
                s.set(x, y, z, b)


def wt_shed(s, x0, z0, x1, z1, level, racks=1):
    """The alchemy shed: a lean-to of timber and calcite under a teal roof that falls to the
    south in half-block steps, a cobble chimney with a smoking campfire, a door in the south wall
    and the brewing inside."""
    p = WT_P
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 1, z, p["floor"] if x0 < x < x1 and z0 < z < z1 else _cobble(x, 1, z))
    hn = 2 * 7 + 1                       # the roof's height at the north eave, in half blocks

    def roof(z):                         # (y of the roof slab, whether it is a top slab)
        hh = hn - (z - (z0 - 1))
        return (hh - 1) // 2, hh % 2 == 0
    _timber_walls(s, x0, z0, x1, z1, 2, lambda x, z: roof(z)[0] - 1)
    for z in range(z0 - 1, z1 + 2):
        y, upper = roof(z)
        for x in range(x0 - 1, x1 + 2):
            wall = x0 <= x <= x1 and z0 <= z <= z1 and (x in (x0, x1) or z in (z0, z1))
            s.set(x, y, z, p["roof"] if wall and upper else slab(p["roof_slab"], "top" if upper else "bottom"))
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    s.set(mx, 2, z1, door(p["door"], "south", "lower"))
    s.set(mx, 3, z1, door(p["door"], "south", "upper"))
    for x in (x0, x1):
        dx = -1 if x == x0 else 1
        d = "west" if x == x0 else "east"
        s.set(x, 3, mz, connected("minecraft:glass_pane", "north", "south"))
        for o in (-1, 1):
            s.set(x + dx, 3, mz + o, _trapdoor(d))
    s.set(mx - 1, 2, z1 + 1, "minecraft:potted_allium")
    # the chimney with a campfire for the smoke
    chx, chz = x1 - 1, z0 - 1
    top = roof(chz)[0] + 2
    for y in range(1, top):
        s.set(chx, y, chz, _cobble(chx, y, chz))
    s.set(chx, top, chz, "minecraft:campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    # inside: the alchemist's bench
    inside = [(x, z) for x in range(x0 + 1, x1) for z in range(z0 + 1, z1)]
    edge = [c for c in inside if (c[0] in (x0 + 1, x1 - 1) or c[1] == z0 + 1) and abs(c[0] - mx) + abs(c[1] - (z1 - 1)) > 1]
    edge.sort(key=lambda c: (c[1], c[0]))
    items = ["minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=true]", "minecraft:cauldron",
             ("minecraft:barrel[facing=up,open=false]", lantern())] + [RACK] * racks \
        + [("minecraft:bookshelf", "minecraft:potted_brown_mushroom"), ("minecraft:barrel[facing=up,open=false]",
                                                                        CANDLE_DECOR.format(n=2))]
    _furnish(s, edge, 2, items[: len(edge)])
    if level >= 3:
        s.set(mx, 1, mz, "minecraft:purpur_block")      # a souvenir tile from the End


def wt_wing(s, x0, z0, x1, z1, level, racks):
    """The library wing: a cobble and timber hall under a gabled teal roof that runs east-west,
    shelves along the walls, racks, a reading lectern and lanterns on chains."""
    p = WT_P
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            s.set(x, 1, z, p["floor"] if x0 < x < x1 and z0 < z < z1 else _cobble(x, 1, z))
    eave = 7
    mid = (z0 + z1) / 2.0

    def wall_top(x, z):
        if x in (x0, x1):                         # the gable ends rise under the roof
            return eave + int(min(z - z0, z1 - z)) - 1
        return eave - 1
    _timber_walls(s, x0, z0, x1, z1, 2, wall_top)
    for y in (2, 3):
        s.set(x0, y, WT_TURRET[1], None)              # the doorway from the stair turret
    for z in range(z0 - 1, z1 + 2):
        k = int(min(z - (z0 - 1), (z1 + 1) - z))
        y = eave - 1 + k
        for x in range(x0 - 1, x1 + 2):
            if z < mid - 0.6:
                s.set(x, y, z, stairs(p["roof_stairs"], "south"))
            elif z > mid + 0.6:
                s.set(x, y, z, stairs(p["roof_stairs"], "north"))
            else:
                s.set(x, y, z, slab(p["roof_slab"]))
        if z0 <= z <= z1:                         # corbels under the eaves of the gable ends
            for x in (x0 - 1, x1 + 1):
                s.set(x, y - 1, z, stairs(p["eave_stairs"], "east" if x < x0 else "west", "top"))
    # the gable ends filled up to the roof, a two-light window in each
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            k = int(min(z - (z0 - 1), (z1 + 1) - z))
            if x in (x0, x1) and s.get(x, eave - 1 + k, z) is None:
                s.set(x, eave - 1 + k, z, p["infill"])
    mz = int(mid)
    for x in (x0, x1):
        s.set(x, eave + 1, mz, connected("minecraft:glass_pane", "north", "south"))
        s.set(x, eave + 1, mz + 1, connected("minecraft:glass_pane", "north", "south"))
    windows = range(x0 + 2, x1 - 1, 3)
    for x in windows:
        for z, d in ((z1, "south"), (z0, "north")):
            dz = 1 if d == "south" else -1
            for y in (3, 4):
                s.set(x, y, z, connected("minecraft:glass_pane", "east", "west"))
            for o in (-1, 1):
                if _full(s.get(x + o, 3, z)) and _full(s.get(x + o, 4, z)):
                    s.set(x + o, 3, z + dz, _trapdoor(d))
                    s.set(x + o, 4, z + dz, _trapdoor(d))
    # inside: shelves along the long walls, racks at the ends, a lectern, lanterns
    inside = [(x, z) for x in range(x0 + 1, x1) for z in (z0 + 1, z1 - 1)]
    for x, z in inside:
        if x == x0 + 1 or x in windows:          # the doorway from the turret, the windows
            continue
        s.set(x, 2, z, "minecraft:bookshelf")
        s.set(x, 3, z, "minecraft:bookshelf" if _noise(x, 3, z, 4) < 60 else CANDLE_DECOR.format(n=2))
    for k in range(racks):
        s.set(x1 - 1, 2, z0 + 2 + k, RACK)
    s.set((x0 + x1) // 2, 2, mz, "minecraft:lectern[facing=west,has_book=true,powered=false]")
    ridge = eave - 1 + int(min(mz - (z0 - 1), (z1 + 1) - mz))
    for x in range(x0 + 2, x1 - 1, 3):
        for y in range(eave, ridge):
            s.set(x, y, mz, CHAIN)
        s.set(x, eave - 1, mz, lantern(hanging=True))


# ---------------------------------------------------------------- the star circle
# Constellation points: (angle in degrees from east, the level a star first shines at, whether it
# is an end rod from level 3). The stars lie in the dark band between the brass ring and the rim.
WT_STARS = [
    (20, 1, False), (160, 1, False), (290, 1, False),
    (235, 2, False),
    (110, 3, True), (335, 3, False),
    (70, 4, False), (200, 4, True),
    (45, 5, False), (135, 5, False), (217, 5, True), (312, 5, False),
]
WT_RING = {1: 3, 2: 3, 3: 2.5, 4: 3, 5: 4}     # the radius of the brass ring round the compass star


def _thin_ring(cx, cz, rho):
    """The cells of a thin closed ring of radius `rho` round (cx, cz): one block wide, its steps
    touching at the corners, the way a circle is drawn in blocks."""
    band = set(_ring(cx, cz, rho + 0.3, rho - 0.5))
    # a cell with a neighbour in x and one in z is the outer corner of a step: the ring holds
    # without it, so it goes, and the ring stays one block wide
    return {(x, z) for x, z in band
            if not ({(x - 1, z), (x + 1, z)} & band and {(x, z - 1), (x, z + 1)} & band)}


def star_circle(s, cx, cz, R, level, n_stones, stone_h, entry):
    """The star circle, a compass rose in a night sky, in clean rings from the middle out: the pole
    star (the Voyager stands on it), a lapis compass star of eight points (four long ones that reach
    out to the rim, four short ones in to the ring), a thin brass ring round it, polished blackstone
    with a handful of glowing stars set flush in it, and from level 2 a rim of deepslate tiles (on
    level 1 the brass ring is the rim). Round the edge stand rough standing stones, each with a carved face and an
    unlit candle on top. `entry` is the angle the path comes in from: the stones leave a gap there.
    Every star of WT_STARS up to this level must find a place, or the design fails."""
    p = WT_P
    rho = WT_RING[level]
    ring = _thin_ring(cx, cz, rho)
    floor = {}
    for x, z in _ring(cx, cz, R, -1.0):
        d = math.hypot(x - cx, z - cz)
        if R >= 4.5 and d > R - 1.0:
            b = p["rim"]
        elif (x, z) in ring:
            b = p["brass"]
        else:
            b = p["field"]
        floor[(x, z)] = b
    # the compass star: four long lapis points out to the rim, four short ones in to the ring
    lc = int(R - 1.0) if R >= 4.5 else int(R)
    for dx, dz in DIRS.values():
        for t in range(1, lc + 1):
            floor[(cx + dx * t, cz + dz * t)] = p["blue"]
    for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        t = 1
        while (cx + sx * t, cz + sz * t) not in ring and math.hypot(t, t) < rho:
            floor[(cx + sx * t, cz + sz * t)] = p["blue"]
            t += 1
    floor[(cx, cz)] = p["pole"]
    # where the standing stones will stand: each one cell on the rim, its shoulder beside it
    rr = R - 0.5
    stones = []
    for k in range(n_stones):
        a = entry + (k + 0.5) * 2 * math.pi / n_stones
        x, z = cx + round(math.cos(a) * rr), cz + round(math.sin(a) * rr)
        if abs(math.cos(a)) >= abs(math.sin(a)):
            ox, oz = (1 if math.cos(a) > 0 else -1), 0
        else:
            ox, oz = 0, (1 if math.sin(a) > 0 else -1)
        tx, tz = (-oz, ox) if k % 2 else (oz, -ox)                    # along the rim
        stones.append((k, x, z, ox, oz, tx, tz))
    under = {(x + i * tx, z + i * tz) for _, x, z, _, _, tx, tz in stones for i in (-1, 0, 1)}
    # the stars, in the dark band outside the ring (inside it on the small circles), never beside
    # another star nor, where there is room, beside a lapis point or the brass
    roomy = R - 1.0 > rho + 0.5                  # a dark band between the ring and the rim
    reach = (rho + 0.5 + R - 1.0) / 2 if roomy else rho - 1.0
    rods = []
    for ang, lv, rod_ in WT_STARS:
        if lv > level:
            continue
        a = math.radians(ang)
        fx, fz = cx + math.cos(a) * reach, cz + math.sin(a) * reach

        def alone(c):
            if floor.get(c) != p["field"] or math.hypot(c[0] - cx, c[1] - cz) < 2.0 or c in under:
                return False
            if roomy and any(floor.get((c[0] + i, c[1] + j)) in (p["blue"], p["brass"]) for i, j in DIRS.values()):
                return False
            return not any(floor.get((c[0] + i, c[1] + j)) == p["star"] for i in (-1, 0, 1) for j in (-1, 0, 1))
        near = sorted(((round(fx) + i, round(fz) + j) for i in range(-2, 3) for j in range(-2, 3)),
                      key=lambda c: math.hypot(c[0] - fx, c[1] - fz))
        x, z = next((c for c in near if alone(c)), (None, None))
        if x is None:
            raise ValueError(f"wizardtower{level}: no room for the star at {ang} degrees")
        floor[(x, z)] = p["star"]
        if rod_ and level >= 3:
            rods.append((x, z))
    for (x, z), b in floor.items():
        s.set(x, 1, z, b)
    for x, z in rods:
        s.set(x, 2, z, rod("up"))
    s.tag(cx, 1, cz, "circle")
    s.tag(cx, 2, cz, "departure")
    # the standing stones: rough monoliths of tuff and deepslate, broad at the foot where they are
    # tall, their tops cut on a slant, a carved block at eye height, moss at the feet
    carved = ("minecraft:chiseled_tuff_bricks", "minecraft:chiseled_deepslate", "minecraft:chiseled_stone_bricks",
              "minecraft:chiseled_tuff")
    placed = []
    for k, x, z, ox, oz, tx, tz in stones:
        h = max(2, stone_h + (0, 1, -1, 1, 0, -1, 1, 0, 0, 1, -1, 0)[k % 12])
        top = 1 + h

        def rough(px, py, pz):
            v = _noise(px, py, pz, 4)
            return "minecraft:tuff" if v < 55 else "minecraft:cobbled_deepslate" if v < 85 else "minecraft:andesite"
        for y in range(2, top + 1):
            if y == 2:
                b = "minecraft:mossy_cobblestone" if _noise(x, y, z, 6) < 55 else "minecraft:cobbled_deepslate"
            elif y == min(top, 3 if h <= 3 else 4):
                b = carved[k % len(carved)]
            else:
                b = rough(x, y, z)
            s.set(x, y, z, b)
        s.set(x, top + 1, z, CANDLE_UNLIT)
        s.tag(x, top + 1, z, "candle")
        # the broad shoulder beside it, one or two lower, its top on a slant
        if h >= 3 and floor.get((x + tx, z + tz)):
            sh = top - (1 if h >= 5 else 2)
            for y in range(2, sh + 1):
                s.set(x + tx, y, z + tz, "minecraft:mossy_cobblestone" if y == 2 else rough(x + tx, y, z + tz))
            s.set(x + tx, sh + 1, z + tz, stairs("minecraft:tuff_stairs", OPPOSITE[_dir_of(tx, tz)]))
        mx, mz = x + ox, z + oz
        if s.get(mx, 1, mz) == p["lawn"] and s.get(mx, 2, mz) is None:
            s.set(mx, 2, mz, "minecraft:moss_carpet")
        if level >= 3 and s.get(x - tx, 2, z - tz) is None and floor.get((x - tx, z - tz)) == p["rim"]:
            s.set(x - tx, 2, z - tz, "minecraft:amethyst_cluster[facing=up,waterlogged=false]")
        placed.append((x, z))
    if level >= 3:      # End accents: end rods on the rim in every other gap (never the path's)
        for k in range(1, n_stones, 2):
            a = entry + k * 2 * math.pi / n_stones
            x, z = cx + round(math.cos(a) * rr), cz + round(math.sin(a) * rr)
            if floor.get((x, z)) == p["rim"] and s.get(x, 2, z) is None:
                s.set(x, 2, z, rod("up"))
    return placed


def _dir_of(dx, dz):
    for d, v in DIRS.items():
        if v == (dx, dz):
            return d
    raise ValueError((dx, dz))


# ---------------------------------------------------------------- the yard
def wt_yard(s, x0, z0, x1, z1, gate_x, level):
    """The walled garden: a lawn inside a low dry-stone wall of mossy cobble with moss on its top,
    lantern posts at the corners and beside the gate in the south wall."""
    p = WT_P
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            s.set(x, 1, z, p["lawn"])
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x not in (x0, x1) and z not in (z0, z1):
                continue
            s.set(x, 1, z, _cobble(x, 1, z))
            v = _noise(x, 2, z, 12)
            s.set(x, 2, z, "minecraft:mossy_cobblestone" if v < 45 else "minecraft:cobblestone" if v < 85
                  else "minecraft:mossy_stone_bricks")
            if _noise(x, 3, z, 13) < 30:
                s.set(x, 3, z, "minecraft:moss_carpet")
    for x in (gate_x - 1, gate_x, gate_x + 1):
        for y in (2, 3):
            s.set(x, y, z1, None)
        s.set(x, 1, z1, _paving(x, z1))
    s.set(gate_x, 2, z1, "minecraft:spruce_fence_gate[facing=south,in_wall=false,open=false,powered=false]")
    posts = [(x0, z0), (x1, z0), (x0, z1), (x1, z1), (gate_x - 1, z1), (gate_x + 1, z1)]
    for x, z in posts:
        s.set(x, 2, z, "minecraft:cobblestone")
        s.set(x, 3, z, "minecraft:mossy_cobblestone_wall")
        s.set(x, 4, z, lantern())


def lamp_post(s, x, z, h=2):
    s.set(x, 1, z, "minecraft:cobblestone")
    for y in range(2, 2 + h):
        s.set(x, y, z, WT_P["fence"])
    s.set(x, 2 + h, z, lantern())


def _lawn(s, x, z):
    return s.get(x, 1, z) == WT_P["lawn"] and all(s.get(x, y, z) is None for y in (2, 3, 4))


def wt_path(s, cells, wide=False):
    """Flagstones on the lawn along `cells` (never over anything built)."""
    for x, z in cells:
        for ox, oz in ((0, 0), (1, 0), (0, 1)) if wide else ((0, 0),):
            if s.get(x + ox, 1, z + oz) == WT_P["lawn"]:
                s.set(x + ox, 1, z + oz, _paving(x + ox, z + oz))
                if s.get(x + ox, 2, z + oz) == "minecraft:moss_carpet":
                    s.set(x + ox, 2, z + oz, None)


def herb_bed(s, x0, z0, x1, z1):
    """A bed of herbs and flowers on coarse soil."""
    plants = ("minecraft:fern", "minecraft:allium", "minecraft:cornflower", "minecraft:azure_bluet",
              "minecraft:lily_of_the_valley", "minecraft:sweet_berry_bush[age=3]", "minecraft:fern", "minecraft:oxeye_daisy")
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if not _lawn(s, x, z):
                continue
            s.set(x, 1, z, WT_P["soil"])
            if _noise(x, 2, z, 14) < 80:
                s.set(x, 2, z, plants[_noise(x, 2, z, 15) % len(plants)])


def gnarled_tree(s, x, z, h, lean, leaves="minecraft:oak_leaves"):
    """A small built tree: a crooked dark oak trunk that steps aside once, a round crown of
    persistent leaves with blossom in it."""
    lx, lz = lean
    for y in range(2, 2 + h // 2):
        s.set(x, y, z, "minecraft:dark_oak_log[axis=y]")
    yb = 2 + h // 2
    s.set(x + lx, yb - 1, z + lz, f"minecraft:dark_oak_log[axis={'x' if lx else 'z'}]")
    for y in range(yb, 2 + h):
        s.set(x + lx, y, z + lz, "minecraft:dark_oak_log[axis=y]")
    s.set(x - lz, yb - 1, z + lx, f"minecraft:dark_oak_log[axis={'z' if lx else 'x'}]")   # a branch
    cx, cz, cy = x + lx, z + lz, 1 + h
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            for dy in range(-1, 3):
                d = math.sqrt(dx * dx + dz * dz + (dy * 1.4) ** 2)
                if d <= 2.7 - (0.4 if _noise(cx + dx, cy + dy, cz + dz, 16) < 30 else 0):
                    pos = (cx + dx, cy + dy, cz + dz)
                    if pos[1] >= 3 and s.get(*pos) is None:
                        kind = "minecraft:flowering_azalea_leaves" if _noise(*pos, 17) < 22 else leaves
                        s.set(*pos, f"{kind}[distance=1,persistent=true,waterlogged=false]")
    if _lawn(s, x, z + 1):
        s.set(x, 2, z + 1, "minecraft:moss_carpet")


def _vines(s, cx, cz, r, y0, y1, salt, share=18):
    """Vines on the tower wall, more on the shady north side."""
    for x, z in _ring(cx, cz, r + 1.0, r):
        d = _toward(cx, cz, x, z)
        dx, dz = DIRS[d]
        north = z < cz
        if _noise(x, 0, z, salt) >= (share * 2 if north else share):
            continue
        run = 2 + _noise(x, 1, z, salt) % 4
        for y in range(y1, max(y0, y1 - run), -1):
            if s.get(x, y, z) is None and _full(s.get(x + dx, y, z + dz)):
                s.set(x, y, z, f"minecraft:vine[east={'true' if d == 'east' else 'false'},north={'true' if d == 'north' else 'false'},"
                               f"south={'true' if d == 'south' else 'false'},up=false,west={'true' if d == 'west' else 'false'}]")
            else:
                break


# Per level: the tower (centre, radius, storeys, jettied top, hat height), the star circle (centre,
# radius, stones and their height), the racks and the yard (x0, z0, x1, z1).
WT_LEVELS = {
    1: dict(tower=(-6, 1), r=3.5, storeys=2, jetty=False, hat=11, circle=(2, -6), R=3.5, stones=4, stone_h=3,
            racks=2, yard=(-11, -11, 7, 7), brim=1.5),
    2: dict(tower=(-6, 1), r=3.5, storeys=3, jetty=True, hat=12, circle=(3, -7), R=4.5, stones=6, stone_h=3,
            racks=3, yard=(-13, -13, 9, 9)),
    3: dict(tower=(-6, 2), r=4.5, storeys=3, jetty=True, hat=14, circle=(4, -7), R=5.5, stones=8, stone_h=4,
            racks=4, yard=(-14, -14, 13, 10)),
    4: dict(tower=(-6, 2), r=4.5, storeys=4, jetty=True, hat=14, circle=(4, -8), R=6.5, stones=10, stone_h=4,
            racks=4, yard=(-15, -15, 13, 11)),
    5: dict(tower=(-7, 3), r=5.5, storeys=5, jetty=True, hat=13, circle=(5, -8), R=7.5, stones=12, stone_h=5,
            racks=5, yard=(-15, -16, 14, 11)),
}
WT_HUT = (-5, -1)       # every level's hut block (x, z): the levels line up without a shift
WT_TURRET = (5, 5)      # the stair turret from level 4
WT_SHED = (8, 3, 12, 8)
WT_WING = (8, 2, 13, 9)


def _wizardtower(level):
    c = WT_LEVELS[level]
    s = Structure(f"wizardtower{level}")
    cx, cz = c["tower"]
    r, storeys = c["r"], c["storeys"]
    ccx, ccz = c["circle"]
    R = c["R"]
    yx0, yz0, yx1, yz1 = c["yard"]
    ir = int(r)
    wt_yard(s, yx0, yz0, yx1, yz1, cx, level)
    door_n = (cx, cz - ir - 1)
    entry = math.atan2(door_n[1] - ccz, door_n[0] - ccx)
    star_circle(s, ccx, ccz, R, level, c["stones"], c["stone_h"], entry)
    floors_ = [1 + k * WT_PITCH for k in range(storeys)]
    bridge_y = floors_[2] if level >= 4 else None
    balcony_k = storeys - 2 if level >= 3 else None
    skip = {(0, "north"), (0, "south")} | {(k, "west") for k in range(storeys - (1 if c["jetty"] else 0))}
    if balcony_k is not None:
        skip.add((balcony_k, "north"))
    if bridge_y is not None:
        skip.add((2, "east"))
    if level >= 4:
        skip.add((2, "south"))
    top, floors, rt = wt_tower(s, cx, cz, r, storeys, level, c["jetty"], skip)
    wt_doors(s, cx, cz, r, level)
    if balcony_k is not None:
        wt_balcony(s, cx, cz, r, floors[balcony_k], level, deck=level >= 5)
    if level >= 4:
        wt_oriel(s, cx, cz, r, floors[2])
    # the hat: dormers from level 3, lanterns on chains under its eave from level 2
    lean = (1.2, 0.4) if level >= 2 else (0.9, 0.0)
    core = wt_hat(s, cx, cz, top, rt, c["hat"], lean=lean, brim=c.get("brim", 2.0),
                  eave_lanterns=0 if level < 2 else 4)
    if level >= 3:
        for d in ("south", "east", "west"):
            wt_dormer(s, cx, cz, top, rt, d)
    for y in range(top, core):
        s.set(cx, y, cz, CHAIN)
    s.set(cx, top - 1, cz, lantern(hanging=True))
    keep = set()
    if bridge_y is not None:
        keep |= {(cx + ir - 1, WT_TURRET[1])}
    rest = wt_interior(s, cx, cz, r, rt, floors, top, level, c["racks"], cx - ir + 1, keep)
    # the outbuildings
    if level in (3, 4):
        wt_shed(s, *WT_SHED, level, racks=rest)
        rest = 0
    if level >= 5:
        wt_wing(s, *WT_WING, level, racks=rest)
        rest = 0
    if level >= 4:
        tx, tz = WT_TURRET
        wt_turret(s, tx, tz, bridge_y + 9, bridge_y, level, east_door=level >= 5)
        wt_bridge(s, cx + int(math.sqrt(r * r - (tz - cz) ** 2)) + 1, tx - 3, tz, bridge_y)
    if rest:
        raise ValueError(f"{rest} racks found no room")
    # paths: south gate to the porch, the north door to the circle, the porch to the shed
    wt_path(s, [(cx, z) for z in range(cz + ir + 3, yz1)], wide=level >= 3)
    ex, ez = ccx + round(math.cos(entry) * (R + 0.5)), ccz + round(math.sin(entry) * (R + 0.5))
    wt_path(s, _line(door_n[0], door_n[1], door_n[0], ez) + _line(door_n[0], ez, ex, ez), wide=level >= 3)
    if level in (3, 4):
        sx, sz = (WT_SHED[0] + WT_SHED[2]) // 2, WT_SHED[3] + 1
        wt_path(s, [(x, sz) for x in range(cx + 3, sx + 1)] + ([(WT_TURRET[0], WT_TURRET[1] + 3)] if level >= 4 else []))
    # the garden
    wt_garden(s, level, c)
    _vines(s, cx, cz, r, 4, 4 + 2 * level, 31)
    # the foundation course under everything that stands on the ground (not under the lawn)
    for (x, y, z), b in list(s.blocks.items()):
        if y == 1 and b not in (WT_P["lawn"], WT_P["soil"]):
            s.set(x, 0, z, FOUNDATION)
    shape_stairs(s)
    connect_all(s)
    return s


def wt_garden(s, level, c):
    """Herb beds, pumpkins, a built tree or two, lantern posts and flower pots, growing with the
    level."""
    yx0, yz0, yx1, yz1 = c["yard"]
    cx, cz = c["tower"]
    # a herb bed east of the porch from level 1, a second one north-west from level 3
    herb_bed(s, cx + 4, yz1 - 3, cx + 7, yz1 - 2)
    if level >= 3:
        herb_bed(s, yx0 + 2, yz0 + 2, yx0 + 5, yz0 + 3)
    if level >= 4:
        herb_bed(s, yx0 + 2, yz0 + 5, yx0 + 3, yz0 + 8)
    # pumpkins by the wall
    for i, (x, z) in enumerate([(yx1 - 1, yz1 - 1), (yx1 - 2, yz1 - 1), (yx1 - 1, yz1 - 2)][: 1 + min(level, 2)]):
        if _lawn(s, x, z):
            s.set(x, 2, z, "minecraft:pumpkin" if i else "minecraft:carved_pumpkin[facing=west]")
    # the trees
    if level >= 2:
        gnarled_tree(s, yx0 + 2, cz - 5, 5 + min(level, 4), (1, 0))
    if level >= 4:
        gnarled_tree(s, yx0 + 3, yz1 - 3, 6, (0, -1), "minecraft:dark_oak_leaves")
    # lantern posts along the path to the circle
    if level >= 2:
        lamp_post(s, cx + 2, cz - int(c["r"]) - 3)
    # the witch's cauldron over a campfire, out in the garden
    kx, kz = cx + 7, yz1 - 5
    if _lawn(s, kx, kz):
        s.set(kx, 1, kz, "minecraft:cobblestone")
        s.set(kx, 2, kz, "minecraft:campfire[facing=south,lit=true,signal_fire=false,waterlogged=false]")
        s.set(kx, 3, kz, "minecraft:cauldron")
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if _lawn(s, kx + dx, kz + dz):
                s.set(kx + dx, 1, kz + dz, _paving(kx + dx, kz + dz))
        if _lawn(s, kx + 1, kz + 1):
            s.set(kx + 1, 2, kz + 1, "minecraft:barrel[facing=up,open=false]")
    # wild flowers and moss in the lawn, a few by the walls
    wild = ("minecraft:azure_bluet", "minecraft:lily_of_the_valley", "minecraft:fern", "minecraft:cornflower",
            "minecraft:oxeye_daisy", "minecraft:short_grass", "minecraft:short_grass", "minecraft:fern")
    for x in range(yx0 + 1, yx1):
        for z in range(yz0 + 1, yz1):
            if not _lawn(s, x, z):
                continue
            near_path = any(s.get(x + dx, 1, z + dz) not in (WT_P["lawn"], WT_P["soil"], None)
                            and "grass" not in (s.get(x + dx, 1, z + dz) or "")
                            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            by_wall = x in (yx0 + 1, yx1 - 1) or z in (yz0 + 1, yz1 - 1)
            v = _noise(x, 2, z, 41)
            if v < (14 if by_wall else 5) and not (near_path and not by_wall):
                s.set(x, 2, z, wild[_noise(x, 2, z, 42) % len(wild)])
            elif v > 93 and by_wall:
                s.set(x, 2, z, "minecraft:moss_carpet")
    # potted mushrooms and flowers on the yard wall
    for i, (x, z) in enumerate([(yx0, yz0 + 4), (yx1, yz0 + 6), (yx0 + 5, yz1), (yx1 - 6, yz0)][: 1 + level]):
        if s.get(x, 2, z) and s.get(x, 3, z) in (None, "minecraft:moss_carpet"):
            s.set(x, 3, z, ("minecraft:potted_red_mushroom", "minecraft:potted_azure_bluet",
                            "minecraft:potted_brown_mushroom", "minecraft:potted_cornflower", "minecraft:potted_fern")[i % 5])


def wizardtower(level):
    return _named(_wizardtower(level), "Wizard's Tower")


def _named(s, name):
    """Structurize shows the looks as alternatives of one 'Departure Point' entry in the
    build tool and labels each alternative with the 'name=' tag on the anchor block."""
    s.tag(*s.anchor, "name=" + name)
    connect_chorus(s)
    return s


def launchpad(level):
    return _named(_launchpad(level), "Launchpad")


def endgate(level):
    return _named(_endgate(level), "End Gate")


if __name__ == "__main__":
    for lv in range(1, 6):
        for fn in (launchpad, endgate, wizardtower):
            st = fn(lv)
            print(st.name, st.size(), len(st.blocks), "anchor", st.anchor, "tags", st.tags)
