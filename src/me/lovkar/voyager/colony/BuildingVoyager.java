package me.lovkar.voyager.colony;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.crafting.IRecipeStorage;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.crafting.MultiOutputRecipe;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.api.util.constant.EquipmentLevelConstants;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import com.minecolonies.core.colony.buildings.modules.AbstractCraftingBuildingModule;
import com.minecolonies.core.colony.buildings.modules.BuildingStatisticsModule;
import com.minecolonies.core.colony.buildings.modules.MinimumStockModule;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import me.lovkar.voyager.Voyager;
import me.lovkar.voyager.VoyagerConfig;
import me.lovkar.voyager.ai.ExpeditionRules;
import me.lovkar.voyager.fx.Effects;
import me.lovkar.voyager.trophy.TripStory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The Departure Point. Whether it was built as a Launchpad, an End Gate or a Wizard's Tower only
 * changes the look (and the send-off effects); the work is the same: one expedition per launch window.
 */
public class BuildingVoyager extends AbstractBuilding {

    public static final String TAG_DEPARTURE = "departure";
    /** Every block of the rocket carries this tag; they leave with the Voyager and come back with them. */
    public static final String TAG_ROCKET = "rocket";
    /** Heart of the End Gate's ring, where the vortex spins. */
    public static final String TAG_GATE = "gate";
    /** Every pane of the End Gate's portal film. */
    public static final String TAG_PORTAL = "portal";
    /** The floor block of the Wizard's Tower's star circle, right under the departure cell: what makes the tower one. */
    public static final String TAG_CIRCLE = "circle";
    /** Every candle on a rune stone round the star circle (written unlit; they burn while a Voyager is in the End). */
    public static final String TAG_CANDLE = "candle";
    /** Vanilla's invisible light source, full strength: what makes the portal glow. */
    private static final BlockState GATE_LIGHT = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
    /** The stat a Voyager's homecoming adds to (the hut's statistics tab shows it). */
    public static final String STAT_TRIPS_COMPLETED = "trips_completed";
    private static final String TAG_TRIPS = "trips";
    private static final String TAG_EXPEDITIONS = "expeditions";
    private static final String TAG_PERIOD_DAY = "period_day";
    private static final String TAG_STASH = "rocket_stash";
    private static final int MAX_LEVEL = 5;
    private static final int SILENT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private int periodDay = 0;
    private int trips = 0;
    /**
     * Expeditions launched from here, ever (unlike {@link #trips}, which a new launch window resets):
     * the number a trophy's story gives its trip. -1 until known - a Departure Point from before
     * 0.4.0 starts from its completed-trips stat (see {@link #expeditionsSoFar()}).
     */
    private int expeditions = -1;
    private long snapTime = 0L;
    /** Transient: the empty rocket's landing is already playing. */
    private boolean returningEmpty = false;
    /** The rocket's blocks while it is away, in the order they were taken. */
    private final List<StashedBlock> stash = new ArrayList<>();

    private record StashedBlock(BlockPos pos, BlockState state) {
    }

    public BuildingVoyager(final @NotNull IColony colony, final BlockPos pos) {
        super(colony, pos);
        keepX.put(stack -> ItemStackUtils.hasEquipmentLevel(stack, ModEquipmentTypes.sword.get(), 0, getMaxEquipmentLevel()), new Tuple<>(1, true));
        keepX.put(stack -> ItemStackUtils.hasEquipmentLevel(stack, ModEquipmentTypes.pickaxe.get(), 0, getMaxEquipmentLevel()), new Tuple<>(1, true));
        for (final EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            keepX.put(stack -> !ItemStackUtils.isEmpty(stack) && stack.getItem() instanceof ArmorItem armor
                    && armor.getEquipmentSlot() == slot, new Tuple<>(1, true));
        }
    }

    /**
     * The three looks of a Departure Point. They live in the same pack and share the hut block; the look
     * only decides the send-off and the homecoming, the name the texts use and the blueprints the next
     * level is built from.
     */
    public enum Look {
        LAUNCHPAD("Launchpad", "launchpad", TripStory.LOOK_LAUNCHPAD),
        END_GATE("End Gate", "endgate", TripStory.LOOK_END_GATE),
        WIZARD_TOWER("Wizard's Tower", "wizardtower", TripStory.LOOK_WIZARD_TOWER);

