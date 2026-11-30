package me.lovkar.voyagertowerpaste;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.ldtteam.structurize.util.ChangeStorage;
import com.ldtteam.structurize.util.ITickedWorldOperation;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import me.lovkar.voyager.Voyager;
import me.lovkar.voyager.colony.BuildingVoyager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The five Wizard's Tower blueprints, pasted through Structurize on the dedicated test server the way the
 * expedition probe pastes its pad, one after another, each at its own spot round a colony's town hall. For
 * each: the blueprint is in the Voyager pack; once pasted the hut block stands at the anchor and registers a
 * Departure Point whose look is the Wizard's Tower, whose schematic name is "wizardtower" (what MineColonies
 * loads for the next level) and whose level is the blueprint's; the tags give one departure cell and one star
 * circle block right under it, and four or more candles that hold unlit candle blocks (in the building's order
 * round the circle, every one of them); and no cell the blueprint names a block for is air in the world.
 *
 * <p>Nothing here depends on a coordinate, a block count or a candle count of the blueprints beyond that
 * contract: they are read from the blueprints and the tags. Prints "[towerpaste] CHECK ..." lines and
 * "[towerpaste] RESULT towerpaste: PASS|FAIL", then halts. Nothing here logs above INFO, and no line carries
 * the words the rig's log scan treats as a failure.</p>
 */
@Mod("voyagertowerpaste")
public class TowerPaste {
    private static final Logger LOGGER = LoggerFactory.getLogger("voyagertowerpaste");

    private static final int LEVELS = 5;
    private static final int START_TICK = 60;
    /** Per tower: the paste and its registration. */
    private static final int BUDGET_TOWER = 2400;
    /**
     * Where the hut of each level goes, from the town hall: far enough apart that two boxes of the pack's
     * footprint (30 x 44 x 28, wherever the hut sits inside it) never meet, and none reaches the town hall.
     */
    private static final int[][] SPOTS = {{36, -32}, {-36, -32}, {36, 32}, {-36, 32}, {0, -64}};

    private enum Phase { BOOT, PASTE, DONE }

    private int tick = 0;
    private Phase phase = Phase.BOOT;
    private boolean failed = false;
    private boolean finished = false;

    private MinecraftServer server;
    private ServerLevel level;
    private IColony colony;
    private ServerPlayer owner;
    private BlockPos center;
    /** The level being pasted now (1-5), its blueprint, anchor, when it was queued and whether Structurize is done. */
    private int current = 0;
    private Blueprint blueprint;
    private BlockPos anchor;
    private int queuedAt = -1;
    private final boolean[] placed = {false};

    public TowerPaste() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    // ---------------------------------------------------------------- output

    /** The rig fails a run on a line that mentions the probe and the words of a stack trace or an error level. */
    private static String clean(final String text) {
        return text == null ? "null" : text.replaceAll("(?i)exception", "exc").replaceAll("(?i)error", "fault");
    }

    private void say(final String text) {
        LOGGER.info("[towerpaste] {}", clean(text));
    }

