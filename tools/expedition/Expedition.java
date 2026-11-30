package me.lovkar.voyagerexpedition;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.crafting.IRecipeStorage;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.inventory.InventoryCitizen;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityGrave;
import com.minecolonies.api.util.EntityUtils;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.core.colony.buildings.modules.BuildingStatisticsModule;
import com.minecolonies.core.colony.buildings.modules.ExpeditionLogModule;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.modules.expedition.ExpeditionLog;
import com.minecolonies.core.research.GlobalResearchEffect;
import me.lovkar.voyager.Voyager;
import me.lovkar.voyager.VoyagerConfig;
import me.lovkar.voyager.ai.EntityAIWorkVoyager;
import me.lovkar.voyager.ai.ExpeditionRules;
import me.lovkar.voyager.colony.BuildingVoyager;
import me.lovkar.voyager.colony.JobVoyager;
import me.lovkar.voyager.colony.VoyagerModules;
import me.lovkar.voyager.colony.VoyagerResearch;
import me.lovkar.voyager.fx.Effects;
import me.lovkar.voyager.trophy.EndPlace;
import me.lovkar.voyager.trophy.TripStory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A real expedition on the dedicated test server: a colony on the flat world, a level-5 Launchpad pasted
 * from the bundled pack and registered, a Voyager hired, gear, rations and the plan's supplies in the hut,
 * the research effects of the mode applied - and then the Voyager's AI runs for real. The probe only
 * watches: the job, the building, the citizen, the world and the server's log, and checks what it sees.
 *
 * <p>The mode word comes from {@code probe-mode.txt} in the server's working directory (the rig writes
 * it), and the rig seeds the server config from {@code rigconfig-<mode>/}:</p>
 * <ul>
 *   <li>{@code loop} - one complete Launchpad trip: boarding, departure, the rocket stowed and back, away
 *       and back, the haul unloaded, the trip counted, Rapid Refit's time, the three trophies in the hut
 *       with their story, the job and building NBT, and the absorb fallback of a refused blow;</li>
 *   <li>{@code dragon} - Dragon Hunt with the dragon certain: either a win (head, breath, the Dragon's
 *       Wake souvenir) or a loss (then the lost checks); back in the world at half health, the
 *       Voyager must eat a ration before the first fight;</li>
 *   <li>{@code lost} - an unarmed, unarmoured Voyager without rations meets the End: Return to Sender,
 *       the grave, the rocket coming home alone, nothing left on the job;</li>
 *   <li>{@code wounded} - a deadly trip (no rations, half health, the dragon at the end) with permanent
 *       death off: driven back wounded, home with the gear, no grave, no death, empty-handed; the
 *       entity is also taken away after the retreat to prove a respawn on the way home keeps the
 *       wound. The Voyager must step out of the landing at the wounded value (the mod sets it, the
 *       probe only reads it) and, below MineColonies' 6 hp mark, still walk home after one landing;
 *       the building's Expedition Log, the Voyager's own, keeps the fights won and loses the loot;</li>
 *   <li>{@code wounded-gate} - the same retreat from a level-5 End Gate (no rocket: the gate's arrival
 *       is the landing). The Voyager must appear at the gate exactly once and walk home from there;
 *       an AI restarted below the 6 hp mark used to send them through the gate again, forever. While
 *       they travel, the probe hands the Expedition Log to a crew mate who "set off later" (Buddy
 *       System): the retreat must leave that entry alone.</li>
 *   <li>{@code tower} - the loop's trip from a level-5 Wizard's Tower (no rocket): the candles round the
 *       star circle light one after another in the departure show and all burn while the Voyager is away
 *       (one snuffed by hand comes back on the next colony tick), the Voyager is lifted at least two blocks
 *       before vanishing, comes home as a falling star (appears above the circle, ends on the floor with
 *       gravity again), walks home, the candles are out, and the souvenir's story names the tower; at home
 *       a candle lit by hand goes out and a Voyager left floating is set down by the colony tick;</li>
 *   <li>{@code wounded-tower} - the wounded-gate run at the Wizard's Tower: driven back, home through the
 *       star circle once, on the floor with gravity, the candles out.</li>
 * </ul>
 *
 * <p>Research is injected as effects (the University is not part of the test). Checks fire on edges -
 * the moment a flag of the job or the building changes - not on per-tick world scans. Prints
 * "[expedition] CHECK ..." lines and "[expedition] RESULT expedition: PASS|FAIL", then halts. Nothing
 * here logs above INFO, and no line carries the words the rig's log scan treats as a failure.</p>
 */
@Mod("voyagerexpedition")
public class Expedition {
    private static final Logger LOGGER = LoggerFactory.getLogger("voyagerexpedition");

    private enum Mode { LOOP, DRAGON, LOST, WOUNDED, WOUNDED_GATE, TOWER, WOUNDED_TOWER }

    private enum Phase { BOOT, PASTE, PLAN, WAIT_DEPART, AWAY, WAIT_HOME, WAIT_UNLOAD, WAIT_LOST, ABSORB, VERIFY, DONE }

    // ---------------------------------------------------------------- the seeds (rigconfig-<mode>/voyager-server.toml)

    private static final int SEED_TRIPS = 2;
    private static final int SEED_RATIONS = 4;
    private static final double SEED_SUPPLY = 1.0;
    private static final double SEED_LENGTH = 0.25;
    private static final double SEED_TROPHY_CHANCE = 1.0;
    private static final double RAPID_REFIT = 0.25;

    // ---------------------------------------------------------------- budgets, in game ticks

    private static final int START_TICK = 60;
    private static final int HARD_CAP = 24000;
    private static final int STATUS_EVERY = 200;
    private static final int BUDGET_PASTE = 1200;
    private static final int BUDGET_PLAN = 1200;
    private static final int BUDGET_DEPART = 6000;
    /**
     * After the travel time: the respawn, the fights and digs (all in one AI call), then a pause as long
     * as the LAST find took - 40 ticks a block, so up to 64 x 40 for a stack of end stone - before the
     * trophies are rolled. The trip length multiplier does not shorten that pause.
     */
    private static final int AWAY_SLACK = 1500 + 64 * 40;
    private static final int BUDGET_HOME = 3000;
    private static final int BUDGET_UNLOAD = 2400;
    private static final int BUDGET_ROCKET_AFTER_DEATH = 1500;
    private static final int LINE_GRACE = 200;
    private static final int GOLD = 5;

