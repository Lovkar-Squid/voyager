# Voyager - "The Wizard's Tower": build plan

A third look for the Departure Point, next to the Launchpad and the End Gate: a medieval wizard's
tower with a star circle in its yard. The Voyager does not walk through a portal here. The runes
round the circle wake one by one, the Voyager rises off the floor in a spiral of glyphs and leaves
for the End as a shooting star; a falling star brings them home. While a Voyager is away, the
candles round the circle burn.

## Owner decisions (29 Nov 2026) - binding

1. **Scope:** the Departure Point only (the Observatory and the Photo Booth keep their five looks).
2. **The look:** a wizard's tower: a stone tower with a pointed roof and a study, medieval and
   magical. The Voyager leaves from a circle in the yard. With every level the tower grows and the
   circle gets richer.
3. **Not the old portal:** "it must not look like the earlier portal, it must be something new and
   cool". No ring, no arch with a film in it, no glass "portal" panes, no purple vortex. Nothing in
   the building or in the effects may read as the End Gate in other colours.
4. **How the Voyager leaves: the shooting star.** The runes light up one after another, the Voyager
   floats up above the circle in a spiral of magic glyphs and flies off into the sky along an arc as a
   shooting star. They come back as a falling star that lands in the circle with a wave of sparks.
5. **Away sign:** the candles round the circle light at departure and burn for as long as a Voyager
   of this building is in the End; they go out when the Voyager is back.

Names: the look is the **Wizard's Tower**; its blueprints are `wizardtower1.blueprint` ...
`wizardtower5.blueprint`; the circle is the **star circle**.

## What exists (read before building)

- `tools/designs.py` describes the Launchpad and the End Gate as voxel structures (`launchpad(level)`,
  `endgate(level)`), `tools/voxel.py` is the structure DSL and the `.blueprint` writer,
  `tools/build_pack.py` writes the pack and is the test suite of the buildings (unknown block ids,
  unattached blocks, floating blocks, a walkable departure point, a blueprint round trip).
  `BUILDING.md` describes the tools.
- Conventions of every Departure Point design (the docstring of `designs.py`): the front is SOUTH
  (+z); the study with the hut block (`voyager:blockhutvoyager[facing=north]`, the anchor) stands at
  the south edge and the pad, gate or circle lies north of it; y=0 is the foundation course
  (`structurize:blocksolidsubstitution`), the yard surface is y=1 and people walk on y=2.
- One footprint for every level of every look: `BOX = ((-15, 0, -16), (14, 43, 11))` in
  `build_pack.py`, with each look's levels 1-4 shifted so their hut block sits where level 5's does
  (`aligned`). **The box must not change** (colonies already built it), so every level of the new
  look, once aligned, lies inside it.
- Blueprint tags are how the code finds places: `departure` (the cell the Voyager stands in to
  leave; MineColonies walks the worker to a walkable cell right next to it at the same height),
  `rocket` (Launchpad), `gate` and `portal` (End Gate).
- `BuildingVoyager.isEndGate()` tells the looks apart by the `gate` tag or the blueprint path, and
  `getSchematicName()` returns `endgate` or `launchpad` from it: that name is what MineColonies loads
  for the next level. `EntityAIWorkVoyager` branches on `isEndGate()` for the departure and arrival
  shows (`fx/Effects.java`), for the look's name and for `TripStory`.

## Tooling (outside the repository, on the build PC)

- Blueprints: `VOYAGER_LIBS=D:/Claude/voyager-libs MC_ASSETS_JAR=client-1.21.1-20240808.144430-extra.jar python tools/build_pack.py`
  (plain `python`, not `python -I`: nbtlib lives in the user site). Prints `ALL OK` when every gate
  passes. Today it rewrites all ten existing blueprints with other gzip header bytes although their
  content is unchanged (checked: the decoded NBT is identical).