        private final String title;
        private final String schematic;
        private final String story;

        Look(final String title, final String schematic, final String story) {
            this.title = title;
            this.schematic = schematic;
            this.story = story;
        }

        /** The name the log and the chat lines use (English, as the server logs it). */
        public String title() {
            return title;
        }

        /** The blueprint name without its level: what MineColonies loads for the next level. */
        public String schematic() {
            return schematic;
        }

        /** The look's id in a trophy's story ({@link TripStory}). */
        public String story() {
            return story;
        }
    }

    /**
     * The one place that decides the look: the gate tag or the circle tag once the building stands,
     * else the blueprint path (a hut placed but not built yet), else the Launchpad.
     */
    public Look getLook() {
        if (getFirstLocationFromTag(TAG_GATE) != null) {
            return Look.END_GATE;
        }
        if (getFirstLocationFromTag(TAG_CIRCLE) != null) {
            return Look.WIZARD_TOWER;
        }
        final String path = getBlueprintPath();
        if (path != null) {
            if (path.contains(Look.END_GATE.schematic())) {
                return Look.END_GATE;
            }
            if (path.contains(Look.WIZARD_TOWER.schematic())) {
                return Look.WIZARD_TOWER;
            }
        }
        return Look.LAUNCHPAD;
    }

    public boolean isEndGate() {
        return getLook() == Look.END_GATE;
    }

    public boolean isWizardTower() {
        return getLook() == Look.WIZARD_TOWER;
    }

    /** Only a Launchpad has a rocket: one crew at a time, and it leaves and lands with them. */
    public boolean hasRocket() {
        return getLook() == Look.LAUNCHPAD;
    }

    /** Centre of the ring for an End Gate, the cabin for a Launchpad, the departure cell over the star circle for a Wizard's Tower. */
    public BlockPos getEffectCentre() {
        final BlockPos gate = getFirstLocationFromTag(TAG_GATE);
        return gate != null ? gate : getDeparturePosition();
    }

    // ------------------------------------------------------------------ the gate glows

    /**
     * An invisible light block in front of or behind every portal pane (alternating, so each
     * pane has one right next to it): the film shines at night with no lamp in sight. Light
     * blocks only exist as a creative item, so the builder never asks for them - the building
     * places them itself once it stands and puts them back after every upgrade.
     */
    public void lightGate() {
        if (!isEndGate() || isPendingConstruction()) {
            return;
        }
        final Level level = colony.getWorld();
        if (level == null) {
            return;
        }
        int placed = 0;
        for (final BlockPos at : gateLightPositions()) {
            if (level.getBlockState(at).isAir()) {
                level.setBlock(at, GATE_LIGHT, Block.UPDATE_ALL);
                placed++;
            }
        }
        if (placed > 0) {
            Voyager.LOGGER.info("[Voyager] The gate at {} glows: {} lights lit", getFirstLocationFromTag(TAG_GATE), placed);
        }
    }

    /**
     * The lights are not part of the blueprint, so a builder at work would only mine them again
     * and again: while a work order is open they come down, and return once it is done.
     */
    private void unlightGate() {
        final Level level = colony.getWorld();
        if (level == null) {
            return;
        }
        int removed = 0;
        for (final BlockPos at : gateLightPositions()) {
            if (level.getBlockState(at).is(Blocks.LIGHT)) {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                removed++;
            }
        }
        if (removed > 0) {
            Voyager.LOGGER.info("[Voyager] Builder at work on the gate at {}: {} lights taken down for now", getPosition(), removed);
        }
    }

    /** One cell per pane, alternating in front of and behind the film along the ring's axis. */
    private List<BlockPos> gateLightPositions() {
        final List<BlockPos> cells = new ArrayList<>();
        final BlockPos gate = getFirstLocationFromTag(TAG_GATE);
        final BlockPos stand = getFirstLocationFromTag(TAG_DEPARTURE);
        if (gate == null || stand == null) {
            return cells;
        }
        // the ring's axis runs from its centre toward the dais, snapped to x or z (the blueprint may be rotated)
        final int dx = stand.getX() - gate.getX();
        final int dz = stand.getZ() - gate.getZ();
        final BlockPos normal = Math.abs(dx) >= Math.abs(dz)
                ? new BlockPos(Integer.signum(dx == 0 ? 1 : dx), 0, 0)
                : new BlockPos(0, 0, Integer.signum(dz));
        for (final BlockPos pane : getLocationsFromTag(TAG_PORTAL)) {
            final boolean front = ((pane.getX() + pane.getY() + pane.getZ()) & 1) == 0;
            cells.add(front ? pane.offset(normal) : pane.subtract(normal));
        }
        return cells;
    }