    private static final ResourceLocation REACH_FOR_THE_STARS = ResourceLocation.fromNamespaceAndPath(Voyager.MODID, "effects/blockhutvoyager");
    private static final ResourceKey<net.minecraft.world.damagesource.DamageType> END_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Voyager.MODID, "the_end"));
    private static final String TRIP5 = "voyager:recipes/voyager/trip5";
    /** The dragon in the tally and the story (registry path); the log and the chat name her ("Ender Dragon"). */
    private static final String DRAGON = "ender_dragon";
    /** The crew mate the wounded-gate mode hands the Expedition Log to while the Voyager travels. */
    private static final String BUDDY = "Buddy Q. Crewmate";

    private static final Pattern DEPARTS = Pattern.compile(
            "departs from the (.+?) at .+ on expedition (\\d+): expedition roll (.*) \\((\\d+) finds, about (\\d+) s away\\)");
    private static final Pattern LIFTED = Pattern.compile("Rocket at .+ lifted off: (\\d+) blocks stowed");
    private static final Pattern LANDED = Pattern.compile("Rocket at .+ landed: (\\d+) blocks restored");
    // a mob is named by its translated name ("Ender Dragon"), with no article in front
    private static final Pattern BEAT = Pattern.compile("beat (.+?) in (\\d+) blows \\(");
    private static final Pattern LOST_IN_END = Pattern.compile("was lost in the End fighting (.+?) \\(after (\\d+) blows\\)");
    private static final Pattern DRIVEN_BACK = Pattern.compile("was driven back by (.+?) and comes home wounded, empty-handed");
    private static final Pattern TURNS_BACK = Pattern.compile("turns back from (.+?) at ([\\d.]+) of ([\\d.]+) hp after (\\d+) blows: the next blow could take ([\\d.]+) hp");
    /** One per arrival at an End Gate (EntityAIWorkVoyager.comeHome). */
    private static final String GATE_ARRIVAL = "lights up for";
    /** One per arrival at a Wizard's Tower (EntityAIWorkVoyager.comeHome). */
    private static final String TOWER_ARRIVAL = "a falling star comes down over the star circle";
    /** The tower's show must lift the Voyager at least this far off the floor before they vanish (blocks). */
    private static final double MIN_LIFT = 2.0;
    private static final Pattern ATE = Pattern.compile("ate (\\d+) ration\\(s\\)");
    private static final Pattern HOME_WOUNDED = Pattern.compile("is home, wounded \\((\\d+) hp\\) and empty-handed");
    private static final Pattern REWOUNDED = Pattern.compile("was respawned at full health on the way home - still wounded from the retreat \\((\\d+) hp\\)");
    private static final Pattern STEPS_OUT = Pattern.compile("steps out still wounded from the retreat: ([\\d.]+) of ([\\d.]+) hp");
    private static final String FINISHED = "finished the expedition and is heading home";
    /** MineColonies' care for a hurt colonist takes over below this (CitizenDiseaseHandler.isHurt). */
    private static final float HURT_MARK = 6.0f;
    private static final Pattern ROCKET_ALONE = Pattern.compile("Rocket at .+ is coming back without its crew");

    // ---------------------------------------------------------------- state

    private final String modeWord = readMode();
    private final Mode mode = parseMode(modeWord);
    private final LogTail logs = new LogTail(Path.of("logs", "latest.log"));

    private int tick = 0;
    private int setupTick = -1;
    private Phase phase = Phase.BOOT;
    private int phaseStart = 0;
    private boolean failed = false;
    private boolean finished = false;

    private MinecraftServer server;
    private ServerLevel level;
    private IColony colony;
    private BlockPos center;
    private BlockPos padPos;
    private Blueprint blueprint;
    private BuildingVoyager building;
    private ICitizenData citizen;
    private JobVoyager job;
    private IRecipeStorage plan;
    private final Map<BlockPos, BlockState> rocketCells = new LinkedHashMap<>();
    /** The rocket as it was stowed at lift-off (a door the Voyager opened on the way in stays open). */
    private final Map<BlockPos, BlockState> stowedCells = new LinkedHashMap<>();
    private int rocketSolid = 0;
    private final Set<BlockPos> gravesBefore = new HashSet<>();
    private final List<ItemStack> gearGiven = new ArrayList<>();

    // the observer: last tick's flags
    private boolean wasAway, wasTravelling, wasRocketAway, wasDrivenBack, wasTrophiesRolled, wasLandedMark;
    private int lastEntityId = -1;
    // what was seen
    private boolean sawBoarding, departed, dead, home, liftedOff, landed, sawEntityWhileTravelling, sawInvisibleAway;
    private boolean travelStarted, travelEnded, healthSetAfterTravel, discarded, respawnWanted, landedLow;
    private int departTick = -1, travelEndTick = -1, liftOffTick = -1, landingTick = -1, deathTick = -1, homeTick = -1;
    private int drivenBackTick = -1, discardTick = -1, discardedId = -1, respawnedId = -1, travelEntityId = -1;
    private int findsAtDepart = -1, expeditionAtDepart = -1, soFarAtDepart = -1;
    private int expectedTicksAway = -1;
    private Map<String, Integer> departCounts = Map.of();
    private Map<String, Integer> tallyAtRoll = null;
    private Float healthAtHomeEdge = null;
    private Float healthAtLanding = null;
    private float maxHealthAtHome = -1f;
    private final List<Pending> pending = new ArrayList<>();
    private boolean departureLineSeen = false;
    /** The job's landed mark went up (the Voyager stepped out of the landing or the gate): how often. */
    private int steppedOut = 0;
    private int steppedOutTick = -1;
    private boolean oldSavesChecked = false;
    /** wounded-gate: the crew mate's Expedition Log entry as the probe wrote it, to compare after the retreat. */
    private String buddyLogAtStart = null;

    // the Wizard's Tower: its candles in the order the building wakes them, and what the show did
    private List<BlockPos> candles = List.of();
    private BlockPos departurePos;
    /** The height the Voyager's feet stand at on the star circle. */
    private double floorY;
    /** The tick each candle was first seen lit during the send-off. */
    private final Map<BlockPos, Integer> litAt = new LinkedHashMap<>();
    /** The highest the Voyager's feet were above the circle before they vanished. */
    private double maxLift = -1.0;
    private boolean sawNoGravity = false;
    private int awayCandleLooks = 0;
    private final List<String> awayCandleDark = new ArrayList<>();
    private boolean wasCountingDown = false;
    private Double appearedAbove = null;
    private String settled = null;

    /** A log line the probe expects: looked for on every tick until it shows up or the deadline passes. */
    private record Pending(String what, Pattern pattern, int from, int deadline, Consumer<Matcher> then) {
    }

    public Expedition() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private static String readMode() {
        try {
            return Files.readString(Path.of("probe-mode.txt")).trim().toLowerCase(Locale.ROOT);
        } catch (final Exception e) {
            return "";
        }
    }

    private static Mode parseMode(final String word) {
        return switch (word) {
            case "loop" -> Mode.LOOP;
            case "dragon" -> Mode.DRAGON;
            case "lost" -> Mode.LOST;
            case "wounded" -> Mode.WOUNDED;
            case "wounded-gate" -> Mode.WOUNDED_GATE;
            case "tower" -> Mode.TOWER;
            case "wounded-tower" -> Mode.WOUNDED_TOWER;
            default -> null;
        };
    }

    /** Permanent death off: the retreat modes, at any look. */
    private boolean wounded() {
        return mode == Mode.WOUNDED || mode == Mode.WOUNDED_GATE || mode == Mode.WOUNDED_TOWER;
    }

    /** The mode runs at a level-5 End Gate instead of the Launchpad. */
    private boolean gate() {
        return mode == Mode.WOUNDED_GATE;
    }

    /** The mode runs at a level-5 Wizard's Tower instead of the Launchpad. */
    private boolean tower() {
        return mode == Mode.TOWER || mode == Mode.WOUNDED_TOWER;
    }

    /** A look without a rocket: the arrival is the landing. */
    private boolean noRocket() {
        return gate() || tower();
    }

    /** One complete trip with every trophy sure to come home: the loop, at the Launchpad or the tower. */
    private boolean loopLike() {
        return mode == Mode.LOOP || mode == Mode.TOWER;
    }

    private String lookName() {
        return gate() ? "End Gate" : tower() ? "Wizard's Tower" : "Launchpad";
    }

    /** The log line of one arrival at a look without a rocket. */
    private String arrivalLine() {
        return gate() ? GATE_ARRIVAL : TOWER_ARRIVAL;
    }

    /**
     * A mob as Voyager's log and chat lines must name it: the server's translation of its name, worked out
     * here from vanilla, not through the mod's helper, so a helper that went back to the raw id fails.
     */
    private static String named(final EntityType<?> type) {
        return type.getDescription().getString();
    }

    /** The mobs an End trip can meet, by the name the log gives them. */
    private static Set<String> endMobNames() {
        return Set.of(named(EntityType.ENDERMAN), named(EntityType.ENDERMITE), named(EntityType.SHULKER), named(EntityType.ENDER_DRAGON));
    }

    // ---------------------------------------------------------------- output

    /**
     * Every line of the probe goes through here. The rig fails a run on any line that mentions the probe
     * or Voyager and contains the two words of a stack trace or an error level (in any case), so those
     * words never leave the probe, whatever a detail quotes.
     */
    private static String clean(final String text) {
        return text == null ? "null" : text.replaceAll("(?i)exception", "exc").replaceAll("(?i)error", "fault");
    }

    private void say(final String text) {
        LOGGER.info("[expedition] {}", clean(text));
    }

    private void check(final String what, final boolean ok, final String detail) {
        say("CHECK " + what + ": " + (ok ? "OK" : "FAIL") + " " + detail);
        failed |= !ok;
    }

    private void checkEq(final String what, final Object got, final Object want) {
        check(what, Objects.equals(got, want), "got " + got + ", want " + want);
    }

    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        phase = Phase.DONE;
        say("RESULT expedition: " + (failed ? "FAIL" : "PASS"));
        if (server != null) {
            server.halt(false);
        }
    }

    private void enter(final Phase next) {
        say("phase " + phase + " -> " + next + " at t=" + tick);
        phase = next;
        phaseStart = tick;
    }

    private boolean overBudget(final int budget) {
        if (tick - phaseStart <= budget) {
            return false;
        }
        check("phase " + phase, false, "no progress within " + budget + " ticks: " + diagnosis());
        finish();
        return true;
    }

    private String diagnosis() {
        final StringBuilder sb = new StringBuilder();
        sb.append("job ").append(job == null ? "-" : job.getStatus() + " '" + job.getStatusLine() + "'");
        final Optional<AbstractEntityCitizen> entity = liveEntity();
        sb.append(", entity ").append(entity.isEmpty() ? "absent"
                : (entity.get().isInvisible() ? "present invisible" : "present visible") + " hp " + entity.get().getHealth()
                + " at " + entity.get().blockPosition().toShortString());
        sb.append(", travelling ").append(citizen != null && colony.getTravellingManager().isTravelling(citizen));
        sb.append(", rocket away ").append(building != null && building.isRocketAway());
        if (job != null) {
            sb.append(", away ").append(job.isAway()).append(", driven back ").append(job.isDrivenBack())
                    .append(", trophies rolled ").append(job.isTrophiesRolled())
                    .append(", AI ").append(job.getWorkerAI() == null ? "-" : job.getWorkerAI().getState());
        }
        if (citizen != null) {
            sb.append(", saturation ").append(citizen.getSaturation())
                    .append(", citizen status ").append(citizen.getStatus() == null ? "-" : citizen.getStatus().getTranslationKey());
        }
        if (phase == Phase.WAIT_UNLOAD) {
            sb.append(", pack ").append(counts(packStacks())).append(", gained and still in the pack ").append(gainedStillInPack());
        }
        return sb.toString();
    }

    private static String simpleName(final Throwable t) {
        return t.getClass().getSimpleName().replace("Exception", "");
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
            check("tick", false, simpleName(t) + ": " + t.getMessage() + " in phase " + phase);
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
            if (mode == null) {
                check("mode", false, "probe-mode.txt says '" + modeWord + "', want loop, dragon, lost, wounded, wounded-gate, tower or wounded-tower");
                finish();
                return;
            }
            check("mode", true, modeWord);
            setUp();
            return;
        }
        if (tick - setupTick > HARD_CAP) {
            check("phase " + phase, false, "hard cap of " + HARD_CAP + " ticks after setup: " + diagnosis());
            finish();
            return;
        }
        if (!pending.isEmpty() || tick % 20 == 0) {
            logs.poll();
            resolvePending();
        }
        if (tick % STATUS_EVERY == 0) {
            status();
        }
        switch (phase) {
            case PASTE -> {
                if (tick % 20 == 0 && level.getBlockEntity(padPos) instanceof AbstractTileEntityColonyBuilding) {
                    register();
                } else {
                    overBudget(BUDGET_PASTE);
                }
            }
            case PLAN -> {
                if (tick % 20 == 0) {
                    waitForPlan();
                }
                if (phase == Phase.PLAN) {
                    overBudget(BUDGET_PLAN);
                }
            }
            case WAIT_DEPART, AWAY, WAIT_HOME, WAIT_UNLOAD, WAIT_LOST -> {
                observe();
                if (!finished) {
                    progress();
                }
            }
            case ABSORB -> absorbStep();
            case VERIFY -> {
                logs.poll();
                resolvePending();
                verify();
                finish();
            }
            default -> {
            }
        }
    }

    private void status() {
        if (job == null) {
            say("t=" + tick + " phase " + phase + (colony == null ? "" : ", colony active " + colony.isActive() + ", close subscribers "
                    + colony.getPackageManager().getCloseSubscribers().size() + ", centre in the colony " + colony.isCoordInColony(level, center)
                    + ", pad in the colony " + colony.isCoordInColony(level, padPos)));
            return;
        }
        say("t=" + tick + " phase " + phase + " day time " + (level.getDayTime() % 24000L) + ", colony active " + colony.isActive() + ": " + diagnosis());
    }

    // ---------------------------------------------------------------- setup

    private void setUp() {
        setupTick = tick;
        level = server.overworld();
        // not 0,0,0: MineColonies takes BlockPos.ZERO for "no building" (this flat world's surface is at y=0)
        final int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 4, 4);
        center = new BlockPos(4, y, 4);
        padPos = center.offset(36, 0, 0);
        // the colony and the pad loaded for good, before the colony exists: MineColonies only runs a colony
        // (and its buildings' colony ticks) while more than 40 of its claimed chunks are loaded
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -6; cz <= 6; cz++) {
                level.setChunkForced(cx, cz, true);
            }
        }
        // daylight held, no mobs, no rain: citizens stop working in the rain and go to bed at night
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(1000L);
        level.setWeatherParameters(12000, 0, false, false);
        say("surface at y=" + y + ", pad at " + padPos.toShortString() + ", chunks forced, day held, clear weather");

        final ServerPlayer owner = FakePlayerFactory.getMinecraft(level);
        owner.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
        colony = IColonyManager.getInstance().createColony(level, center, owner, "Expedition Test", "Medieval Oak");
        check("colony", colony != null, colony == null ? "createColony returned nothing" : "colony " + colony.getID() + " at " + center.toShortString());
        if (colony == null) {
            finish();
            return;
        }
        final Block townHall = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("minecolonies", "blockhuttownhall"));
        level.setBlock(center, townHall.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(center) instanceof AbstractTileEntityColonyBuilding hall) {
            final IBuilding th = colony.getServerBuildingManager().addNewBuilding(hall, level);
            say("town hall registered: " + (th != null));
        }
        // MineColonies only runs a colony (its buildings' ticks, travel, requests) while somebody is close.
        // A server with nobody on it has the fake owner: MineColonies 1.1.1420 refuses it as a subscriber
        // through addCloseSubscriber, so it goes straight into the live set (where it stays while it
        // stands on a chunk of the colony).
        colony.getPackageManager().getCloseSubscribers().add(owner);
        gravesBefore.addAll(colony.getGraveManager().getGraves().keySet());

        final String blueprintPath = gate() ? "expedition/endgate5.blueprint"
                : tower() ? "expedition/wizardtower5.blueprint" : "expedition/launchpad5.blueprint";
        blueprint = StructurePacks.getBlueprint("Voyager", blueprintPath, level.registryAccess());
        check("blueprint", blueprint != null, "Voyager pack, " + blueprintPath);
        if (blueprint == null) {
            finish();
            return;
        }
        blueprint.setRotationMirror(RotationMirror.NONE, level);
        // the hut's block entity gets its blueprint path from the file name, and MineColonies reads the
        // blueprint back through it when the hut is registered: with the extension, or the read fails
        if (!blueprint.getFileName().endsWith(".blueprint")) {
            blueprint.setFileName(blueprint.getFileName() + ".blueprint");
        }
        final CreativeStructureHandler handler = new CreativeStructureHandler(level, padPos, blueprint, RotationMirror.NONE, true);
        Manager.addToQueue(new PlaceStructureOperation(new StructurePlacer(handler), owner));
        say("placing the level-5 " + lookName() + " at " + padPos.toShortString());
        enter(Phase.PASTE);
    }

    private void register() {
        final AbstractTileEntityColonyBuilding hut = (AbstractTileEntityColonyBuilding) level.getBlockEntity(padPos);
        IBuilding b = colony.getServerBuildingManager().getBuilding(padPos);
        if (b == null) {
            b = colony.getServerBuildingManager().addNewBuilding(hut, level);
        }
        if (b != null && b.getBuildingLevel() < 5) {
            b.upgradeBuildingLevelToSchematicData();
        }
        if (b != null && b.getBuildingLevel() < 5) {
            say("the schematic data gave level " + b.getBuildingLevel() + ": setting level 5 by hand");
            b.setBuildingLevel(5);
            b.onUpgradeComplete(blueprint, 5);
        }
        check("building", b instanceof BuildingVoyager && b.getBuildingLevel() == 5,
                b == null ? "not registered" : b.getClass().getSimpleName() + " level " + b.getBuildingLevel() + " schematic " + b.getSchematicName());
        if (!(b instanceof BuildingVoyager bv) || b.getBuildingLevel() != 5) {
            finish();
            return;
        }
        building = bv;
        final List<BlockPos> departure = building.getLocationsFromTag(BuildingVoyager.TAG_DEPARTURE);
        if (gate()) {
            check("end gate look", building.isEndGate() && !building.getLocationsFromTag(BuildingVoyager.TAG_GATE).isEmpty(),
                    "schematic " + building.getSchematicName() + ", ring centre " + building.getLocationsFromTag(BuildingVoyager.TAG_GATE)
                            + ", departure tag at " + departure);
        } else if (tower()) {
            final List<BlockPos> circle = building.getLocationsFromTag(BuildingVoyager.TAG_CIRCLE);
            check("wizard's tower look", building.getLook() == BuildingVoyager.Look.WIZARD_TOWER && building.isWizardTower()
                            && !building.isEndGate() && !building.hasRocket() && "wizardtower".equals(building.getSchematicName())
                            && circle.size() == 1 && departure.size() == 1 && circle.get(0).equals(departure.get(0).below()),
                    "look " + building.getLook() + ", schematic " + building.getSchematicName() + ", circle " + circle + ", departure tag at " + departure);
            departurePos = building.getDeparturePosition();
            final BlockPos below = departurePos.below();
            final VoxelShape shape = level.getBlockState(below).getCollisionShape(level, below);
            floorY = shape.isEmpty() ? departurePos.getY() : below.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            candles = building.getCandlesInOrder();
            check("candles round the circle", candles.size() >= 4 && candles.size() == building.getLocationsFromTag(BuildingVoyager.TAG_CANDLE).size()
                            && candles.stream().allMatch(this::isCandle) && litCandles().isEmpty(),
                    candles.size() + " tagged candle(s), unlit candle blocks: " + candles.stream().filter(this::isCandle).count()
                            + ", lit: " + litCandles());
        } else {
            check("launchpad look", !building.isEndGate(), "schematic " + building.getSchematicName() + ", departure tag at " + departure);
        }
        check("departure tag", !departure.isEmpty(), "departure position " + building.getDeparturePosition().toShortString());
        if (!noRocket()) {
            for (final BlockPos pos : building.getLocationsFromTag(BuildingVoyager.TAG_ROCKET)) {
                final BlockState state = level.getBlockState(pos);
                if (!state.isAir()) {
                    rocketCells.put(pos.immutable(), state);
                }
            }
            rocketSolid = rocketCells.size();
            check("rocket", rocketSolid > 0, rocketSolid + " non-air rocket-tagged cells of "
                    + building.getLocationsFromTag(BuildingVoyager.TAG_ROCKET).size());
        }

        for (final Map.Entry<ResourceLocation, Double> effect : research().entrySet()) {
            final double s = effect.getValue();
            colony.getResearchManager().getResearchEffects().applyEffect(new GlobalResearchEffect(effect.getKey(), "", "", s, s));
            checkEq("research " + effect.getKey().getPath(), VoyagerResearch.strength(colony, effect.getKey()), s);
        }
        building.getModule(VoyagerModules.MENU).addMenuItem(new ItemStack(Items.COOKED_BEEF));
        check("rations on the menu", building.getModule(VoyagerModules.MENU).getMenu().contains(new ItemStorage(new ItemStack(Items.COOKED_BEEF))), "cooked beef");
        enter(Phase.PLAN);
    }

    private void waitForPlan() {
        plan = building.getFirstModuleOccurance(BuildingVoyager.CraftingModule.class).getPlan(VoyagerConfig.supplyMultiplier());
        if (plan == null) {
            return;
        }
        final String table = plan.getLootTable() == null ? "none" : plan.getLootTable().location().toString();
        check("plan", TRIP5.equals(table), "loot table " + table + ", supplies " + describeInputs(plan));
        if (!TRIP5.equals(table)) {
            finish();
            return;
        }
        stock();
        hire();
        if (finished) {
            return;
        }
        checkConfig();
        enter(Phase.WAIT_DEPART);
    }

    private static String describeInputs(final IRecipeStorage recipe) {
        final StringBuilder sb = new StringBuilder();
        for (final ItemStorage input : recipe.getInput()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(input.getAmount()).append("x ").append(BuiltInRegistries.ITEM.getKey(input.getItem()));
        }
        return sb.toString();
    }

    /** Exactly the plan's supplies and 16 rations: enough for one trip and not for a second. */
    private void stock() {
        boolean all = true;
        for (final ItemStorage input : plan.getInput()) {
            int left = input.getAmount();
            while (left > 0) {
                final ItemStack stack = input.getItemStack().copy();
                final int n = Math.min(left, stack.getMaxStackSize());
                stack.setCount(n);
                all &= InventoryUtils.addItemStackToProvider(building, stack);
                left -= n;
            }
        }
        all &= InventoryUtils.addItemStackToProvider(building, new ItemStack(Items.COOKED_BEEF, 16));
        check("stocked", all, "the plan's supplies and 16 cooked beef in the hut: " + counts(hutStacks()));
    }

    private void hire() {
        final ICitizenData data = colony.getCitizenManager().createAndRegisterCivilianData();
        BlockPos at = EntityUtils.getSpawnPoint(level, padPos);
        if (at == null) {
            at = padPos.offset(0, 1, 3);
        }
        colony.getCitizenManager().spawnOrCreateCitizen(data, level, at);
        final WorkerBuildingModule work = building.getFirstModuleOccurance(WorkerBuildingModule.class);
        final boolean assigned = work.assignCitizen(data);
        check("hired", assigned && data.getJob() instanceof JobVoyager,
                data.getName() + " assigned " + assigned + ", job " + (data.getJob() == null ? "none" : data.getJob().getClass().getSimpleName())
                        + ", entity " + data.getEntity().isPresent() + " at " + at.toShortString());
        if (!(data.getJob() instanceof JobVoyager j)) {
            finish();
            return;
        }
        citizen = data;
        job = j;
        gearGiven.addAll(gear());
        boolean all = true;
        for (final ItemStack stack : gearGiven) {
            all &= InventoryUtils.addItemStackToItemHandler(citizen.getInventory(), stack.copy());
        }
        check("gear", all, counts(gearGiven).toString());
    }

    private void checkConfig() {
        final String got = String.format(Locale.ROOT, "trips %d rations %d supply %.2f length %.2f dragon %.2f death %s souvenir %.2f book %.2f map %.2f books %d",
                VoyagerConfig.tripsPerLaunchWindow(), VoyagerConfig.rationsPerVoyager(), VoyagerConfig.supplyMultiplier(),
                VoyagerConfig.tripLengthMultiplier(), VoyagerConfig.dragonChance(), VoyagerConfig.permanentDeath(),
                VoyagerConfig.souvenirChance(), VoyagerConfig.endCityBookChance(), VoyagerConfig.endMapChance(),
                VoyagerConfig.bookEnchantments().size());
        final String want = String.format(Locale.ROOT, "trips %d rations %d supply %.2f length %.2f dragon %.2f death %s souvenir %.2f book %.2f map %.2f books %d",
                SEED_TRIPS, SEED_RATIONS, SEED_SUPPLY, SEED_LENGTH, loopLike() ? 0.0 : 1.0, !wounded(),
                SEED_TROPHY_CHANCE, SEED_TROPHY_CHANCE, SEED_TROPHY_CHANCE, VoyagerConfig.DEFAULT_BOOK_ENCHANTMENTS.size());
        check("config", got.equals(want) && VoyagerConfig.bookEnchantments().equals(VoyagerConfig.DEFAULT_BOOK_ENCHANTMENTS),
                "got " + got + "; want " + want + " (the default book list)");
    }

    // ---------------------------------------------------------------- the mode's setup

    private Map<ResourceLocation, Double> research() {
        final Map<ResourceLocation, Double> r = new LinkedHashMap<>();
        r.put(REACH_FOR_THE_STARS, 5.0);
        r.put(VoyagerResearch.LONG_RANGE_COMMS, 1.0);
        switch (mode) {
            case LOOP, TOWER -> r.put(VoyagerResearch.RAPID_REFIT, RAPID_REFIT);
            case DRAGON -> {
                r.put(VoyagerResearch.DRAGON_HUNT, 1.0);
                r.put(VoyagerResearch.RETURN_TO_SENDER, 1.0);
                r.put(VoyagerResearch.VOID_INSURANCE, 0.5);
            }
            case LOST, WOUNDED, WOUNDED_GATE, WOUNDED_TOWER -> {
                r.put(VoyagerResearch.DRAGON_HUNT, 1.0);
                r.put(VoyagerResearch.RETURN_TO_SENDER, 1.0);
            }
        }
        return r;
    }

    private List<ItemStack> gear() {
        final Holder<Enchantment> protection = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        final List<ItemStack> out = new ArrayList<>();
        switch (mode) {
            case LOOP, TOWER -> {
                out.add(new ItemStack(Items.DIAMOND_SWORD));
                out.add(new ItemStack(Items.DIAMOND_PICKAXE));
                out.add(new ItemStack(Items.DIAMOND_HELMET));
                final ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
                chest.enchant(protection, 4);
                out.add(chest);
                out.add(new ItemStack(Items.DIAMOND_LEGGINGS));
                out.add(new ItemStack(Items.DIAMOND_BOOTS));
            }
            case DRAGON -> {
                out.add(new ItemStack(Items.NETHERITE_SWORD));
                out.add(new ItemStack(Items.DIAMOND_PICKAXE));
                for (final Item piece : new Item[] {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS}) {
                    final ItemStack stack = new ItemStack(piece);
                    stack.enchant(protection, 4);
                    out.add(stack);
                }
            }
            case LOST, WOUNDED, WOUNDED_GATE, WOUNDED_TOWER -> {
                out.add(new ItemStack(Items.DIAMOND_SWORD));
                out.add(new ItemStack(Items.DIAMOND_PICKAXE));
                out.add(new ItemStack(Items.IRON_HELMET));
                out.add(new ItemStack(Items.IRON_CHESTPLATE));
                out.add(new ItemStack(Items.IRON_LEGGINGS));
                out.add(new ItemStack(Items.IRON_BOOTS));
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- inventories

    private static String idOf(final ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static Map<String, Integer> counts(final List<ItemStack> stacks) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                out.merge(idOf(stack), stack.getCount(), Integer::sum);
            }
        }
        return out;
    }

    private static int count(final Map<String, Integer> counts, final String id) {
        return counts.getOrDefault(id, 0);
    }

    private static List<ItemStack> stacksOf(final IItemHandler handler) {
        final List<ItemStack> out = new ArrayList<>();
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            final ItemStack stack = handler.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        return out;
    }

    private List<ItemStack> hutStacks() {
        final List<ItemStack> out = new ArrayList<>();
        for (final Map.Entry<IItemHandler, List<Integer>> entry : InventoryUtils.findAllSlotsInProviderWith(building, stack -> !stack.isEmpty()).entrySet()) {
            for (final Integer slot : entry.getValue()) {
                final ItemStack stack = entry.getKey().getStackInSlot(slot);
                if (!stack.isEmpty()) {
                    out.add(stack);
                }
            }
        }
        return out;
    }

    /** The backpack and what is worn. */
    private List<ItemStack> packStacks() {
        final InventoryCitizen inv = citizen.getInventory();
        final List<ItemStack> out = stacksOf(inv);
        for (final EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            final ItemStack worn = inv.getArmorInSlot(slot);
            if (!worn.isEmpty()) {
                out.add(worn);
            }
        }
        return out;
    }

    private List<ItemStack> hutAndPack() {
        final List<ItemStack> out = new ArrayList<>(hutStacks());
        out.addAll(packStacks());
        return out;
    }

    private List<ItemStack> graveStacks() {
        final List<ItemStack> out = new ArrayList<>();
        for (final BlockPos pos : newGraves()) {
            if (level.getBlockEntity(pos) instanceof AbstractTileEntityGrave grave) {
                out.addAll(stacksOf(grave.getInventory()));
            }
        }
        return out;
    }

    private List<ItemStack> looseStacks() {
        final List<ItemStack> out = new ArrayList<>();
        for (final ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(building.getPosition()).inflate(16.0))) {
            if (item.isAlive()) {
                out.add(item.getItem());
            }
        }
        return out;
    }

    private Set<BlockPos> newGraves() {
        final Set<BlockPos> out = new HashSet<>(colony.getGraveManager().getGraves().keySet());
        out.removeAll(gravesBefore);
        return out;
    }

    /** A Departure Point object that is not in the colony, to read a building tag into (as a reload would). */
    private BuildingVoyager blankCopy() {
        final BuildingVoyager copy = new BuildingVoyager(colony, building.getPosition());
        copy.setBuildingType(building.getBuildingType());
        return copy;
    }

    private Optional<AbstractEntityCitizen> liveEntity() {
        if (citizen == null) {
            return Optional.empty();
        }
        final Optional<AbstractEntityCitizen> entity = citizen.getEntity();
        return entity.filter(e -> e.isAlive() && !e.isRemoved());
    }

    private int stat(final String name) {
        final BuildingStatisticsModule stats = building.getFirstModuleOccurance(BuildingStatisticsModule.class);
        return stats == null ? -1 : stats.getBuildingStatisticsManager().getStatTotal(name);
    }

    private boolean isTrophy(final ItemStack stack) {
        return stack.is(Voyager.SOUVENIR_ITEM.get()) || stack.is(Voyager.END_MAP.get()) || stack.is(Items.ENCHANTED_BOOK);
    }

    private DamageSource endDamage() {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(END_DAMAGE));
    }

    // ---------------------------------------------------------------- log expectations

    private void expect(final String what, final Pattern pattern, final int from, final Consumer<Matcher> then) {
        pending.add(new Pending(what, pattern, from, tick + LINE_GRACE, then));
    }

    private void resolvePending() {
        if (pending.isEmpty()) {
            return;
        }
        for (final Pending p : new ArrayList<>(pending)) {
            final Matcher m = logs.find(p.pattern(), p.from());
            if (m != null) {
                pending.remove(p);
                p.then().accept(m);
            } else if (tick > p.deadline()) {
                pending.remove(p);
                check(p.what(), false, "the line /" + p.pattern().pattern() + "/ did not show up within " + LINE_GRACE + " ticks");
            }
        }
    }

    // ---------------------------------------------------------------- the tower's candles

    private boolean isCandle(final BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof CandleBlock && state.hasProperty(BlockStateProperties.LIT);
    }

    private boolean isLit(final BlockPos pos) {
        return isCandle(pos) && level.getBlockState(pos).getValue(BlockStateProperties.LIT);
    }

    private List<String> litCandles() {
        final List<String> out = new ArrayList<>();
        for (final BlockPos pos : candles) {
            if (isLit(pos)) {
                out.add(pos.toShortString());
            }
        }
        return out;
    }

    private List<String> darkCandles() {
        final List<String> out = new ArrayList<>();
        for (final BlockPos pos : candles) {
            if (!isLit(pos)) {
                out.add(pos.toShortString());
            }
        }
        return out;
    }

    /** A player lights or puts out one candle by hand (as flint and steel or a splash would). */
    private void setLitByHand(final BlockPos pos, final boolean lit) {
        if (isCandle(pos)) {
            level.setBlock(pos, level.getBlockState(pos).setValue(BlockStateProperties.LIT, lit), Block.UPDATE_ALL);
        }
    }

    /**
     * Every tick of the send-off and the trip: when each candle lights, how high the Voyager rises, and
     * whether every candle burns while they are out there.
     */
    private void watchTower(final Optional<AbstractEntityCitizen> entity, final boolean travelling) {
        if (departed && !travelStarted) {
            for (final BlockPos pos : candles) {
                if (!litAt.containsKey(pos) && isLit(pos)) {
                    litAt.put(pos, tick);
                }
            }
            // only the show counts: before it the Voyager may have walked up the tower's stairs
            if (entity.isPresent() && !travelling && job.isCountingDown()) {
                maxLift = Math.max(maxLift, entity.get().getY() - floorY);
                sawNoGravity |= entity.get().isNoGravity();
            }
        }
        final boolean inTheEnd = travelling || (job.isAway() && !job.isLanded() && travelStarted);
        if (travelStarted && inTheEnd && !job.isCountingDown() && tick % 20 == 0) {
            awayCandleLooks++;
            final List<String> dark = darkCandles();
            if (!dark.isEmpty() && awayCandleDark.size() < 5) {
                awayCandleDark.add("t=" + tick + " dark " + dark);
            }
        }
        final boolean counting = job.isCountingDown();
        if (!counting && wasCountingDown && job.isLanded()) {
            onSettled(entity);
        }
        wasCountingDown = counting;
    }

    /** The float down is over: the Voyager stands on the circle with gravity again, nothing holds them. */
    private void onSettled(final Optional<AbstractEntityCitizen> entity) {
        if (entity.isEmpty()) {
            settled = "no entity";
            check("star circle: back on the floor with gravity", false, settled);
            return;
        }
        final AbstractEntityCitizen e = entity.get();
        final double above = e.getY() - floorY;
        settled = String.format(Locale.ROOT, "%.2f above the floor, gravity %s, lift tag %s, held by a show %s at t=%d",
                above, !e.isNoGravity(), e.getTags().contains(Effects.LIFT_TAG), Effects.isLifted(e), tick);
        check("star circle: back on the floor with gravity", above > -0.2 && above < 0.6 && !e.isNoGravity()
                && !e.getTags().contains(Effects.LIFT_TAG) && !Effects.isLifted(e) && !e.isInvisible(), settled);
    }

    // ---------------------------------------------------------------- the observer

    private void observe() {
        final boolean alive = colony.getCitizenManager().getCivilian(citizen.getId()) != null;
        final boolean away = job.isAway();
        final boolean travelling = colony.getTravellingManager().isTravelling(citizen);
        final Optional<AbstractEntityCitizen> entity = liveEntity();
        final boolean present = entity.isPresent();
        final int entityId = present ? entity.get().getId() : -1;
        final boolean rocketAway = building.isRocketAway();
        final boolean drivenBack = job.isDrivenBack();
        final boolean trophiesRolled = job.isTrophiesRolled();
        final boolean landedMark = job.isLanded();

        if (job.getStatus() == JobVoyager.Status.BOARDING) {
            sawBoarding = true;
        }
        if (!alive && !dead) {
            onDeath();
        }
        if (away && !wasAway && !departed) {
            onDepart();
        }
        if (travelling && !wasTravelling) {
            onTravelStart();
        }
        if (!travelling && wasTravelling) {
            onTravelEnd();
        }
        if (travelling && present) {
            sawEntityWhileTravelling = true;
        }
        if (tower()) {
            watchTower(entity, travelling);
        }
        if (present && entityId != lastEntityId) {
            onNewEntity(entity.get());
        }
        if (away && present && !travelling && entity.get().isInvisible()) {
            sawInvisibleAway = true;
        }
        if (rocketAway && !wasRocketAway) {
            onLiftOff();
        }
        if (!rocketAway && wasRocketAway) {
            onLanding();
        }
        if (landedMark && !wasLandedMark) {
            onSteppedOut(entity);
        }
        if (trophiesRolled && !wasTrophiesRolled && away && !drivenBack && alive) {
            onTrophiesRolled();
        }
        if (drivenBack && !wasDrivenBack) {
            onDrivenBack(entity);
        }
        if (respawnWanted && !present && tick > discardTick) {
            respawnWanted = false;
            citizen.updateEntityIfNecessary();
            say("asked for the Voyager's entity back after taking it away: present " + liveEntity().isPresent());
        }
        if (!drivenBack && wasDrivenBack) {
            onDrivenBackCleared(entity);
        }
        if (!away && wasAway && alive) {
            onHome(entity);
        }

        wasAway = away;
        wasTravelling = travelling;
        wasRocketAway = rocketAway;
        wasDrivenBack = drivenBack;
        wasTrophiesRolled = trophiesRolled;
        wasLandedMark = landedMark;
        if (present) {
            lastEntityId = entityId;
        }
    }

    private void progress() {
        switch (phase) {
            case WAIT_DEPART -> {
                if (departed) {
                    enter(Phase.AWAY);
                } else {
                    overBudget(BUDGET_DEPART);
                }
            }
            case AWAY -> {
                if (dead) {
                    enter(Phase.WAIT_LOST);
                } else if (home) {
                    enter(Phase.WAIT_UNLOAD);
                } else if (job.isDrivenBack() || job.isTrophiesRolled()) {
                    enter(Phase.WAIT_HOME);
                } else {
                    overBudget((expectedTicksAway > 0 ? expectedTicksAway : BUDGET_DEPART) + AWAY_SLACK);
                }
            }
            case WAIT_HOME -> {
                if (secondArrival()) {
                    return;
                }
                if (dead) {
                    enter(Phase.WAIT_LOST);
                } else if (home) {
                    enter(Phase.WAIT_UNLOAD);
                } else {
                    overBudget(BUDGET_HOME);
                }
            }
            case WAIT_UNLOAD -> {
                if (secondArrival()) {
                    return;
                }
                if (tick - phaseStart >= 100 && (wounded() ? tick - phaseStart >= 200 : nothingLeftToUnload())) {
                    enter(mode == Mode.LOOP ? Phase.ABSORB : Phase.VERIFY);
                } else {
                    overBudget(BUDGET_UNLOAD);
                }
            }
            case WAIT_LOST -> {
                if (landed && landingTick > deathTick && tick - deathTick >= 100 && pending.isEmpty()) {
                    enter(Phase.VERIFY);
                } else {
                    overBudget(BUDGET_ROCKET_AFTER_DEATH);
                }
            }
            default -> {
            }
        }
    }

    /**
     * wounded-gate: a second arrival at the gate is the bug this mode is for (an AI restarted below the
     * 6 hp mark sent the Voyager through the gate again, and again): fail at once rather than at the budget.
     * The same holds for a second falling star at the tower.
     */
    private boolean secondArrival() {
        if (!noRocket()) {
            return false;
        }
        final int arrivals = logs.count(arrivalLine());
        if (arrivals <= 1) {
            return false;
        }
        check(gate() ? "one gate arrival" : "one falling star", false, arrivals + " arrivals at the " + lookName() + " by t=" + tick + ": " + diagnosis());
        finish();
        return true;
    }

    /** The ids the hut keeps in a Voyager's pack on purpose: the plan's supplies (see BuildingVoyager). */
    private Set<String> planInputs() {
        final Set<String> out = new TreeSet<>();
        for (final ItemStorage input : plan.getInput()) {
            out.add(BuiltInRegistries.ITEM.getKey(input.getItem()).toString());
        }
        return out;
    }

    /**
     * Food a worker may keep in the pack while unloading: MineColonies keeps some food (building level x 2
     * items) in every worker's inventory, so a chorus fruit from the End can stay there.
     */
    private static boolean isFood(final String id) {
        final Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return new ItemStack(item).getFoodProperties(null) != null;
    }

    /** What the trip added that is still in the pack (the plan's supplies and food may stay there). */
    private Map<String, Integer> gainedStillInPack() {
        final Map<String, Integer> now = counts(hutAndPack());
        final Map<String, Integer> pack = counts(packStacks());
        final Set<String> inputs = planInputs();
        final Map<String, Integer> out = new TreeMap<>();
        for (final Map.Entry<String, Integer> e : now.entrySet()) {
            if (e.getValue() > count(departCounts, e.getKey()) && !inputs.contains(e.getKey()) && !isFood(e.getKey())
                    && count(pack, e.getKey()) > 0) {
                out.put(e.getKey(), count(pack, e.getKey()));
            }
        }
        return out;
    }

    private boolean nothingLeftToUnload() {
        return gainedStillInPack().isEmpty();
    }

    // ---------------------------------------------------------------- edges

    private void onDepart() {
        departed = true;
        departTick = tick;
        findsAtDepart = job.getFinds().size();
        expeditionAtDepart = job.getExpedition();
        soFarAtDepart = building.expeditionsSoFar();
        departCounts = counts(hutAndPack());
        say("departed at t=" + tick + ": " + findsAtDepart + " finds on the itinerary, expedition " + expeditionAtDepart
                + ", hut and pack " + departCounts);
        check("boarding", sawBoarding, "status BOARDING seen before the departure");
        for (final Map.Entry<ResourceLocation, Double> effect : research().entrySet()) {
            checkEq("research at departure " + effect.getKey().getPath(), VoyagerResearch.strength(colony, effect.getKey()), effect.getValue());
        }
        checkEq("expedition number on the job", expeditionAtDepart, 1);
        if (tower()) {
            // the show starts on the tick the Voyager sets off: at most its first rune may be awake yet
            check("candles: not all lit before the send-off", litCandles().size() <= 1, "lit at the departure " + litCandles());
        }
        checkEq("expeditions so far on the building", soFarAtDepart, 1);
        logs.poll();
        expect("boarding line", Pattern.compile(Pattern.quote("all set - heading for the " + lookName())), 0, m -> check("boarding line", true, m.group()));
        expect("departure line", DEPARTS, 0, this::onDepartureLine);
    }

    private void onDepartureLine(final Matcher m) {
        departureLineSeen = true;
        final String look = m.group(1);
        final int expedition = Integer.parseInt(m.group(2));
        final String roll = m.group(3);
        final int finds = Integer.parseInt(m.group(4));
        final int seconds = Integer.parseInt(m.group(5));
        checkEq("departure line: look", look, lookName());
        checkEq("departure line: expedition", expedition, 1);
        checkEq("departure line: finds match the itinerary", finds, Math.max(1, findsAtDepart));
        final double refit = VoyagerResearch.strength(colony, VoyagerResearch.RAPID_REFIT);
        expectedTicksAway = ExpeditionRules.ticksAway(finds, refit, VoyagerConfig.tripLengthMultiplier());
        checkEq("departure line: time away", seconds, expectedTicksAway / 20);
        if (loopLike()) {
            final int want = ExpeditionRules.ticksAway(finds, RAPID_REFIT, SEED_LENGTH) / 20;
            final int without = ExpeditionRules.ticksAway(finds, 0.0, SEED_LENGTH) / 20;
            check("rapid refit", finds >= 2 && seconds == want && seconds < without,
                    finds < 2 ? "only " + finds + " find(s): the floor hides the refit" :
                            seconds + " s with Rapid Refit " + RAPID_REFIT + ", formula " + want + " s, " + without + " s without it");
        }
        if (!loopLike()) {
            check("dragon on the itinerary", roll.contains("fight vs " + named(EntityType.ENDER_DRAGON)), "expedition roll: " + roll);
        }
    }

    private void onTravelStart() {
        travelStarted = true;
        say("travelling from t=" + tick);
        if (tower()) {
            towerAtTravelStart();
        }
        if (mode == Mode.LOST) {
            // the deadly setup: nothing to fight with, nothing to wear, nothing to eat - and a marker
            final InventoryCitizen inv = citizen.getInventory();
            final List<String> removed = new ArrayList<>();
            for (int slot = 0; slot < inv.getSlots(); slot++) {
                final ItemStack stack = inv.getStackInSlot(slot);
                if (stack.getItem() instanceof SwordItem || stack.getItem() instanceof ArmorItem || stack.getFoodProperties(null) != null) {
                    removed.add(stack.getCount() + "x " + idOf(stack));
                    inv.setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
            for (final EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                final ItemStack worn = inv.getArmorInSlot(slot);
                if (!worn.isEmpty()) {
                    removed.add(idOf(worn) + " (worn)");
                    inv.forceClearArmorInSlot(slot, worn);
                }
            }
            final boolean gold = InventoryUtils.addItemStackToItemHandler(inv, new ItemStack(Items.GOLD_INGOT, GOLD));
            final Map<String, Integer> left = counts(packStacks());
            final boolean clean = packStacks().stream().noneMatch(s -> s.getItem() instanceof SwordItem || s.getItem() instanceof ArmorItem
                    || s.getFoodProperties(null) != null);
            check("stripped before the respawn", clean && gold, "removed " + removed + ", pack now " + left);
        } else if (wounded()) {
            // deadly enough with the gear still on: no rations, and half health once back in the world.
            // (With rations a Voyager in iron armour patches up between fights and beats even the dragon.)
            final InventoryCitizen inv = citizen.getInventory();
            int food = 0;
            for (int slot = 0; slot < inv.getSlots(); slot++) {
                final ItemStack stack = inv.getStackInSlot(slot);
                if (stack.getFoodProperties(null) != null) {
                    food += stack.getCount();
                    inv.setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
            final boolean clean = packStacks().stream().noneMatch(st -> st.getFoodProperties(null) != null);
            check("rations taken before the respawn", clean, food + " ration(s) taken, the gear stays: " + counts(packStacks()));
            if (noRocket()) {
                handLogToBuddy();
            }
        } else if (mode == Mode.DRAGON) {
            final boolean gold = InventoryUtils.addItemStackToItemHandler(citizen.getInventory(), new ItemStack(Items.GOLD_INGOT, GOLD));
            check("gold marker", gold, GOLD + " gold ingots in the pack while travelling");
        }
    }

    /**
     * The Voyager has just vanished into the shooting star: every candle burns, they lit one after another
     * round the circle, the Voyager rose high enough. Then a player snuffs one by hand: the colony tick must
     * light it again while the Voyager is away.
     */
    private void towerAtTravelStart() {
        final List<String> dark = darkCandles();
        check("candles: all lit by the send-off", dark.isEmpty(), dark.isEmpty() ? candles.size() + " candle(s) burn at t=" + tick : "dark " + dark);
        final List<Integer> ticks = new ArrayList<>();
        for (final BlockPos pos : candles) {
            ticks.add(litAt.getOrDefault(pos, -1));
        }
        boolean inOrder = !ticks.contains(-1);
        for (int i = 1; i < ticks.size() && inOrder; i++) {
            inOrder = ticks.get(i) > ticks.get(i - 1);
        }
        check("candles: lit one after another round the circle", inOrder && ticks.size() >= 4,
                "first lit at ticks " + ticks + " (in the building's order round the circle)");
        check("lifted before vanishing", maxLift >= MIN_LIFT && sawNoGravity,
                String.format(Locale.ROOT, "the feet rose %.2f blocks above the circle (want %.1f), no gravity seen %s", maxLift, MIN_LIFT, sawNoGravity));
        final Optional<AbstractEntityCitizen> gone = liveEntity();
        check("vanished: nobody left floating", gone.isEmpty(), gone.isEmpty() ? "no entity while travelling"
                : "entity " + gone.get().getId() + " still present, gravity " + !gone.get().isNoGravity());
        final BlockPos snuffed = candles.get(candles.size() - 1);
        setLitByHand(snuffed, false);
        building.onColonyTick(colony);
        check("colony tick lights a candle put out by hand while away", isLit(snuffed), snuffed.toShortString() + " lit " + isLit(snuffed));
    }

    private void onTravelEnd() {
        travelEnded = true;
        travelEndTick = tick;
        final int took = tick - departTick;
        say("travel time up at t=" + tick + " (" + took + " ticks after the departure)");
        if (expectedTicksAway > 0) {
            check("not back early", took >= expectedTicksAway - 20, took + " ticks away, the trip takes " + expectedTicksAway);
        } else {
            check("not back early", false, "the departure line was not read before the travel ended");
        }
    }

    private void onNewEntity(final AbstractEntityCitizen entity) {
        say("entity " + entity.getId() + " (was " + lastEntityId + ") at t=" + tick + ": " + (entity.isInvisible() ? "invisible" : "visible")
                + ", " + entity.getHealth() + "/" + entity.getMaxHealth() + " hp, away " + job.isAway());
        if (departed && travelEnded && travelEntityId < 0 && job.isAway()) {
            travelEntityId = entity.getId();
            if ((wounded() || mode == Mode.DRAGON) && !healthSetAfterTravel) {
                // half health before the first fight: in the dragon mode the rations have to be eaten to
                // patch up; in the wounded mode there are none left, which makes the trip a deadly one
                healthSetAfterTravel = true;
                entity.setHealth(entity.getMaxHealth() / 2.0f);
                say("respawned after the travel: health set to " + entity.getHealth() + " of " + entity.getMaxHealth());
            }
        }
        if (discarded && entity.getId() != discardedId && respawnedId < 0) {
            respawnedId = entity.getId();
            say("the Voyager is back as entity " + respawnedId + " (" + entity.getHealth() + "/" + entity.getMaxHealth() + " hp)");
        }
    }

    private void onLiftOff() {
        liftedOff = true;
        liftOffTick = tick;
        int air = 0;
        for (final BlockPos pos : rocketCells.keySet()) {
            if (level.getBlockState(pos).isAir()) {
                air++;
            }
        }
        check("lift-off: rocket cells empty", air == rocketSolid, air + " of " + rocketSolid + " rocket cells are air at t=" + tick);
        final ListTag stash = building.serializeNBT(level.registryAccess()).getList("rocket_stash", Tag.TAG_COMPOUND);
        stowedCells.clear();
        for (int i = 0; i < stash.size(); i++) {
            final CompoundTag entry = stash.getCompound(i);
            stowedCells.put(new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z")),
                    NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("state")));
        }
        check("lift-off: stash in the building tag", stash.size() == rocketSolid && stowedCells.keySet().equals(rocketCells.keySet()),
                stash.size() + " stowed blocks, the rocket's own cells " + stowedCells.keySet().equals(rocketCells.keySet()));
        // a reload while the rocket is away: the stash comes back from the tag
        try {
            final BuildingVoyager copy = blankCopy();
            copy.deserializeNBT(level.registryAccess(), building.serializeNBT(level.registryAccess()));
            check("lift-off: stash through NBT", copy.isRocketAway()
                            && copy.serializeNBT(level.registryAccess()).getList("rocket_stash", Tag.TAG_COMPOUND).equals(stash),
                    "rocket away after the round trip " + copy.isRocketAway());
        } catch (final Throwable t) {
            check("lift-off: stash through NBT", false, simpleName(t) + ": " + t.getMessage());
        }
        expect("lift-off line", LIFTED, 0, m -> checkEq("lift-off line: blocks stowed", Integer.parseInt(m.group(1)), rocketSolid));
    }

    private void onLanding() {
        landed = true;
        landingTick = tick;
        int same = 0;
        final List<String> wrong = new ArrayList<>();
        final Map<BlockPos, BlockState> wanted = stowedCells.isEmpty() ? rocketCells : stowedCells;
        for (final Map.Entry<BlockPos, BlockState> cell : wanted.entrySet()) {
            if (level.getBlockState(cell.getKey()) == cell.getValue()) {
                same++;
            } else if (wrong.size() < 5) {
                wrong.add(cell.getKey().toShortString() + " " + level.getBlockState(cell.getKey()));
            }
        }
        check("landing: the rocket is back as it was at lift-off", same == rocketSolid && !building.isRocketAway(),
                same + " of " + rocketSolid + " cells as before at t=" + tick + (wrong.isEmpty() ? "" : ", differ: " + wrong));
        expect("landing line", LANDED, 0, m -> checkEq("landing line: blocks restored", Integer.parseInt(m.group(1)), rocketSolid));
        final Optional<AbstractEntityCitizen> entity = liveEntity();
        if (mode == Mode.WOUNDED) {
            if (entity.isEmpty()) {
                check("landing: wounded", false, "no entity at the landing");
                return;
            }
            // the mod steps a driven-back Voyager out at the wounded value, whatever they healed out of
            // sight (after the respawn MineColonies' care for a hurt colonist may have had them first: the
            // old code landed one at 11 of 20 hp); the probe only reads it. The same tick or the next: at
            // most one natural healing step on top.
            final float h = entity.get().getHealth();
            final float wounded = ExpeditionRules.woundedHealth(entity.get().getMaxHealth());
            healthAtLanding = h;
            check("landing: wounded", h >= wounded - 0.01f && h <= wounded + 1.01f,
                    h + " of " + entity.get().getMaxHealth() + " hp at t=" + tick + ", the wounded value is " + wounded);
            // the walk home starts below MineColonies' 6 hp "hurt" mark: its care for hurt colonists takes
            // the Voyager over whatever the job says, and the expedition AI it hands back must not send
            // them into the End a second time
            landedLow = h < HURT_MARK;
            expect("landing: wounded line", STEPS_OUT, 0, m -> check("landing: wounded line",
                    Math.abs(Float.parseFloat(m.group(1)) - wounded) < 0.01f, m.group() + " (the wounded value is " + wounded + ")"));
        }
    }

    private void onTrophiesRolled() {
        logs.poll();
        // the fights of this trip as the log tells them, and as the job tallied them
        final Map<String, Integer> beaten = new TreeMap<>();
        for (final Matcher m : logs.findAll(BEAT)) {
            beaten.merge(m.group(1), 1, Integer::sum);
        }
        tallyAtRoll = tally();
        // the log names a mob as the chat does (its translated name), the tally keeps its id
        final Map<String, Integer> tallied = new TreeMap<>();
        for (final TripStory.Fight fight : job.getTally().fights()) {
            tallied.put(named(BuiltInRegistries.ENTITY_TYPE.get(fight.mob())), fight.count());
        }
        checkEq("tally matches the fights in the log", tallied, beaten);
        jobRoundTrip("away");
        say("trophies rolled at t=" + tick + "; the trip is a success, tally " + tallyAtRoll);
    }

    private Map<String, Integer> tally() {
        final Map<String, Integer> out = new TreeMap<>();
        for (final TripStory.Fight fight : job.getTally().fights()) {
            out.put(fight.mob().getPath(), fight.count());
        }
        return out;
    }

    /** The job through its NBT and back: every field 0.4.0 added must come back the same. */
    private void jobRoundTrip(final String when) {
        final HolderLookup.Provider provider = level.registryAccess();
        final CompoundTag tag = job.serializeNBT(provider);
        // a job without a citizen: the copy must not open a request-system store of its own
        final JobVoyager copy = new JobVoyager(null);
        copy.deserializeNBT(provider, tag);
        final String got = copy.isAway() + "/" + copy.isDrivenBack() + "/" + copy.getExpedition() + "/" + copy.getTally().save()
                + "/" + copy.isTrophiesRolled() + "/" + copy.getFinds().size() + "/" + copy.getHaul().size()
                + "/" + copy.isHomeward() + "/" + copy.isLanded();
        final String want = job.isAway() + "/" + job.isDrivenBack() + "/" + job.getExpedition() + "/" + job.getTally().save()
                + "/" + job.isTrophiesRolled() + "/" + job.getFinds().size() + "/" + job.getHaul().size()
                + "/" + job.isHomeward() + "/" + job.isLanded();
        check("job NBT round trip (" + when + ")", got.equals(want),
                "away/drivenBack/expedition/tally/trophiesRolled/finds/haul/homeward/landed " + got + (got.equals(want) ? "" : ", want " + want));
        if (!oldSavesChecked) {
            oldSavesChecked = true;
            oldSaves(tag);
        }
    }

    /**
     * Saves from before 0.4.0, made from the live job's tag (it carries the request-system token a job
     * without a citizen needs). A 0.3.9 trip saved after its last find has no tally to tell its story: it
     * must read as rolled (no trophy with a false story). A 0.4.0 save of the same moment (a tally,
     * empty: no fight won) and a 0.3.9 save with finds still ahead keep their roll to come. The keys
     * 0.4.0 added read as "not yet": not homeward, not landed.
     */
    private void oldSaves(final CompoundTag live) {
        final HolderLookup.Provider provider = level.registryAccess();
        final CompoundTag old = live.copy();
        for (final String key : List.of("trip_fights", "trophies_rolled", "expedition", "homeward", "landed", "driven_back")) {
            old.remove(key);
        }
        old.putBoolean("away", true);
        old.put("finds", new ListTag());
        final CompoundTag current = old.copy();
        current.put("trip_fights", new ListTag());
        current.putBoolean("trophies_rolled", false);
        final CompoundTag ahead = old.copy();
        final ListTag finds = new ListTag();
        finds.add(new ItemStack(Items.END_STONE, 4).save(provider));
        ahead.put("finds", finds);
        final JobVoyager past = readJob(old);
        final JobVoyager now = readJob(current);
        final JobVoyager before = readJob(ahead);
        check("0.3.9 save after the last find: no trophy roll", past.isTrophiesRolled() && !past.isHomeward() && !past.isLanded(),
                "trophies rolled " + past.isTrophiesRolled() + ", homeward " + past.isHomeward() + ", landed " + past.isLanded());
        check("0.4.0 save after the last find, no fight won: the roll still to come", !now.isTrophiesRolled(),
                "trophies rolled " + now.isTrophiesRolled());
        check("0.3.9 save with finds ahead: the roll still to come", !before.isTrophiesRolled() && before.getFinds().size() == 1,
                "trophies rolled " + before.isTrophiesRolled() + ", finds " + before.getFinds().size());
    }

    private JobVoyager readJob(final CompoundTag tag) {
        final JobVoyager copy = new JobVoyager(null);
        copy.deserializeNBT(level.registryAccess(), tag);
        return copy;
    }

    private ExpeditionLog expeditionLog() {
        return building.getFirstModuleOccurance(ExpeditionLogModule.class).getLog();
    }

    private static Map<String, Integer> logMobs(final ExpeditionLog log) {
        final Map<String, Integer> mobs = new TreeMap<>();
        for (final com.minecolonies.api.util.Tuple<EntityType<?>, Integer> mob : log.getMobs()) {
            mobs.put(EntityType.getKey(mob.getA()).getPath(), mob.getB());
        }
        return mobs;
    }

    /** An Expedition Log entry in one line: whose, how far, the fights, the loot, the gear. */
    private static String describeLog(final ExpeditionLog log) {
        return log.getName() + "/" + log.getStatus() + "/" + logMobs(log) + "/loot " + log.getLoot().size() + "/gear " + log.getEquipment().size();
    }

    /**
     * Buddy System without a second Voyager: while this one travels, the Departure Point's Expedition Log
     * goes to a crew mate who "set off later" - as launch() hands it to whoever sets off - with a fight of
     * their own and their trip under way. A Voyager driven back must leave that entry as it found it.
     * (Reset first: MineColonies' log reads a tag into its gear list, which is immutable once written.)
     */
    private void handLogToBuddy() {
        final ExpeditionLog log = expeditionLog();
        final CompoundTag tag = new CompoundTag();
        tag.putString("status", ExpeditionLog.Status.IN_PROGRESS.name());
        tag.putString("name", BUDDY);
        final ListTag mobs = new ListTag();
        final CompoundTag mob = new CompoundTag();
        mob.putString("type", "minecraft:endermite");
        mob.putInt("count", 1);
        mobs.add(mob);
        tag.put("mobs", mobs);
        log.reset();
        log.deserializeNBT(level.registryAccess(), tag);
        buddyLogAtStart = describeLog(log);
        check("expedition log handed to a crew mate", BUDDY.equals(log.getName()) && log.getStatus() == ExpeditionLog.Status.IN_PROGRESS
                && log.getMobs().size() == 1, buddyLogAtStart);
    }

    /**
     * The Expedition Log after a retreat. Its own (wounded): the fights won stay, the loot goes, the trip
     * is over. A crew mate's (wounded-gate): exactly as the crew mate left it - not rewritten, not wiped.
     */
    private void checkLogAfterRetreat() {
        final ExpeditionLog log = expeditionLog();
        final String now = describeLog(log);
        if (noRocket()) {
            checkEq("crew mate's expedition log untouched by the retreat", now, buddyLogAtStart);
            return;
        }
        check("own expedition log after the retreat", citizen.getName().equals(log.getName())
                        && log.getStatus() == ExpeditionLog.Status.COMPLETED && log.getLoot().isEmpty() && logMobs(log).equals(tally()),
                now + " (tally " + tally() + ")");
    }

    /**
     * The job's landed mark went up: the Voyager stepped out of the landing or the gate. It is saved with
     * the job and comes up once per trip. At an End Gate this is the landing: the wounded-gate mode reads
     * the health here, as the wounded mode does when the rocket stands on the pad again.
     */
    private void onSteppedOut(final Optional<AbstractEntityCitizen> entity) {
        steppedOut++;
        steppedOutTick = tick;
        say("stepped out of the " + lookName() + " at t=" + tick + " (landed mark, " + steppedOut + " time(s))"
                + (entity.isPresent() ? ", " + entity.get().getHealth() + "/" + entity.get().getMaxHealth() + " hp" : ""));
        jobRoundTrip("landed");
        if (tower()) {
            appearedAbove = entity.isPresent() ? entity.get().getY() - floorY : null;
            check("star circle: appears above the circle", entity.isPresent() && appearedAbove >= MIN_LIFT && !entity.get().isInvisible()
                            && entity.get().isNoGravity(),
                    entity.isEmpty() ? "no entity" : String.format(Locale.ROOT, "%.2f blocks above the floor, %s, gravity %s",
                            appearedAbove, entity.get().isInvisible() ? "invisible" : "visible", !entity.get().isNoGravity()));
        }
        if (!(gate() || mode == Mode.WOUNDED_TOWER)) {
            return;
        }
        final String arrival = gate() ? "gate arrival" : "star circle arrival";
        if (entity.isEmpty()) {
            check(arrival + ": wounded", false, "no entity at the arrival");
            return;
        }
        // as at the landing: the mod steps the Voyager out at the wounded value, the probe only reads it,
        // the same tick or the next (at most one natural healing step on top)
        final float h = entity.get().getHealth();
        final float wounded = ExpeditionRules.woundedHealth(entity.get().getMaxHealth());
        healthAtLanding = h;
        landedLow = h < HURT_MARK;
        check(arrival + ": wounded", h >= wounded - 0.01f && h <= wounded + 1.01f && !entity.get().isInvisible(),
                h + " of " + entity.get().getMaxHealth() + " hp at t=" + tick + ", the wounded value is " + wounded
                        + ", " + (entity.get().isInvisible() ? "invisible" : "visible"));
        expect(arrival + ": wounded line", STEPS_OUT, 0, m -> check(arrival + ": wounded line",
                Math.abs(Float.parseFloat(m.group(1)) - wounded) < 0.01f, m.group() + " (the wounded value is " + wounded + ")"));
    }

    private void onDrivenBack(final Optional<AbstractEntityCitizen> entity) {
        drivenBackTick = tick;
        say("driven back at t=" + tick + (entity.isPresent() ? ", " + entity.get().getHealth() + "/" + entity.get().getMaxHealth() + " hp" : ""));
        if (!wounded()) {
            check("driven back", false, "only the wounded modes turn permanent death off");
            return;
        }
        jobRoundTrip("driven back");
        checkLogAfterRetreat();
        if (entity.isPresent()) {
            final float wounded = ExpeditionRules.woundedHealth(entity.get().getMaxHealth());
            check("driven back: wounded", Math.abs(entity.get().getHealth() - wounded) < 0.01f,
                    entity.get().getHealth() + " of " + entity.get().getMaxHealth() + " hp, the wounded value is " + wounded);
        }
        check("driven back: job state", job.isDrivenBack() && job.isTrophiesRolled() && job.getFinds().isEmpty() && job.getHaul().isEmpty(),
                "drivenBack " + job.isDrivenBack() + ", trophiesRolled " + job.isTrophiesRolled() + ", finds " + job.getFinds().size()
                        + ", haul " + job.getHaul().size());
        if (entity.isPresent()) {
            // a reload on the way home: the entity goes, and comes back at full health
            discarded = true;
            discardTick = tick;
            discardedId = entity.get().getId();
            entity.get().remove(Entity.RemovalReason.DISCARDED);
            respawnWanted = true;
            say("took entity " + discardedId + " away after the retreat, as a reload would");
        }
    }

    private void onDrivenBackCleared(final Optional<AbstractEntityCitizen> entity) {
        if (entity.isEmpty()) {
            check("home wounded: health", false, "no entity when the retreat was over");
            return;
        }
        final float h = entity.get().getHealth();
        final float max = entity.get().getMaxHealth();
        final float wounded = ExpeditionRules.woundedHealth(max);
        healthAtHomeEdge = h;
        maxHealthAtHome = max;
        // stepped out at the wounded value (checked at the landing); on the walk from the pad to the hut
        // natural regeneration works (about 1 hp in 100 ticks), as for any hurt colonist - held below
        // MineColonies' 6 hp mark the Voyager would never be handed back by its care, so never get home
        check("home wounded: health", h >= wounded && h < max,
                h + " of " + max + " hp, wounded value " + wounded + ", " + (tick - drivenBackTick) + " ticks after the retreat");
    }

    private void onHome(final Optional<AbstractEntityCitizen> entity) {
        home = true;
        homeTick = tick;
        // the test colony has no restaurant: a colonist who comes home hungry goes looking for one (and
        // wanders the colony for good) before the worker AI gets to unload the haul. A real colony feeds
        // them; here the probe does.
        say("home at t=" + tick + " with saturation " + citizen.getSaturation() + ": fed to the full, the colony has no restaurant");
        citizen.setSaturation(ICitizenData.MAX_SATURATION);
        final double dist = entity.isPresent() ? Math.sqrt(entity.get().blockPosition().distSqr(building.getPosition())) : -1;
        check("home: back visible by the hut", entity.isPresent() && !entity.get().isInvisible() && dist <= 16.0,
                entity.isEmpty() ? "no entity" : (entity.get().isInvisible() ? "invisible" : "visible") + ", " + (int) dist + " blocks from the hut at t=" + tick);
        checkEq("home: trips completed", stat(BuildingVoyager.STAT_TRIPS_COMPLETED), wounded() ? 0 : 1);
        // the walk is over: the next trip must not start out "landed"
        check("home: landed mark cleared", !job.isLanded(), "landed " + job.isLanded() + ", stepped out " + steppedOut + " time(s)");
        if (tower()) {
            check("home: walked with gravity", entity.isPresent() && !entity.get().isNoGravity() && !entity.get().getTags().contains(Effects.LIFT_TAG),
                    entity.isEmpty() ? "no entity" : "gravity " + !entity.get().isNoGravity() + ", lift tag " + entity.get().getTags().contains(Effects.LIFT_TAG));
            check("home: candles out", litCandles().isEmpty(), "lit " + litCandles());
        }
    }

    private void onDeath() {
        dead = true;
        deathTick = tick;
        say("the Voyager is no longer a citizen of the colony at t=" + tick);
        if (loopLike() || wounded()) {
            check("survived", false, "the Voyager died in mode " + modeWord);
        }
    }

    // ---------------------------------------------------------------- the absorb fallback (loop)

    private int absorbWait = -1;

    /**
     * A blow hurt() refused is worked out by hand: armour, then the protection enchantments. MineColonies'
     * own helper does that through NeoForge's damage container, which only exists inside hurt(); with a
     * Protection chestplate worn it peeks an empty stack. The chestplate is worn for a few ticks (the armour
     * attribute follows the slot on the entity's tick), then both are asked about the same blow.
     */
    private void absorbStep() {
        final Optional<AbstractEntityCitizen> entity = liveEntity();
        if (entity.isEmpty()) {
            check("absorb fallback", false, "no entity");
            enter(Phase.VERIFY);
            return;
        }
        final InventoryCitizen inv = citizen.getInventory();
        if (absorbWait < 0) {
            int slot = -1;
            for (int i = 0; i < inv.getSlots(); i++) {
                if (inv.getStackInSlot(i).is(Items.DIAMOND_CHESTPLATE)) {
                    slot = i;
                    break;
                }
            }
            if (slot >= 0) {
                inv.transferArmorToSlot(EquipmentSlot.CHEST, slot);
            }
            absorbWait = tick;
            say("absorb check: chestplate " + (slot >= 0 ? "worn from slot " + slot : "not in the pack") + ", now " + idOf(inv.getArmorInSlot(EquipmentSlot.CHEST)));
            return;
        }
        if (tick - absorbWait < 10) {
            return;
        }
        final AbstractEntityCitizen worker = entity.get();
        final DamageSource source = endDamage();
        final float blow = 10.0f;
        final float protection = EnchantmentHelper.getDamageProtection(level, worker, source);
        String own;
        try {
            own = "gives " + worker.calculateDamageAfterAbsorbs(source, blow);
        } catch (final Throwable t) {
            own = "throws " + simpleName(t);
        }
        say("absorb check: MineColonies' calculateDamageAfterAbsorbs outside hurt(), Protection " + protection + " worn: " + own);
        final float armourOnly = CombatRules.getDamageAfterAbsorb(worker, blow, source, worker.getArmorValue(),
                (float) worker.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        final float want = CombatRules.getDamageAfterMagicAbsorb(armourOnly, protection);
        try {
            final float got = EntityAIWorkVoyager.afterAbsorbs(worker, source, blow);
            check("absorb fallback", protection > 0.0f && Math.abs(got - want) < 1.0e-4f && got < armourOnly,
                    "a " + blow + " hp blow: " + got + " hp (armour " + worker.getArmorValue() + " alone " + armourOnly + ", with protection " + want + ")");
        } catch (final Throwable t) {
            check("absorb fallback", false, "afterAbsorbs throws " + simpleName(t) + ": " + t.getMessage());
        }
        inv.moveArmorToInventory(EquipmentSlot.CHEST);
        enter(Phase.VERIFY);
    }

    // ---------------------------------------------------------------- verify

    private void verify() {
        say("verify at t=" + tick + ", hut " + counts(hutStacks()) + ", pack " + counts(packStacks()));
        check("departure line read", departureLineSeen, "");
        // an empty loot roll is nothing to carry: the pack's "no room" warning must not fire for one
        checkEq("no warning about an empty stack", logs.count("no room in the pack for 0x"), 0);
        switch (mode) {
            case LOOP -> verifyLoop();
            case DRAGON -> verifyDragon();
            case LOST -> verifyLost();
            case WOUNDED, WOUNDED_GATE, WOUNDED_TOWER -> verifyWounded();
            case TOWER -> verifyLoop();
        }
        if (tower()) {
            verifyTower();
        }
        if (!pending.isEmpty()) {
            for (final Pending p : pending) {
                check(p.what(), false, "the line /" + p.pattern().pattern() + "/ never showed up");
            }
            pending.clear();
        }
    }

    private void verifyAwayAndBack() {
        check("away: no entity while travelling", travelStarted && !sawEntityWhileTravelling, "travelling seen " + travelStarted);
        check("away: back in the world out of sight", sawInvisibleAway, "present and invisible while away after the travel");
        if (noRocket()) {
            checkEq("no rocket at the " + lookName(), logs.count("rocket coming in to land at") + "/" + liftedOff + "/" + landed, "0/false/false");
            check("stepped out once (the landed mark)", steppedOut == 1 && logs.count(arrivalLine()) == 1,
                    steppedOut + " time(s), at t=" + steppedOutTick + ", " + logs.count(arrivalLine()) + " arrival line(s)");
            return;
        }
        check("rocket lifted off and landed", liftedOff && landed && landingTick > liftOffTick, "lift-off t=" + liftOffTick + ", landing t=" + landingTick);
        check("stepped out once (the landed mark)", steppedOut == 1 && steppedOutTick >= landingTick, steppedOut + " time(s), at t=" + steppedOutTick);
    }

    private void verifyUnloaded() {
        final Map<String, Integer> now = counts(hutAndPack());
        final Map<String, Integer> hut = counts(hutStacks());
        final Set<String> inputs = planInputs();
        final List<String> missing = new ArrayList<>();
        final Map<String, Integer> gained = new TreeMap<>();
        for (final Map.Entry<String, Integer> e : now.entrySet()) {
            final int more = e.getValue() - count(departCounts, e.getKey());
            if (more > 0) {
                gained.put(e.getKey(), more);
                if (count(hut, e.getKey()) == 0 && !inputs.contains(e.getKey()) && !isFood(e.getKey())) {
                    missing.add(e.getKey());
                }
            }
        }
        final Map<String, Integer> inPack = gainedStillInPack();
        check("unloaded into the hut", !gained.isEmpty() && missing.isEmpty() && inPack.isEmpty(),
                "gained " + gained + (missing.isEmpty() ? "" : ", not in the hut " + missing)
                        + (inPack.isEmpty() ? "" : ", still in the pack " + inPack) + " (the plan's supplies " + planInputs() + " and food may stay in the pack)");
    }

    private void verifyLoop() {
        verifyAwayAndBack();
        check("home", home, "home at t=" + homeTick);
        verifyUnloaded();
        checkEq("trips completed", stat(BuildingVoyager.STAT_TRIPS_COMPLETED), 1);
        checkEq("deaths", stat("voyager_deaths"), 0);
        checkEq("one 'finished the expedition' line", logs.count(FINISHED), 1);

        final List<ItemStack> hut = hutStacks();
        final Map<String, Integer> tallyNow = tally();
        final List<ItemStack> souvenirs = hut.stream().filter(s -> s.is(Voyager.SOUVENIR_ITEM.get())).toList();
        final List<ItemStack> books = hut.stream().filter(s -> s.is(Items.ENCHANTED_BOOK)).toList();
        final List<ItemStack> maps = hut.stream().filter(s -> s.is(Voyager.END_MAP.get())).toList();
        checkEq("one souvenir in the hut", souvenirs.size(), 1);
        if (souvenirs.size() == 1) {
            final ItemStack souvenir = souvenirs.get(0);
            final TripStory story = souvenir.get(Voyager.TRIP_STORY.get());
            check("souvenir story", story != null && story.voyager().equals(citizen.getName()) && story.expedition() == 1
                            && storyLook().equals(story.look()) && !EndPlace.DRAGONS_WAKE.id().equals(story.place())
                            && EndPlace.byId(story.place()) != null && fights(story).equals(tallyNow),
                    story == null ? "no story" : "place " + story.place() + ", by " + story.voyager() + ", expedition " + story.expedition()
                            + ", look " + story.look() + ", day " + story.day() + ", fights " + fights(story) + " (tally " + tallyNow + ")");
            check("souvenir name", souvenir.has(DataComponents.ITEM_NAME), souvenir.getHoverName().getString());
        }
        checkEq("one enchanted book in the hut", books.size(), 1);
        if (books.size() == 1) {
            final ItemEnchantments stored = books.get(0).getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            final List<String> ids = new ArrayList<>();
            stored.keySet().forEach(h -> ids.add(h.unwrapKey().map(k -> k.location().toString()).orElse("?")));
            check("book from the list, never Mending", stored.size() == 1 && VoyagerConfig.bookEnchantments().containsAll(ids)
                    && !ids.contains("minecraft:mending"), "stored " + ids);
        }
        checkEq("one map of the End in the hut", maps.size(), 1);
        if (maps.size() == 1) {
            final ItemStack map = maps.get(0);
            final TripStory story = map.get(Voyager.TRIP_STORY.get());
            check("map of the End", story != null && story.expedition() == 1 && !map.has(DataComponents.MAP_ID),
                    story == null ? "no story" : "story place " + story.place() + ", map id " + map.has(DataComponents.MAP_ID));
        }
        expeditionLogTrophies(1, 1, 1);
        if (tallyAtRoll != null) {
            checkEq("tally kept until home", tallyNow, tallyAtRoll);
        }

        jobRoundTrip("home");
        final CompoundTag tag = building.serializeNBT(level.registryAccess());
        check("building tag after home", tag.getInt("expeditions") == 1 && tag.getList("rocket_stash", Tag.TAG_COMPOUND).isEmpty(),
                "expeditions " + tag.getInt("expeditions") + ", rocket stash " + tag.getList("rocket_stash", Tag.TAG_COMPOUND).size());
        // the counter through the tag, on a copy (a live building cannot read a tag twice: MineColonies'
        // Expedition Log keeps its gear list immutable once written)
        try {
            final BuildingVoyager copy = blankCopy();
            copy.deserializeNBT(level.registryAccess(), tag);
            final int readBack = copy.expeditionsSoFar();
            final int next = copy.nextExpeditionNumber();
            final BuildingVoyager again = blankCopy();
            again.deserializeNBT(level.registryAccess(), copy.serializeNBT(level.registryAccess()));
            check("building NBT round trip: expedition counter", readBack == 1 && next == 2 && again.expeditionsSoFar() == 2,
                    "read back " + readBack + ", next number " + next + ", after a second round trip " + again.expeditionsSoFar());
        } catch (final Throwable t) {
            check("building NBT round trip: expedition counter", false, simpleName(t) + ": " + t.getMessage());
        }
    }

    /** The look a trophy's story must name for this mode. */
    private String storyLook() {
        return gate() ? TripStory.LOOK_END_GATE : tower() ? TripStory.LOOK_WIZARD_TOWER : TripStory.LOOK_LAUNCHPAD;
    }

    /**
     * The Wizard's Tower, after the trip: the candles burned all the way, the falling star came once, the
     * Voyager stood on the floor with gravity when it was over, and the candles are out. Then the colony
     * tick's repairs at home: a candle a player lit by hand goes out again, and a Voyager a show left
     * floating (the lift tag saved with them, no show holding them - as after a restart) is set down.
     */
    private void verifyTower() {
        check("candles: all burned while away", awayCandleLooks > 0 && awayCandleDark.isEmpty(),
                awayCandleLooks + " look(s) while away" + (awayCandleDark.isEmpty() ? ", never a dark one" : ", " + awayCandleDark));
        checkEq("one falling star", logs.count(TOWER_ARRIVAL), 1);
        check("star circle: appeared above, settled on the floor", appearedAbove != null && settled != null,
                "appeared " + appearedAbove + " above the floor; settled: " + settled);
        check("candles out after the homecoming", litCandles().isEmpty(), "lit " + litCandles());
        final Optional<AbstractEntityCitizen> entity = liveEntity();
        if (entity.isEmpty()) {
            check("tower repairs at home", false, "no entity");
            return;
        }
        final BlockPos lit = candles.get(0);
        setLitByHand(lit, true);
        final boolean litByHand = isLit(lit);
        building.onColonyTick(colony);
        check("colony tick puts out a candle lit by hand at home", litByHand && !isLit(lit), lit.toShortString() + " lit by hand " + litByHand + ", lit after the tick " + isLit(lit));
        final AbstractEntityCitizen e = entity.get();
        e.addTag(Effects.LIFT_TAG);
        e.setNoGravity(true);
        building.onColonyTick(colony);
        check("colony tick sets down a Voyager left floating", !e.isNoGravity() && !e.getTags().contains(Effects.LIFT_TAG),
                "gravity " + !e.isNoGravity() + ", lift tag " + e.getTags().contains(Effects.LIFT_TAG));
    }

    private Map<String, Integer> fights(final TripStory story) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final TripStory.Fight fight : story.fights()) {
            out.put(fight.mob().getPath(), fight.count());
        }
        return out;
    }

    /** The Expedition Log lists exactly the trophies that came home. */
    private void expeditionLogTrophies(final int souvenirs, final int books, final int maps) {
        int s = 0, b = 0, m = 0;
        for (final ItemStorage loot : expeditionLog().getLoot()) {
            final ItemStack stack = loot.getItemStack();
            if (stack.is(Voyager.SOUVENIR_ITEM.get())) {
                s += loot.getAmount();
            } else if (stack.is(Items.ENCHANTED_BOOK)) {
                b += loot.getAmount();
            } else if (stack.is(Voyager.END_MAP.get())) {
                m += loot.getAmount();
            }
        }
        checkEq("expedition log lists the trophies (souvenir/book/map)", s + "/" + b + "/" + m, souvenirs + "/" + books + "/" + maps);
    }

    /** Rations: back in the world at half health, the Voyager eats from the pack before the first fight. */
    private void verifyRationsEaten() {
        final int firstAte = logs.indexOf("ration(s) and patched up", 0);
        int firstFight = Integer.MAX_VALUE;
        for (final Pattern fight : new Pattern[] {BEAT, TURNS_BACK, DRIVEN_BACK, LOST_IN_END}) {
            final int at = logs.indexOf(fight, 0);
            if (at >= 0) {
                firstFight = Math.min(firstFight, at);
            }
        }
        check("rations eaten before the first fight", healthSetAfterTravel && firstAte >= 0 && firstAte < firstFight,
                firstAte < 0 ? "no 'ate N ration(s)' line" : logs.lines().get(firstAte));
    }

    private void verifyDragon() {
        verifyRationsEaten();
        check("dragon line", logs.any("has the dragon on the itinerary"), "has the dragon on the itinerary");
        check("dragon fight line", logs.any("faces the dragon!"), "faces the dragon!");
        final boolean won = logs.any("beat " + named(EntityType.ENDER_DRAGON) + " in ");
        if (dead || !won) {
            say("dragon branch: lost (dead " + dead + ", won line " + won + ")");
            check("dragon branch", dead, dead ? "lost" : "neither a win nor a loss");
            if (dead) {
                verifyLostChecks();
            }
            check("branch", dead, "lost");
            return;
        }
        verifyAwayAndBack();
        check("home", home, "home at t=" + homeTick);
        verifyUnloaded();
        final Map<String, Integer> gained = new TreeMap<>();
        final Map<String, Integer> now = counts(hutAndPack());
        for (final String id : List.of("minecraft:dragon_head", "minecraft:dragon_breath")) {
            gained.put(id, count(now, id) - count(departCounts, id));
        }
        check("dragon's hoard in the hut", gained.get("minecraft:dragon_head") >= 1 && gained.get("minecraft:dragon_breath") >= 3, "gained " + gained);
        final Map<String, Integer> tallyNow = tally();
        check("tally has the dragon", tallyNow.containsKey(DRAGON), "tally " + tallyNow);
        final List<ItemStack> souvenirs = hutStacks().stream().filter(s -> s.is(Voyager.SOUVENIR_ITEM.get())).toList();
        final TripStory story = souvenirs.size() == 1 ? souvenirs.get(0).get(Voyager.TRIP_STORY.get()) : null;
        check("Dragon's Wake souvenir", story != null && EndPlace.DRAGONS_WAKE.id().equals(story.place()) && fights(story).containsKey(DRAGON),
                souvenirs.size() + " souvenir(s)" + (story == null ? "" : ", place " + story.place() + ", fights " + fights(story)
                        + ", named " + souvenirs.get(0).getHoverName().getString()));
        checkEq("trips completed", stat(BuildingVoyager.STAT_TRIPS_COMPLETED), 1);
        expeditionLogTrophies(1, 1, 1);
        check("branch", true, "win");
    }

    private void verifyLost() {
        check("dragon on the itinerary line", logs.any("has the dragon on the itinerary"), "");
        verifyLostChecks();
    }

    /** A Voyager lost in the End: Return to Sender, a grave, the rocket alone, nothing left on the job. */
    private void verifyLostChecks() {
        final Matcher lost = logs.find(LOST_IN_END, 0);
        check("lost line", lost != null && dead && endMobNames().contains(lost.group(1)),
                lost == null ? "no 'was lost in the End' line" : lost.group() + " (a mob by its name: " + endMobNames().contains(lost.group(1)) + ")");
        checkEq("stats deaths/retreats/trips", stat("voyager_deaths") + "/" + stat("voyager_retreats") + "/" + stat(BuildingVoyager.STAT_TRIPS_COMPLETED), "1/0/0");
        final Map<String, Integer> hut = counts(hutStacks());
        final Map<String, Integer> pack = counts(packStacks());
        check("return to sender", logs.any("were returned to the") && count(hut, "minecraft:gold_ingot") == GOLD
                        && count(hut, "minecraft:diamond_pickaxe") >= 1 && pack.isEmpty(),
                "line " + logs.any("were returned to the") + ", hut gold " + count(hut, "minecraft:gold_ingot") + ", pickaxe "
                        + count(hut, "minecraft:diamond_pickaxe") + ", pack " + pack);
        // the trip is over on the job the AI held: no itinerary, no haul, not away, no trophy roll to come
        check("nothing left on the job", job.getFinds().isEmpty() && job.getHaul().isEmpty() && !job.isAway()
                        && !job.isDrivenBack() && job.isTrophiesRolled(),
                "finds " + job.getFinds().size() + ", haul " + job.getHaul().size() + ", away " + job.isAway()
                        + ", driven back " + job.isDrivenBack() + ", trophies rolled " + job.isTrophiesRolled());
        final Set<BlockPos> graves = newGraves();
        final boolean noRoom = logs.any("No room for a grave");
        check("grave", graves.size() == 1 || noRoom, graves.size() + " new grave(s) " + graves + ", no-room line " + noRoom);
        for (final BlockPos pos : graves) {
            if (level.getBlockEntity(pos) instanceof AbstractTileEntityGrave grave && grave.getGraveData() != null) {
                // MineColonies takes the job off a citizen who dies (AbstractJob.onRemoval), so the record
                // normally holds none; if it holds one, the trip in it must be over
                final CompoundTag record = grave.getGraveData().getCitizenDataNBT();
                final CompoundTag jobTag = findCompoundWith(record, "away");
                check("grave keeps no trip in progress", record != null && (jobTag == null || !jobTag.getBoolean("away")
                                && jobTag.getList("finds", Tag.TAG_COMPOUND).isEmpty() && jobTag.getList("haul", Tag.TAG_COMPOUND).isEmpty()
                                && jobTag.getBoolean("trophies_rolled") && !jobTag.getBoolean("driven_back")),
                        record == null ? "no citizen record" : jobTag == null ? "the citizen record (" + record.getAllKeys().size()
                                + " keys) holds no job: MineColonies took it on the death" : "a job, away " + jobTag.getBoolean("away") + ", finds "
                                + jobTag.getList("finds", Tag.TAG_COMPOUND).size() + ", haul " + jobTag.getList("haul", Tag.TAG_COMPOUND).size()
                                + ", trophies_rolled " + jobTag.getBoolean("trophies_rolled") + ", driven_back " + jobTag.getBoolean("driven_back"));
            } else {
                check("grave keeps no trip in progress", false, "no grave data at " + pos.toShortString());
            }
        }
        final int gold = count(hut, "minecraft:gold_ingot") + count(counts(graveStacks()), "minecraft:gold_ingot")
                + count(counts(looseStacks()), "minecraft:gold_ingot");
        checkEq("gold: hut + grave + loose", gold, GOLD);
        check("rocket home alone", landed && landingTick > deathTick && landingTick - deathTick <= BUDGET_ROCKET_AFTER_DEATH && !building.isRocketAway()
                        && logs.find(ROCKET_ALONE, 0) != null,
                "death t=" + deathTick + ", landing t=" + landingTick + ", line " + (logs.find(ROCKET_ALONE, 0) != null));
        final List<ItemStack> everywhere = new ArrayList<>(hutStacks());
        everywhere.addAll(packStacks());
        everywhere.addAll(graveStacks());
        everywhere.addAll(looseStacks());
        final long trophies = everywhere.stream().filter(this::isTrophy).count();
        checkEq("no trophies for a lost Voyager", trophies, 0L);
        checkEq("server log: no trophies", logs.count("brings something home to remember"), 0);
        expeditionLogTrophies(0, 0, 0);
    }

    private static CompoundTag findCompoundWith(final CompoundTag tag, final String key) {
        if (tag == null) {
            return null;
        }
        if (tag.contains(key)) {
            return tag;
        }
        for (final String name : tag.getAllKeys()) {
            final Tag child = tag.get(name);
            if (child instanceof CompoundTag compound) {
                final CompoundTag found = findCompoundWith(compound, key);
                if (found != null) {
                    return found;
                }
            } else if (child instanceof ListTag list) {
                for (final Tag element : list) {
                    if (element instanceof CompoundTag compound) {
                        final CompoundTag found = findCompoundWith(compound, key);
                        if (found != null) {
                            return found;
                        }
                    }
                }
            }
        }
        return null;
    }

    private void verifyWounded() {
        final Matcher driven = logs.find(DRIVEN_BACK, 0);
        check("driven back line", driven != null && endMobNames().contains(driven.group(1)),
                driven == null ? "none" : driven.group() + " (a mob by its name, from " + endMobNames() + ")");
        // after the respawn the new entity is set back to the wounded value (the line names its health)
        final Matcher rewound = logs.find(REWOUNDED, 0);
        final int woundedHp = (int) ExpeditionRules.woundedHealth(maxHealthAtHome > 0.0f ? maxHealthAtHome : 20.0f);
        check("respawn on the way home keeps the wound", discarded && respawnedId >= 0 && respawnedId != discardedId && rewound != null
                        && Integer.parseInt(rewound.group(1)) == woundedHp,
                "entity " + discardedId + " taken away, back as " + respawnedId + (rewound != null ? ": " + rewound.group() : ", no re-wound line")
                        + " (wounded value " + woundedHp + " hp)");
        final Matcher homeLine = logs.find(HOME_WOUNDED, 0);
        check("home wounded line", homeLine != null, homeLine == null ? "none" : homeLine.group());
        check("home wounded: health measured", healthAtHomeEdge != null, healthAtHomeEdge == null ? "the retreat never ended"
                : healthAtHomeEdge + " of " + maxHealthAtHome + " hp");
        checkEq("stats retreats/deaths/trips", stat("voyager_retreats") + "/" + stat("voyager_deaths") + "/" + stat(BuildingVoyager.STAT_TRIPS_COMPLETED), "1/0/0");
        checkEq("no grave", newGraves().size(), 0);
        check("nobody lost, nothing sent back", !logs.any("was lost in the End") && !logs.any("were returned to the"), "");
        final Map<String, Integer> now = counts(hutAndPack());
        final List<String> gearMissing = new ArrayList<>();
        for (final ItemStack given : gearGiven) {
            if (count(now, idOf(given)) < 1) {
                gearMissing.add(idOf(given));
            }
        }
        check("gear kept", gearMissing.isEmpty(), gearMissing.isEmpty() ? "every piece in the pack, worn or in the hut" : "missing " + gearMissing);
        final Map<String, Integer> more = new TreeMap<>();
        for (final Map.Entry<String, Integer> e : now.entrySet()) {
            if (e.getValue() > count(departCounts, e.getKey())) {
                more.put(e.getKey(), e.getValue() - count(departCounts, e.getKey()));
            }
        }
        check("empty-handed", more.isEmpty() && job.getHaul().isEmpty(), "gained " + more + ", haul " + job.getHaul().size());
        final long trophies = hutAndPack().stream().filter(this::isTrophy).count();
        checkEq("no trophies for a retreat", trophies, 0L);
        expeditionLogTrophies(0, 0, 0);
        if (noRocket()) {
            final int arrivals = logs.count(arrivalLine());
            checkEq(gate() ? "no rocket at a gate" : "no rocket at a tower", logs.count("rocket coming in to land at") + "/" + liftedOff + "/" + landed, "0/false/false");
            check(gate() ? "one gate arrival, home on foot below the hurt mark" : "one falling star, home on foot below the hurt mark",
                    landedLow && home && arrivals == 1 && steppedOut == 1,
                    "stepped out at " + healthAtLanding + " hp (below " + HURT_MARK + ": " + landedLow + "), home " + home + ", " + arrivals
                            + (gate() ? " gate arrival(s)" : " falling star(s)") + ", landed mark " + steppedOut + " time(s)");
        } else {
            check("rocket back", landed && !building.isRocketAway(), "landing t=" + landingTick);
            final int landings = logs.count("rocket coming in to land at");
            check("one landing, home on foot below the hurt mark", landedLow && home && landings == 1 && steppedOut == 1,
                    "landed at " + healthAtLanding + " hp (below " + HURT_MARK + ": " + landedLow + "), home " + home + ", " + landings
                            + " landing(s), landed mark " + steppedOut + " time(s)");
        }
        // a retreat finishes no expedition, and the AI restarted on the way home must not announce one
        checkEq("no 'finished the expedition' line for a retreat", logs.count(FINISHED), 0);
        check("still the Voyager", building.getAllAssignedCitizen().contains(citizen) && citizen.getJob() == job, "");
        final Matcher turn = logs.find(TURNS_BACK, 0);
        if (turn != null) {
            say("retreat report: turned back from " + turn.group(1) + " at " + turn.group(2) + " of " + turn.group(3) + " hp after "
                    + turn.group(4) + " blows; the worst-blow estimate was " + turn.group(5) + " hp (MineColonies caps one blow at "
                    + (Float.parseFloat(turn.group(3)) / 5.0f) + " hp before armour)");
        }
        check("retreat line", turn != null && endMobNames().contains(turn.group(1)), turn == null ? "no 'turns back from' line" : turn.group());
    }
}