- Renders with real block textures, in a windowless Blender (about half a minute each):
  `python tools/export_all.py <name>` from `tools/`, then
  `RENDER_NAME=<name> MC_JAR=D:/Claude/voyager-libs/client-1.21.1-20240808.144430-extra.jar MC_TEX_DIR=D:/Claude/voyager-040/repo/tools/out/tex "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b --factory-startup --python tools/blender_render.py`
  writes `tools/out/shots/<name>.png` (`RENDER_ANGLE`, `RENDER_PITCH`, `RENDER_SUFFIX` in the
  script's header). `tools/out/` is git-ignored. `tools/isorender.py` and `tools/floorplan.py` are
  the quick flat previews.
- Build: `powershell -NoProfile -ExecutionPolicy Bypass -File D:/Claude/voyager-040/build-voyager.ps1`
  (plain javac + jar; writes `voyager-<version>.jar` in the repo root, git-ignored).
- Headless dedicated server ("rig"): `powershell -NoProfile -ExecutionPolicy Bypass -File D:/Claude/voyager-040/run-rigtest.ps1 -Name <probe> [-Mode <word>] [-TimeoutSec <s>]`.
  Read the header of `run-rigtest.ps1` for the probe layout. A probe logs
  `[<probe>] CHECK <what>: OK|FAIL <detail>` lines and finally `[<probe>] RESULT <probe>: PASS|FAIL`.
  One run at a time. Existing probes: `rigboot`, `configcheck`, `trophycheck`, `expedition`
  (modes `loop`, `dragon`, `lost`, `wounded`, `wounded-gate`).
- Sounds are synthesized by `tools/gen_sounds.py` (numpy/scipy, then `ffmpeg` to ogg; ffmpeg is
  installed). No stock or downloaded sounds.

## Chunk T1 - The Wizard's Tower, five levels (blueprints)

Builder: Opus (voxel geometry of five levels that must pass the float, attachment and walk gates and
stay inside one fixed box: tricky algorithms). Rigor normal. Visible.

**Goal.** `designs.wizardtower(level)` for levels 1-5, written by `build_pack.py` to
`resources/blueprints/voyager/voyager/expedition/wizardtower1-5.blueprint`, with renders of every
level for the owner's approval.

**The design brief.**

- *The tower* stands at the south edge and holds the study with the hut block on its ground floor,
  the door in its south face. A stone tower with a pointed roof: it must read as a wizard's tower
  at a glance, at every level, from the south and from the yard. It grows with the level: taller,
  more floors, and from level 3 things a wizard would add (a balcony, an oriel, a second turret, a
  lookout under the roof, hanging lanterns, a library floor). Level 5 is the showpiece and may use
  most of the box's height (y up to 43).
- *The star circle* lies north of the tower: a round floor laid as a star map (a dark stone floor
  with a few bright "stars" and thin lines between them), ringed by standing rune stones, each with
  a candle on top. The Voyager stands at its centre to leave. It grows too: more and taller stones,
  a wider floor, a richer map; from level 3 the stones may carry capstones or end rods.
- *Not a portal* (owner decision 3): no ring standing on edge, no arch spanning the circle, no
  stained-glass panes or any other "film", nothing the eye reads as a gate to walk through. The
  space above the centre of the circle stays open to the sky, at least 12 blocks straight up and
  toward the north, because that is where the Voyager rises and the star flies.
- *Palette:* medieval stone and timber (stone bricks, cobblestone, mossy and cracked variants,
  deepslate, spruce or dark oak), a pointed roof, candles, lanterns, bookshelves, lecterns, a few
  amethyst accents. Levels 1-2 use overworld materials only (the Voyager has not been anywhere
  yet); from level 3 End materials may appear as accents (end rods, end stone bricks, a little
  purpur), the way the End Gate changes its palette at 3. Purple and magenta must not dominate:
  those are the End Gate's colours. No concrete, quartz, iron blocks or other modern-looking
  blocks. Vanilla blocks only (no Domum Ornamentum: this pack "works with every colony style").
- *Materials a colony can afford:* about the block count of the other looks (level 1 about 1,400
  blocks with its foundation, level 5 at most about 4,700).
- *Inside:* the hut block is reached from the door on foot; at least as many racks
  (`minecolonies:blockminecoloniesrack`) as the same level of the End Gate; upper floors are reached
  by ladders or stairs that pass the attachment gate; the rooms are lit.

**Tags (the contract with chunk T2).**

- `departure`: exactly one, the air cell at the centre of the star circle where the Voyager stands;
  a walkable cell next to it at the same height, and the hut reachable from it (the existing
  `walkable_departure` gate).
- `circle`: exactly one, the floor block directly under the `departure` cell. This tag is what makes
  the building a Wizard's Tower for the code.
- `candle`: on every candle that stands on a rune stone round the circle, at least four per level.
  Each is one vanilla candle block (any colour, `candles=1..4`), written unlit
  (`lit=false,waterlogged=false`); the code lights them. Candles elsewhere in the building are
  decoration and carry no tag (they may be lit).
- No `gate`, `portal` or `rocket` tag.

**Tool changes.**

- `build_pack.py` builds the third look with every existing gate, plus: the float gate applies to
  the tower (nothing hangs in the air), the three tags above are checked (counts, `circle` under
  `departure`, every `candle` an unlit candle block that stands on a solid block), every block of
  every aligned level lies inside `BOX`, and the column above the `departure` cell is free for 12
  blocks. `BOX` itself and the ten existing designs do not change.
- `build_pack.py` leaves a blueprint file untouched when its decoded content is unchanged, so a
  rebuild does not dirty the ten existing blueprints (their bytes in git stay as they are).
- `pack.json`'s description (written by `build_pack.py`) names the third look: "... comes as a
  Launchpad with a rocket, as an End Gate or as a Wizard's Tower with a star circle; ...".
- `export_all.py` knows the new look. `BUILDING.md`: the table and the text name the third look and
  `blender_render.py`.

**Renders.** For each level a real-texture render from the south-east (the front) and one from the
north-west (the circle side), saved as `tools/out/shots/wizardtower<N>.png` and
`wizardtower<N>-back.png`. Look at every render yourself (the Read tool shows images) and rework
what looks wrong (proportions, flat walls, a roof that reads as a blob, a circle that reads as a
pad): at least two look-and-fix passes before you call a level done. List the ten files as the
chunk's screenshots.

**Done when.**

- `python tools/build_pack.py` (with the two environment variables above) prints `ALL OK` and lists
  fifteen blueprints;
- straight after it `git diff --exit-code --stat -- resources/blueprints` is clean (nothing but the
  committed files, and a rebuild changes none of them);
- the build passes and `run-rigtest.ps1 -Name rigboot` passes;
- the ten renders exist and show a wizard's tower and a star circle at every level.

**Out of scope.** Java code, lang files, sounds, the README and the changelog (chunk T2). The
Observatory and Photo Booth tools.

## Chunk T2 - The third look in the code: the shooting star

Builder: Opus (the worker AI's departure and arrival state machine with its restart and
interruption cases, and block state the building owns across saves: core models). Rigor normal.
Depends on T1.

**Goal.** A Departure Point built from `wizardtower*.blueprint` is a Wizard's Tower: it upgrades
to the next `wizardtower` level, its Voyager leaves and returns with the shooting-star show, its
candles burn while a Voyager is away, and every text names it correctly. The Launchpad and the End
Gate behave exactly as before.

**Requirements.**

- *Look.* One place decides the look (`LAUNCHPAD`, `END_GATE`, `WIZARD_TOWER`): the `gate` tag or
  the `circle` tag when the building stands, else the blueprint path (`endgate`, `wizardtower`),
  else Launchpad. `getSchematicName()` returns `wizardtower` for the tower. Every `isEndGate()`
  branch in the code is revisited: the tower has no rocket (never "the rocket is away", no stash),
  and no gate lights.
- *Departure show* (`Effects`, server side, particles and sounds only, like the existing shows):
  1. the runes wake: the tagged candles light one after another in order round the circle, each
     with a stream of enchanting glyphs toward the Voyager;
  2. the Voyager really rises: the citizen entity floats up about 3 blocks above the circle,
     slowly, inside a tightening spiral of glyphs;
  3. the Voyager vanishes in a burst of sparks and a bright star streaks up and away along an arc
     (it bends from steep to shallow, away from the tower, and is seen from far like the End Gate's
     beam), leaving a fading trail.
  The show hands the Voyager over to the journey at its vanish tick the way the End Gate does. It
  must look like neither the gate's vortex and beam nor the rocket's exhaust.
- *Arrival show:* a falling star comes down the mirrored arc and lands in the circle; a ring of
  sparks runs out along the floor to the rune stones and the candles go out as it passes; the
  Voyager appears above the circle and floats down to the floor, then walks home as today (also
  when they come back wounded with permanent death off).
- *Levitation is safe:* whatever is changed on the citizen to lift them (gravity, movement,
  navigation) is restored when the show ends and also when it cannot end normally: the server
  stops mid-show, the citizen dies or is removed, the building is destroyed or the chunk unloads.
  A citizen never stays floating, frozen or without gravity.
- *Candles:* lit while any Voyager of the building is away (the building's existing "crew away"
  notion), out otherwise. The colony tick repairs the state after a restart, a missed show, a
  builder's upgrade or a player who lit or snuffed one by hand. While a build or upgrade order is
  open the code leaves the candles alone. Only blocks that are candles at a `candle` tag are ever
  touched.
- *Ambient:* a light idle shimmer over the circle (a few glyph motes; stronger while the candles
  burn), run from the colony tick like the gate's, only while the building stands and is loaded.
- *Sounds:* three new synthesized sounds from `tools/gen_sounds.py` with their own events and
  subtitles: the runes waking ("Rune circle wakes"), the star leaving ("A star takes flight"), the
  star landing ("A star falls home"). The six existing `.ogg` files stay byte-identical.
- *Texts:* the look's name is "Wizard's Tower" wherever the code names a look (chat, logs,
  `TripStory` with a new `com.voyager.story.look.wizard_tower`); the building description and the
  "can't get to the departure point" line name the third look; `README.md` describes it next to
  the other two; `docs/CHANGELOG.md` gets a `0.4.1 (unreleased)` section; the version in
  `neoforge.mods.toml` becomes `0.4.1`.