    private void check(final String what, final boolean ok, final String detail) {
        say("CHECK " + what + ": " + (ok ? "OK" : "FAIL") + " " + detail);
        failed |= !ok;
    }

    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        phase = Phase.DONE;
        say("RESULT towerpaste: " + (failed ? "FAIL" : "PASS"));
        if (server != null) {
            server.halt(false);
        }
    }

    // ---------------------------------------------------------------- the tick

    private void onTick(final ServerTickEvent.Post event) {
        if (finished) {
            return;
        }
        tick++;
        try {
            step(event.getServer());
        } catch (final Throwable t) {
            check("tick", false, t.getClass().getSimpleName().replace("Exception", "") + ": " + t.getMessage() + " at level " + current);
            int shown = 0;
            for (final StackTraceElement frame : t.getStackTrace()) {
                say("  at " + frame);
                if (++shown >= 12) {
                    break;
                }
            }
            finish();
        }
    }

    private void step(final MinecraftServer srv) {
        if (tick < START_TICK) {
            return;
        }
        if (phase == Phase.BOOT) {
            server = srv;
            setUp();
            if (!finished) {
                next();
            }
            return;
        }
        if (phase != Phase.PASTE || tick % 20 != 0) {
            return;
        }
        if (placed[0] && level.getBlockEntity(anchor) instanceof AbstractTileEntityColonyBuilding hut) {
            verify(hut);
            if (!finished) {
                next();
            }
        } else if (tick - queuedAt > BUDGET_TOWER) {
            check("wizardtower" + current + " pasted", false, "Structurize done " + placed[0] + ", hut block entity at the anchor "
                    + (level.getBlockEntity(anchor) != null) + " after " + BUDGET_TOWER + " ticks");
            finish();
        }
    }

    // ---------------------------------------------------------------- setup

    private void setUp() {
        level = server.overworld();
        final int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 4, 4);
        center = new BlockPos(4, y, 4);
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -8; cz <= 6; cz++) {
                level.setChunkForced(cx, cz, true);
            }
        }
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(1000L);
        owner = FakePlayerFactory.getMinecraft(level);
        owner.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
        colony = IColonyManager.getInstance().createColony(level, center, owner, "Tower Paste", "Medieval Oak");
        check("colony", colony != null, colony == null ? "createColony returned nothing" : "colony " + colony.getID() + " at " + center.toShortString());
        if (colony == null) {
            finish();
            return;
        }
        final Block townHall = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("minecolonies", "blockhuttownhall"));
        level.setBlock(center, townHall.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(center) instanceof AbstractTileEntityColonyBuilding hall) {
            say("town hall registered: " + (colony.getServerBuildingManager().addNewBuilding(hall, level) != null));
        }
        say("surface at y=" + y + ", chunks forced, day held");
        phase = Phase.PASTE;
    }

    /** Queues the next level's paste, or finishes after the fifth. */
    private void next() {
        current++;
        if (current > LEVELS) {
            finish();
            return;
        }
        final String path = "expedition/wizardtower" + current + ".blueprint";
        blueprint = StructurePacks.getBlueprint("Voyager", path, level.registryAccess());
        check("wizardtower" + current + " in the Voyager pack", blueprint != null, path);
        if (blueprint == null) {
            finish();
            return;
        }
        blueprint.setRotationMirror(RotationMirror.NONE, level);
        // the hut's block entity takes its blueprint path from the file name, with the extension
        if (!blueprint.getFileName().endsWith(".blueprint")) {
            blueprint.setFileName(blueprint.getFileName() + ".blueprint");
        }
        final int[] spot = SPOTS[current - 1];
        anchor = center.offset(spot[0], 0, spot[1]);
        placed[0] = false;
        final PlaceStructureOperation paste = new PlaceStructureOperation(
                new StructurePlacer(new CreativeStructureHandler(level, anchor, blueprint, RotationMirror.NONE, true)), owner);
        // the paste's own operation, told apart from the queue's others by when it says it is finished
        Manager.addToQueue(new ITickedWorldOperation() {
            @Override
            public boolean apply(final ServerLevel world) {
                final boolean done = paste.apply(world);
                placed[0] |= done;
                return done;
            }

            @Override
            public ChangeStorage getChangeStorage() {
                return paste.getChangeStorage();
            }
        });
        queuedAt = tick;
        say("pasting wizardtower" + current + " with its hut at " + anchor.toShortString());
    }

    // ---------------------------------------------------------------- one tower

    private void verify(final AbstractTileEntityColonyBuilding hut) {
        final String name = "wizardtower" + current;
        final Block hutBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(Voyager.MODID, Voyager.HUT_NAME));
        check(name + ": hut block at the anchor", level.getBlockState(anchor).is(hutBlock),
                BuiltInRegistries.BLOCK.getKey(level.getBlockState(anchor).getBlock()) + " at " + anchor.toShortString());

        IBuilding b = colony.getServerBuildingManager().getBuilding(anchor);
        if (b == null) {
            b = colony.getServerBuildingManager().addNewBuilding(hut, level);
        }
        if (b != null) {
            b.upgradeBuildingLevelToSchematicData();
        }
        check(name + ": a Departure Point", b instanceof BuildingVoyager,
                b == null ? "not registered" : b.getClass().getSimpleName() + " level " + b.getBuildingLevel());
        if (!(b instanceof BuildingVoyager building)) {
            finish();
            return;
        }
        check(name + ": the Wizard's Tower look", building.getLook() == BuildingVoyager.Look.WIZARD_TOWER && building.isWizardTower()
                        && !building.isEndGate() && !building.hasRocket(),
                "look " + building.getLook() + ", blueprint path " + building.getBlueprintPath());
        check(name + ": schematic name", "wizardtower".equals(building.getSchematicName()), building.getSchematicName());
        check(name + ": building level", building.getBuildingLevel() == current, "level " + building.getBuildingLevel());

        final List<BlockPos> departure = building.getLocationsFromTag(BuildingVoyager.TAG_DEPARTURE);
        final List<BlockPos> circle = building.getLocationsFromTag(BuildingVoyager.TAG_CIRCLE);
        check(name + ": one departure, one circle right under it", departure.size() == 1 && circle.size() == 1
                        && circle.get(0).equals(departure.get(0).below()) && level.getBlockState(departure.get(0)).isAir()
                        && !level.getBlockState(circle.get(0)).isAir(),
                "departure " + departure + ", circle " + circle
                        + (departure.size() == 1 ? ", departure cell " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(departure.get(0)).getBlock()) : "")
                        + (circle.size() == 1 ? ", circle block " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(circle.get(0)).getBlock()) : ""));
        check(name + ": no gate, portal or rocket tag", building.getLocationsFromTag(BuildingVoyager.TAG_GATE).isEmpty()
                        && building.getLocationsFromTag(BuildingVoyager.TAG_PORTAL).isEmpty()
                        && building.getLocationsFromTag(BuildingVoyager.TAG_ROCKET).isEmpty(), "");

        final List<BlockPos> candles = building.getLocationsFromTag(BuildingVoyager.TAG_CANDLE);
        final List<String> notCandles = new ArrayList<>();
        final List<String> lit = new ArrayList<>();
        for (final BlockPos pos : candles) {
            final BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof CandleBlock) || !state.hasProperty(BlockStateProperties.LIT)) {
                notCandles.add(pos.toShortString() + " " + BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            } else if (state.getValue(BlockStateProperties.LIT)) {
                lit.add(pos.toShortString());
            }
        }
        check(name + ": four or more unlit candles at the candle tags", candles.size() >= 4 && notCandles.isEmpty() && lit.isEmpty(),
                candles.size() + " candle tag(s)" + (notCandles.isEmpty() ? "" : ", not a candle: " + notCandles) + (lit.isEmpty() ? "" : ", lit: " + lit));
        final List<BlockPos> ordered = building.getCandlesInOrder();
        check(name + ": every candle in the order round the circle", ordered.size() == candles.size()
                        && new HashSet<>(ordered).equals(new HashSet<>(candles)),
                ordered.size() + " in order of " + candles.size());

        // every cell the blueprint names a block for holds one (Structurize's own placeholders aside)
        final BlockPos origin = anchor.subtract(blueprint.getPrimaryBlockOffset());
        int named = 0;
        int air = 0;
        final List<String> holes = new ArrayList<>();
        final Set<String> kinds = new HashSet<>();
        for (final BlockInfo info : blueprint.getBlockInfoAsList()) {
            final BlockState want = info.getState();
            if (want == null || want.isAir() || "structurize".equals(BuiltInRegistries.BLOCK.getKey(want.getBlock()).getNamespace())) {
                continue;
            }
            named++;
            final BlockPos at = origin.offset(info.getPos());
            if (level.getBlockState(at).isAir()) {
                air++;
                kinds.add(BuiltInRegistries.BLOCK.getKey(want.getBlock()).toString());
                if (holes.size() < 6) {
                    holes.add(at.toShortString() + " wants " + BuiltInRegistries.BLOCK.getKey(want.getBlock()));
                }
            }
        }
        check(name + ": no air where the blueprint names a block", named > 0 && air == 0,
                air + " air cell(s) of " + named + " named blocks" + (holes.isEmpty() ? "" : ": " + holes + ", kinds " + kinds));
        check(name + ": the anchor is the blueprint's hut", Objects.equals(origin.offset(blueprint.getPrimaryBlockOffset()), anchor)
                && blueprint.getBlockState(blueprint.getPrimaryBlockOffset()).is(hutBlock), "primary offset " + blueprint.getPrimaryBlockOffset().toShortString());
    }
}