    // ------------------------------------------------------------------ the rocket leaves with the crew

    public boolean isRocketAway() {
        return !stash.isEmpty();
    }

    /** Takes the rocket off the pad (every block tagged "rocket"), remembering it for the landing. */
    public void hideRocket() {
        if (!stash.isEmpty() || !hasRocket()) {
            return;
        }
        final Level level = colony.getWorld();
        if (level == null) {
            return;
        }
        final List<BlockPos> rocket = new ArrayList<>(getLocationsFromTag(TAG_ROCKET));
        // top down, so nothing falls or pops while the hull disappears
        rocket.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
        for (final BlockPos pos : rocket) {
            final BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            stash.add(new StashedBlock(pos.immutable(), state));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), SILENT);
        }
        markDirty();
        Voyager.LOGGER.info("[Voyager] Rocket at {} lifted off: {} blocks stowed", getPosition(), stash.size());
    }

    /** Puts the rocket back exactly as it was. */
    public void revealRocket() {
        if (stash.isEmpty()) {
            return;
        }
        final Level level = colony.getWorld();
        if (level == null) {
            return;
        }
        // bottom up: doors and stairs want their neighbours in place
        final List<StashedBlock> blocks = new ArrayList<>(stash);
        blocks.sort((a, b) -> Integer.compare(a.pos().getY(), b.pos().getY()));
        for (final StashedBlock block : blocks) {
            level.setBlock(block.pos(), block.state(), SILENT);
        }
        Voyager.LOGGER.info("[Voyager] Rocket at {} landed: {} blocks restored", getPosition(), stash.size());
        stash.clear();
        markDirty();
    }

    private boolean crewAway() {
        for (final ICitizenData citizen : getAllAssignedCitizen()) {
            if (citizen.getJob() instanceof JobVoyager job && job.isAway()) {
                return true;
            }
            if (colony.getTravellingManager().isTravelling(citizen)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ the star circle's candles

    /**
     * A Voyager of this building is out in the End: the crew-away notion without the last stretch of a
     * trip, the walk from the circle to the hut. Once a Voyager has stepped out of the falling star they
     * are back, and the candles the ring of sparks put out must stay out. {@code except} is left out of
     * the count (the Voyager coming home right now), or null.
     */
    public boolean voyagerInTheEnd(final @Nullable ICitizenData except) {
        for (final ICitizenData citizen : getAllAssignedCitizen()) {
            if (citizen == except) {
                continue;
            }
            if (colony.getTravellingManager().isTravelling(citizen)) {
                return true;
            }
            if (citizen.getJob() instanceof JobVoyager job && job.isAway() && !job.isLanded()) {
                return true;
            }
        }
        return false;
    }

    /** A send-off or homecoming show of this building is playing: it lights and puts out the candles itself. */
    private boolean showRunning() {
        for (final ICitizenData citizen : getAllAssignedCitizen()) {
            if (citizen.getJob() instanceof JobVoyager job && job.isCountingDown()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The tagged candles in order round the circle: clockwise seen from above, starting with the one
     * nearest the line from the centre to the tower, so the runes wake in a ring that ends where it began.
     */
    public List<BlockPos> getCandlesInOrder() {
        final BlockPos centre = getDeparturePosition();
        final double start = Math.atan2(getPosition().getZ() - centre.getZ(), getPosition().getX() - centre.getX());
        final List<BlockPos> candles = new ArrayList<>(getLocationsFromTag(TAG_CANDLE));
        candles.sort(Comparator.<BlockPos>comparingDouble(p -> {
            double a = Math.atan2(p.getZ() - centre.getZ(), p.getX() - centre.getX()) - start;
            while (a < 0.0) {
                a += 2.0 * Math.PI;
            }
            return a % (2.0 * Math.PI);
        }).thenComparingDouble(p -> p.distSqr(centre)));
        return candles;
    }

    /** Lights one tagged candle (the departure show calls this rune by rune). */
    public void lightCandle(final BlockPos pos) {
        if (getLocationsFromTag(TAG_CANDLE).contains(pos)) {
            setCandle(pos, true);
        }
    }

    /** Puts one tagged candle out (the ring of sparks of the homecoming calls this as it passes). */
    public void snuffCandle(final BlockPos pos) {
        if (getLocationsFromTag(TAG_CANDLE).contains(pos)) {
            setCandle(pos, false);
        }
    }

    /** Whether any tagged candle burns right now (the ambient shimmer is stronger then). */
    public boolean anyCandleLit() {
        final Level level = colony.getWorld();
        if (level == null) {
            return false;
        }
        for (final BlockPos pos : getLocationsFromTag(TAG_CANDLE)) {
            if (WorldUtil.isBlockLoaded(level, pos)) {
                final BlockState state = level.getBlockState(pos);
                if (isCandle(state) && state.getValue(BlockStateProperties.LIT)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isCandle(final BlockState state) {
        return state.getBlock() instanceof CandleBlock && state.hasProperty(BlockStateProperties.LIT);
    }

    /**
     * Sets one candle lit or out. Only a block that is a candle is touched (a player may have put
     * something else on the rune stone), never while a builder has a work order here (the blueprint
     * writes them unlit and the builder would fight us), and a drowned candle does not light.
     */
    private boolean setCandle(final BlockPos pos, final boolean lit) {
        final Level level = colony.getWorld();
        if (level == null || isPendingConstruction() || !WorldUtil.isBlockLoaded(level, pos)) {
            return false;
        }
        final BlockState state = level.getBlockState(pos);
        if (!isCandle(state) || state.getValue(BlockStateProperties.LIT) == lit) {
            return false;
        }
        if (lit && state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            return false;
        }
        level.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_ALL);
        return true;
    }

    /**
     * Every tagged candle lit while a Voyager of this building is in the End, out otherwise: after a
     * restart, a show that never played, an upgrade (the blueprint writes them unlit) or a player who
     * lit or snuffed one by hand. Leaves them alone while a show plays (it lights and snuffs them itself)
     * and while a work order is open.
     */
    public void syncCandles() {
        if (!isWizardTower() || isPendingConstruction() || showRunning()) {
            return;
        }
        final boolean lit = voyagerInTheEnd(null);
        int changed = 0;
        for (final BlockPos pos : getLocationsFromTag(TAG_CANDLE)) {
            if (setCandle(pos, lit)) {
                changed++;
            }
        }
        if (changed > 0) {
            Voyager.LOGGER.info("[Voyager] The star circle at {}: {} candle(s) {} again ({})",
                    getDeparturePosition(), changed, lit ? "lit" : "put out", lit ? "a Voyager is in the End" : "nobody is in the End");
        }
    }

    /**
     * Every colony tick: a Voyager whose travel time is up is called back at once (MineColonies
     * itself only respawns missing citizens every five minutes or at dawn), and a rocket that is
     * away with nobody on an expedition comes back on its own.
     */
    @Override
    public void onColonyTick(final IColony colony) {
        super.onColonyTick(colony);
        for (final ICitizenData citizen : getAllAssignedCitizen()) {
            if (citizen.getJob() instanceof JobVoyager job && job.isAway()
                    && citizen.getEntity().isEmpty() && !colony.getTravellingManager().isTravelling(citizen)) {
                citizen.updateEntityIfNecessary();
                if (citizen.getEntity().isPresent()) {
                    Voyager.LOGGER.info("[Voyager] {}'s travel time is up - back in the world, out of sight", citizen.getName());
                }
            }
        }
        for (final ICitizenData citizen : getAllAssignedCitizen()) {
            // nobody stays floating after a show that could not end (a restart, an unloaded chunk)
            citizen.getEntity().ifPresent(Effects::settleIfStranded);
        }
        if (hasRocket() && isRocketAway() && !crewAway() && !returningEmpty && colony.getWorld() instanceof ServerLevel level) {
            // the crew did not make it (or was dismissed mid-flight): the rocket comes home on its own
            returningEmpty = true;
            Voyager.LOGGER.info("[Voyager] Rocket at {} is coming back without its crew", getPosition());
            Effects.rocketLanding(level, getDeparturePosition(), () -> {
                revealRocket();
                returningEmpty = false;
            });
        }
        // colony ticks come every 25 s: cheap enough to keep the gate lit and shimmering each time
        if (getBuildingLevel() > 0 && isEndGate()) {
            if (isPendingConstruction()) {
                unlightGate();
            } else {
                lightGate();
                final BlockPos gate = getFirstLocationFromTag(TAG_GATE);
                if (gate != null && colony.getWorld() instanceof ServerLevel level) {
                    Effects.ambientGate(level, gate, getLocationsFromTag(TAG_PORTAL),
                            () -> IColonyManager.getInstance().getBuilding(level, getPosition()) == this
                                    && WorldUtil.isBlockLoaded(level, gate) && !isPendingConstruction());
                }
            }
        }
        // the tower: candles that tell whether a Voyager is out there, and a shimmer over the star circle
        if (getBuildingLevel() > 0 && isWizardTower() && !isPendingConstruction() && colony.getWorld() instanceof ServerLevel level) {
            syncCandles();
            final BlockPos stand = getDeparturePosition();
            Effects.ambientTower(level, stand, getLocationsFromTag(TAG_CANDLE),
                    () -> IColonyManager.getInstance().getBuilding(level, getPosition()) == this
                            && WorldUtil.isBlockLoaded(level, stand) && !isPendingConstruction(),
                    this::anyCandleLit);
        }
    }

    /** A new level means a new rocket from the blueprint (whatever we stowed is history), or unlit candles. */
    @Override
    public void onUpgradeComplete(final @Nullable Blueprint blueprint, final int newLevel) {
        super.onUpgradeComplete(blueprint, newLevel);
        if (!stash.isEmpty()) {
            Voyager.LOGGER.info("[Voyager] Rocket stash dropped after the upgrade of {}", getPosition());
            stash.clear();
        }
        lightGate();
        // the builder wrote the candles unlit: light them again if a Voyager is out there
        syncCandles();
    }

    @Override
    public @NotNull String getSchematicName() {
        return getLook().schematic();
    }

    @Override
    public int getMaxBuildingLevel() {
        return MAX_LEVEL;
    }

    /**
     * Better gear with every level - the End is no place for a stone sword: iron at level 1,
     * diamond at 2, netherite at 3, anything (enchantments included) from level 4.
     */
    @Override
    public int getMaxEquipmentLevel() {
        final int level = getBuildingLevel();
        if (level >= 4) {
            return EquipmentLevelConstants.TOOL_LEVEL_MAXIMUM;
        }
        return Math.max(1, level + 1);
    }

    /**
     * Expected food stock for the menu module, in stacks per menu item: a stack while the racks
     * and the Voyager's backpack together hold fewer rations than one trip needs (the server
     * config's rations per Voyager, for every Voyager of the crew), nothing once they do (which
     * also cancels the open food requests).
     */
    public static int rationStockWanted(final IBuilding building) {
        if (!(building instanceof BuildingVoyager voyager)) {
            return 1;
        }
        final Set<ItemStorage> menu = voyager.getModule(VoyagerModules.MENU).getMenu();
        if (menu.isEmpty()) {
            return 0;
        }
        final Predicate<ItemStack> onMenu = stack -> !stack.isEmpty() && menu.contains(new ItemStorage(stack));
        int rations = 0;
        for (final ItemStorage item : menu) {
            rations += InventoryUtils.getCountFromBuilding(voyager, item);
        }
        for (final ICitizenData citizen : voyager.getAllAssignedCitizen()) {
            rations += InventoryUtils.getItemCountInItemHandler(citizen.getInventory(), onMenu);
        }
        return rations >= VoyagerConfig.rationsPerVoyager() * Math.max(1, voyager.getAllAssignedCitizen().size()) ? 0 : 1;
    }

    /** Days between launch windows: 3 at level 1-2, 2 at level 3-4, every day at level 5. */
    public int getPeriodDays() {
        final int level = getBuildingLevel();
        return level >= 5 ? 1 : level >= 3 ? 2 : 3;
    }

    /** Voyagers a Departure Point can house: one, one more with Buddy System. */
    public static int crewSize(final IBuilding building) {
        return 1 + (int) VoyagerResearch.strength(building.getColony(), VoyagerResearch.BUDDY_SYSTEM);
    }

    /**
     * One expedition per launch window per Voyager (the server config's base), one more with
     * Starlight Navigation at the University, and one more again once the Observatory has printed
     * an almanac (Launch Window).
     */
    public int getMaxTripsPerPeriod() {
        final int research = (int) VoyagerResearch.strength(colony, VoyagerResearch.STARLIGHT_NAVIGATION)
                + (int) ObservatoryResearch.strength(colony, ObservatoryResearch.LAUNCH_WINDOW);
        return ExpeditionRules.tripsPerWindow(VoyagerConfig.tripsPerLaunchWindow(), research, getAllAssignedCitizen().size());
    }

    @Override
    public void onWakeUp() {
        super.onWakeUp();
        snapTime = colony.getWorld().getDayTime();
        newDay();
    }

    /** A day has passed: after getPeriodDays() of them a new launch window opens (level 5: every morning). */
    private void newDay() {
        periodDay++;
        if (periodDay >= getPeriodDays()) {
            periodDay = 0;
            trips = 0;
            markDirty();
        }
    }

    public boolean isReadyForTrip() {
        if (snapTime == 0L) {
            snapTime = colony.getWorld().getDayTime();
        }
        if (Math.abs(colony.getWorld().getDayTime() - snapTime) >= 24000L) {
            // a day went by without a wake-up (nobody slept): count it anyway
            snapTime = colony.getWorld().getDayTime();
            newDay();
        }
        return trips < getMaxTripsPerPeriod();
    }

    public void recordTrip() {
        trips++;
    }

    /**
     * How many expeditions this Departure Point has sent out. A building saved before 0.4.0 has no
     * count yet; its completed-trips stat is the best record there is (a lost Voyager's trip was never
     * counted there, so an old building may start a little low), and 0 without one.
     */
    public int expeditionsSoFar() {
        if (expeditions < 0) {
            final BuildingStatisticsModule stats = getModule(BuildingStatisticsModule.class);
            expeditions = stats == null ? 0 : Math.max(0, stats.getBuildingStatisticsManager().getStatTotal(STAT_TRIPS_COMPLETED));
        }
        return expeditions;
    }

    /** Counts one more expedition and returns its number (the first is 1). */
    public int nextExpeditionNumber() {
        expeditions = expeditionsSoFar() + 1;
        markDirty();
        return expeditions;
    }

    /** The block tagged "departure" in the blueprint, or the hut itself for an untagged build. */
    public BlockPos getDeparturePosition() {
        final BlockPos tagged = getFirstLocationFromTag(TAG_DEPARTURE);
        return tagged != null ? tagged : getPosition();
    }

    /**
     * Keep the expedition supplies (the trip recipe's inputs) in the hut instead of shipping them off,
     * and in the Voyager's backpack up to a stack of each - or the whole amount, when the server's
     * supply multiplier makes a plan ask for more than a stack.
     */
    @Override
    public int buildingRequiresCertainAmountOfItem(final ItemStack stack, final List<ItemStorage> localAlreadyKept,
                                                   final boolean inventory, final JobEntry jobEntry) {
        if (stack.isEmpty()) {
            return 0;
        }
        if (inventory && getFirstModuleOccurance(MinimumStockModule.class).isStocked(stack)) {
            return stack.getCount();
        }
        final IRecipeStorage recipe = getFirstModuleOccurance(CraftingModule.class).getFirstRecipe(ItemStack::isEmpty);
        if (recipe != null) {
            final ItemStorage kept = new ItemStorage(stack);
            final boolean needed = recipe.getInput().contains(kept);
            final int keptCount = localAlreadyKept.stream().filter(kept::equals).mapToInt(ItemStorage::getAmount).sum();
            final int keepUpTo = Math.max(64,
                    ExpeditionRules.scaledAmount(TripPlans.amountOf(recipe, kept), VoyagerConfig.supplyMultiplier()));
            if (needed && (keptCount < keepUpTo || !inventory)) {
                if (localAlreadyKept.contains(kept)) {
                    kept.setAmount(localAlreadyKept.remove(localAlreadyKept.indexOf(kept)).getAmount());
                }
                localAlreadyKept.add(kept);
                return 0;
            }
        }
        return super.buildingRequiresCertainAmountOfItem(stack, localAlreadyKept, inventory, jobEntry);
    }

    @Override
    public void deserializeNBT(final @NotNull HolderLookup.Provider provider, final CompoundTag compound) {
        super.deserializeNBT(provider, compound);
        trips = compound.getInt(TAG_TRIPS);
        expeditions = compound.contains(TAG_EXPEDITIONS) ? compound.getInt(TAG_EXPEDITIONS) : -1;
        periodDay = compound.getInt(TAG_PERIOD_DAY);
        stash.clear();
        final ListTag list = compound.getList(TAG_STASH, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            final CompoundTag entry = list.getCompound(i);
            final BlockPos pos = new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z"));
            final BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("state"));
            stash.add(new StashedBlock(pos, state));
        }
    }

    @Override
    public CompoundTag serializeNBT(final @NotNull HolderLookup.Provider provider) {
        final CompoundTag compound = super.serializeNBT(provider);
        compound.putInt(TAG_TRIPS, trips);
        compound.putInt(TAG_EXPEDITIONS, expeditions);
        compound.putInt(TAG_PERIOD_DAY, periodDay);
        final ListTag list = new ListTag();
        for (final StashedBlock block : stash) {
            final CompoundTag entry = new CompoundTag();
            entry.putInt("x", block.pos().getX());
            entry.putInt("y", block.pos().getY());
            entry.putInt("z", block.pos().getZ());
            entry.put("state", NbtUtils.writeBlockState(block.state()));
            list.add(entry);
        }
        compound.put(TAG_STASH, list);
        return compound;
    }

    /** The "recipes" are expedition plans: supplies in, a loot-table roll of End finds out. */
    public static class CraftingModule extends AbstractCraftingBuildingModule.Custom {
        public CraftingModule(final JobEntry jobEntry) {
            super(jobEntry);
        }

        /** The plan the hut asks supplies for: the first enabled one, with the supply multiplier applied. */
        public @Nullable IRecipeStorage getPlan(final double multiplier) {
            return TripPlans.scaled(getFirstRecipe(ItemStack::isEmpty), multiplier);
        }

        /**
         * The first plan that the hut's racks and its crew's backpacks can supply right now, with the
         * supply multiplier applied, so that the check asks for the amounts the launch will use up.
         *
         * <p>At a multiplier of 1.0 this is MineColonies' own {@code getFirstFulfillableRecipe},
         * untouched. Otherwise it is the same walk over the plans (the enabled ones, a multi-output
         * plan through its classic form, the same racks and backpacks), testing the scaled copy.</p>
         */
        public @Nullable IRecipeStorage getFirstFulfillablePlan(final double multiplier) {
            if (!ExpeditionRules.scales(multiplier)) {
                return getFirstFulfillableRecipe(ItemStackUtils::isEmpty, 1, false);
            }
            final List<IItemHandler> backpacks = new ArrayList<>();
            for (final ICitizenData citizen : building.getAllAssignedCitizen()) {
                backpacks.add(citizen.getInventory());
            }
            for (final IToken<?> token : recipes) {
                if (disabledRecipes.contains(token)) {
                    continue;
                }
                final IRecipeStorage storage = IColonyManager.getInstance().getRecipeManager().getRecipes().get(token);
                if (storage == null || !(ItemStackUtils.isEmpty(storage.getPrimaryOutput())
                        || storage.getAlternateOutputs().stream().anyMatch(ItemStackUtils::isEmpty))) {
                    continue;
                }
                final IRecipeStorage plan = storage.getRecipeType() instanceof MultiOutputRecipe
                        ? storage.getClassicForMultiOutput(ItemStackUtils::isEmpty) : storage;
                if (plan == null) {
                    continue;
                }
                final IRecipeStorage scaled = TripPlans.scaled(plan, multiplier);
                if (scaled.canFullFillRecipe(1, Collections.emptyMap(), backpacks, building)) {
                    return scaled;
                }
            }
            return null;
        }
    }
}