- *Probes.*
  - `towerpaste` (new): pastes `wizardtower1` to `wizardtower5` through Structurize the way the
    `expedition` probe pastes its pad, and checks for each: the blueprint is in the Voyager pack,
    the hut block is at the anchor and registers a Departure Point whose look is the Wizard's
    Tower and whose schematic name is `wizardtower`, one `departure` and one `circle` location,
    four or more `candle` locations that hold unlit candles, and no air where the blueprint names
    a block.
  - `expedition -Mode tower` (new): one complete trip from a level-5 Wizard's Tower: the candles
    light during the departure show and all burn while the Voyager is away, the Voyager was lifted
    at least 2 blocks before vanishing, the trip completes, the arrival show runs, the Voyager is
    back on the floor with gravity, the candles are out, and the trip's story carries the look
    `wizard_tower`.
  - `expedition -Mode wounded-tower` (new): permanent death off, the Voyager is driven back and
    comes home wounded through the star circle (the End Gate's wounded run, at the tower).

**Done when.** The build passes and these pass on the rig: `rigboot`, `towerpaste`,
`expedition -Mode tower`, `expedition -Mode wounded-tower`, and as regressions
`expedition -Mode loop`, `expedition -Mode wounded-gate`, `trophycheck`, `configcheck`
(the expedition runs with `-TimeoutSec 1500`). `python -I tools/check_trophies.py` prints OK.

**Out of scope.** The blueprints and the Python design tools (T1). The Observatory and the Photo
Booth. Publishing.

## Chunk T3 - Discord and Patreon links (owner decision of 20 Nov 2026)

Builder: Sonnet. Weight light (a port of finished, approved code and texts). Rigor normal.

**Goal.** Voyager carries the owner's Discord and Patreon links in the same three places and the
same words as Colony Seasons, which is the reference implementation
(`D:/Claude/colony-seasons`, read only): `src/me/lovkar/seasons/links/Welcome.java`,
`SeasonsConfig` (`links.showWelcome`), the description in `resources/META-INF/neoforge.mods.toml`,
the "Discord / Support" line in `client/DecoratorInfoWindow.java`, `tools/check_links.py`.

**Requirements.**

- The one chat line on a player's first join, word for word as approved, both links clickable, once
  per player across all of the owner's mods: the same shared marker
  (`PlayerPersisted` / `lovkar_mods` / `welcome_shown`), so a player who saw it from Colony Seasons
  never sees it from Voyager and the other way round. Server config switch `links.showWelcome`
  (default true) in `voyager-server.toml`; off sends nothing and writes no marker.
- The mod's description in the Mods list ends with the same thank-you and the two links as Colony
  Seasons' description.
- The line "Discord / Support: discord.gg/BVztrTtXFu · patreon.com/cw/Lovkar" in one of Voyager's
  own windows, where it does not crowd the content.
- A check script and a rig probe in the manner of Colony Seasons' (the texts are the approved ones;
  the line is sent once, not again after a rejoin, not with the switch off).

**Done when.** The build passes; `rigboot`, the new links probe and `configcheck` pass on the rig;
the check script prints OK.

**Out of scope.** Supporter perks, the supporter list, any other mod.
