package me.lovkar.voyager.fx;

import me.lovkar.voyager.Voyager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/**
 * Send-off and homecoming choreography, ticked on the server: ignition, lift-off and the
 * climbing exhaust column of a Launchpad; the tightening vortex and flash of an End Gate; the
 * waking runes, the rise and the shooting star of a Wizard's Tower.
 * Every show is a list of per-tick steps plus a callback at the key moment (lift-off,
 * touchdown, vanish, appear) so the AI and the building act exactly when the picture does.
 */
public final class Effects {

    private static final List<Show> SHOWS = new ArrayList<>();
    private static final Random RANDOM = new Random();
    /** Gates and star circles that already have their ambient shimmer running, by ring centre / departure cell. */
    private static final Set<BlockPos> AMBIENT = new HashSet<>();

    /** Ticks after which the rocket leaves the pad / the gate swallows the Voyager. */
    public static final int ROCKET_LIFTOFF_TICK = 30;
    public static final int ROCKET_TOUCHDOWN_TICK = 60;
    public static final int GATE_VANISH_TICK = 40;
    public static final int GATE_APPEAR_TICK = 30;

    /** The transport beam: how high it reaches, how fast the front travels (blocks per tick) and how long it stands. */
    private static final int BEAM_HEIGHT = 96;
    private static final int BEAM_SPEED = 3;
    private static final int BEAM_HOLD = 20;
    private static final int BEAM_FADE = 24;
    private static final DustParticleOptions BEAM_PURPLE = new DustParticleOptions(new Vector3f(0.58f, 0.18f, 0.96f), 2.4f);
    private static final DustParticleOptions BEAM_LILAC = new DustParticleOptions(new Vector3f(0.86f, 0.58f, 1.0f), 1.5f);
    /** Players this far from a beam or a climbing rocket still get its particles (vanilla stops at 32 blocks). */
    private static final double FAR = 192.0;

    private Effects() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(Effects::onTick);
        NeoForge.EVENT_BUS.addListener(Effects::onStopping);
        NeoForge.EVENT_BUS.addListener(Effects::onJoin);
    }

    /**
     * The server stops in the middle of a show: every show is ended the way an interrupted one ends
     * (whoever was lifted stands on their own again) before the world is saved, and none is carried
     * over into the next world of the same game (a single-player quit and rejoin).
     */
    private static void onStopping(final ServerStoppingEvent event) {
        stopping = true;
        final List<Show> all = new ArrayList<>(SHOWS);
        SHOWS.clear();
        for (final Show show : all) {
            if (show.onEnd != null) {
                try {
                    show.onEnd.run();
                } catch (final Exception ignored) {
                    // stopping must go on whatever a show's bookkeeping does
                }
            }
        }
        AMBIENT.clear();
        LIFTING.clear();
        stopping = false;
    }

    /** An entity saved in the middle of a lift (a crash, an unloaded chunk) is put back on its feet as it loads. */
    private static void onJoin(final EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            settleIfStranded(event.getEntity());
        }
    }

    private static void onTick(final ServerTickEvent.Post event) {
        if (SHOWS.isEmpty()) {
            return;
        }
        // a step may start another show (the gate's flash starts the beam), so tick a snapshot
        // and never touch SHOWS itself while walking it
        final List<Show> finished = new ArrayList<>();
        for (final Show show : new ArrayList<>(SHOWS)) {
            boolean done;
            try {
                done = !isLive(show.level) || !show.step.test(show.tick++);
            } catch (final Exception e) {
                done = true;
            }
            if (done) {
                finished.add(show);
            }
        }
        for (final Show show : finished) {
            SHOWS.remove(show);
            if (show.onEnd != null) {
                try {
                    show.onEnd.run();
                } catch (final Exception ignored) {
                    // an ambient show's bookkeeping must never take the server down
                }
            }
        }
    }

    /** A show whose world was unloaded (the player left mid-launch) is dropped, not played into the void. */
    private static boolean isLive(final ServerLevel level) {
        return level.getServer() != null && level.getServer().isRunning() && level.getServer().getLevel(level.dimension()) == level;
    }

    private static final class Show {
        final ServerLevel level;
        final IntPredicate step;   // returns false when finished
        final Runnable onEnd;
        int tick = 0;

        Show(final ServerLevel level, final IntPredicate step) {
            this(level, step, null);
        }

        Show(final ServerLevel level, final IntPredicate step, final Runnable onEnd) {
            this.level = level;
            this.step = step;
            this.onEnd = onEnd;
        }
    }

    // ------------------------------------------------------------------ ambience

    /**
     * The End Gate's idle shimmer, shaders or not: purple motes drifting onto the panes of the
     * film all day long, now and then a star rising through it - the same language as the End
     * portal's own particles. One per gate; it ends when the building is gone or unloaded.
     */
    public static void ambientGate(final ServerLevel level, final BlockPos gate, final List<BlockPos> panes, final BooleanSupplier alive) {
        if (panes.isEmpty() || !AMBIENT.add(gate)) {
            return;
        }
        final List<BlockPos> film = List.copyOf(panes);
        final int motes = Math.max(1, film.size() / 40);
        SHOWS.add(new Show(level, t -> {
            if (t % 100 == 0 && !alive.getAsBoolean()) {
                return false;
            }
            if (t % 3 == 0) {
                for (int i = 0; i < motes; i++) {
                    final BlockPos p = film.get(RANDOM.nextInt(film.size()));
                    spray(level, ParticleTypes.PORTAL, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 1, 0.3, 0.3, 0.3, 0.6);
                }
            }
            if (t % 35 == 0) {
                final BlockPos p = film.get(RANDOM.nextInt(film.size()));
                dart(level, ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 0.0, 0.03, 0.0);
            }
            return true;
        }, () -> AMBIENT.remove(gate)));
    }

    private static void play(final ServerLevel level, final BlockPos at, final SoundEvent sound, final float volume, final float pitch) {
        level.playSound(null, at, sound, SoundSource.NEUTRAL, volume, pitch);
    }

    private static void spray(final ServerLevel level, final ParticleOptions type, final double x, final double y, final double z,
                              final int count, final double sx, final double sy, final double sz, final double speed) {
        level.sendParticles(type, x, y, z, count, sx, sy, sz, speed);
    }

    /** One particle with a velocity of its own (count 0 makes the offsets a velocity). */
    private static void dart(final ServerLevel level, final ParticleOptions type, final double x, final double y, final double z,
                             final double vx, final double vy, final double vz) {
        level.sendParticles(type, x, y, z, 0, vx, vy, vz, 1.0);
    }

    /**
     * Like spray, but reaches every player within FAR blocks: vanilla only sends particles to
     * players within 32 blocks of the spawn point, which would cut the top off a beam or an
     * exhaust column for anyone standing on the ground next to it.
     */
    private static void sprayFar(final ServerLevel level, final ParticleOptions type, final double x, final double y, final double z,
                                 final int count, final double sx, final double sy, final double sz, final double speed) {
        for (final ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) < FAR * FAR) {
                level.sendParticles(player, type, true, x, y, z, count, sx, sy, sz, speed);
            }
        }
    }

    /** One slice of the beam: a white core with a purple sheath, around (x, y, z). */
    private static void beamSlice(final ServerLevel level, final double x, final double y, final double z, final int density) {
        sprayFar(level, BEAM_PURPLE, x, y, z, density, 0.35, 0.5, 0.35, 0.0);
        sprayFar(level, BEAM_LILAC, x, y, z, 1, 0.15, 0.5, 0.15, 0.0);
        if (RANDOM.nextInt(2) == 0) {
            sprayFar(level, ParticleTypes.END_ROD, x, y, z, 1, 0.1, 0.4, 0.1, 0.01);
        }
    }

    /**
     * The gate's transport beam: a column of purple light shoots from the dais into the sky
     * (or comes down from it when up is false), stands for a moment and fades out.
     */
    private static void beam(final ServerLevel level, final BlockPos stand, final boolean up) {
        final double x = stand.getX() + 0.5, z = stand.getZ() + 0.5, base = stand.getY() + 0.2;
        final int riseTicks = BEAM_HEIGHT / BEAM_SPEED;
        SHOWS.add(new Show(level, t -> {
            if (t < riseTicks) {
                // the front travels; the slice it just reached is drawn densely
                final int reached = t * BEAM_SPEED;
                for (int h = reached; h < reached + BEAM_SPEED; h++) {
                    final double y = up ? base + h : base + BEAM_HEIGHT - h;
                    beamSlice(level, x, y, z, 3);
                }
                // and the part already lit is kept alive with a sparse sprinkle
                if (t % 2 == 0) {
                    for (int h = 0; h < reached; h += 6) {
                        final double y = up ? base + h : base + BEAM_HEIGHT - h;
                        beamSlice(level, x, y, z, 1);
                    }
                }
                return true;
            }
            final int age = t - riseTicks;
            if (age < BEAM_HOLD) {
                for (int h = age % 3; h < BEAM_HEIGHT; h += 3) {
                    beamSlice(level, x, base + h, z, 1);
                }
                return true;
            }
            if (age < BEAM_HOLD + BEAM_FADE) {
                final int step = 4 + (age - BEAM_HOLD) / 3;
                for (int h = age % step; h < BEAM_HEIGHT; h += step) {
                    sprayFar(level, BEAM_LILAC, x, base + h, z, 1, 0.3, 0.5, 0.3, 0.0);
                }
                return true;
            }
            return false;
        }));
    }

    // ------------------------------------------------------------------ Launchpad

    /**
     * Ignition under the skirt, then the rocket leaves (callback) and an exhaust column climbs
     * sixty blocks while the pad disappears in smoke.
     */
    public static void rocketLaunch(final ServerLevel level, final BlockPos cabin, final Runnable liftoff) {
        final double x = cabin.getX() + 0.5, z = cabin.getZ() + 0.5;
        final double pad = cabin.getY() - 2.0;      // trench / mount level under the skirt
        final double flame = cabin.getY() - 1.6;
        SHOWS.add(new Show(level, t -> {
            if (t == 0) {
                play(level, cabin, VoyagerSounds.ROCKET_IGNITION.get(), 2.5f, 1.0f);
            }
            if (t < ROCKET_LIFTOFF_TICK) {
                final double grow = 1.5 + t * 0.12;
                spray(level, ParticleTypes.FLAME, x, flame, z, 6 + t / 4, 1.2, 0.2, 1.2, 0.04);
                spray(level, ParticleTypes.LARGE_SMOKE, x, pad + 0.5, z, 5, grow, 0.4, grow, 0.02);
                if (t % 5 == 0) {
                    spray(level, ParticleTypes.LAVA, x, flame, z, 3, 1.0, 0.2, 1.0, 0.0);
                }
                return true;
            }
            if (t == ROCKET_LIFTOFF_TICK) {
                liftoff.run();
                play(level, cabin, VoyagerSounds.ROCKET_LAUNCH.get(), 3.0f, 1.0f);
                spray(level, ParticleTypes.EXPLOSION, x, pad + 1.0, z, 3, 2.0, 0.5, 2.0, 0.0);
            }
            final int age = t - ROCKET_LIFTOFF_TICK;
            if (age > 100) {
                return false;
            }
            final double climb = age * age * 0.006 + age * 0.15;         // slow start, then away
            final double ry = cabin.getY() + climb;
            sprayFar(level, ParticleTypes.FLAME, x, ry - 1.5, z, 14, 0.9, 1.2, 0.9, 0.12);
            sprayFar(level, ParticleTypes.END_ROD, x, ry, z, 2, 0.6, 0.6, 0.6, 0.02);
            sprayFar(level, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, ry - 3.0, z, 3, 1.2, 1.5, 1.2, 0.01);
            if (age % 3 == 0) {
                sprayFar(level, ParticleTypes.FIREWORK, x, ry - 2.0, z, 2, 0.5, 0.5, 0.5, 0.08);
            }
            if (age < 45) {
                spray(level, ParticleTypes.LARGE_SMOKE, x, pad + 0.5, z, 12, 5.0, 1.0, 5.0, 0.03);
                spray(level, ParticleTypes.CLOUD, x, pad + 0.5, z, 4, 4.0, 0.5, 4.0, 0.05);
            }
            return true;
        }));
    }

    /** The exhaust column comes down, the rocket is back on the pad (callback) in a burst of smoke. */
    public static void rocketLanding(final ServerLevel level, final BlockPos cabin, final Runnable touchdown) {
        final double x = cabin.getX() + 0.5, z = cabin.getZ() + 0.5;
        final double pad = cabin.getY() - 2.0;
        SHOWS.add(new Show(level, t -> {
            if (t == 0) {
                play(level, cabin, VoyagerSounds.ROCKET_LANDING.get(), 2.5f, 1.0f);
            }
            if (t < ROCKET_TOUCHDOWN_TICK) {
                final double remaining = ROCKET_TOUCHDOWN_TICK - t;
                final double height = remaining * remaining * 0.012 + remaining * 0.1;   // fast, then braking
                final double ry = cabin.getY() + height;
                sprayFar(level, ParticleTypes.FLAME, x, ry - 1.5, z, 10, 0.8, 0.8, 0.8, 0.1);
                sprayFar(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, x, ry + 1.0, z, 3, 1.0, 1.0, 1.0, 0.01);
                if (t > 35) {
                    spray(level, ParticleTypes.LARGE_SMOKE, x, pad + 0.5, z, 6, 3.0 + (t - 35) * 0.1, 0.5, 3.0 + (t - 35) * 0.1, 0.03);
                }
                return true;
            }
            if (t == ROCKET_TOUCHDOWN_TICK) {
                touchdown.run();
                play(level, cabin, VoyagerSounds.ROCKET_TOUCHDOWN.get(), 2.5f, 1.0f);
                spray(level, ParticleTypes.LARGE_SMOKE, x, pad + 0.5, z, 80, 4.5, 0.6, 4.5, 0.04);
                spray(level, ParticleTypes.CLOUD, x, pad + 0.5, z, 40, 4.0, 0.4, 4.0, 0.06);
                spray(level, ParticleTypes.FLAME, x, cabin.getY() - 1.6, z, 30, 1.5, 0.3, 1.5, 0.05);
            }
            if (t < ROCKET_TOUCHDOWN_TICK + 30) {
                spray(level, ParticleTypes.SMOKE, x, pad + 0.5, z, 4, 3.0, 0.3, 3.0, 0.02);
                return true;
            }
            return false;
        }));
    }

    // ------------------------------------------------------------------ End Gate

    /**
     * A vortex tightens in the ring while End light gathers around the Voyager on the dais; at
     * the flash they are gone (callback).
     */
    public static void gateDeparture(final ServerLevel level, final BlockPos gate, final BlockPos stand, final Runnable vanish) {
        final double gx = gate.getX() + 0.5, gy = gate.getY() + 0.5, gz = gate.getZ() + 0.5;
        final double sx = stand.getX() + 0.5, sy = stand.getY(), sz = stand.getZ() + 0.5;
        SHOWS.add(new Show(level, t -> {
            if (t == 0) {
                play(level, gate, VoyagerSounds.GATE_CHARGE.get(), 2.5f, 1.0f);
            }
            if (t < GATE_VANISH_TICK) {
                vortex(level, gx, gy, gz, t, 4.5 - t * 0.085);
                spray(level, ParticleTypes.PORTAL, sx, sy + 1.0, sz, 6, 0.35, 0.9, 0.35, 0.02);
                if (t > 20) {
                    spray(level, ParticleTypes.DRAGON_BREATH, gx, gy, gz, 2, 0.6, 0.6, 0.3, 0.01);
                }
                return true;
            }
            if (t == GATE_VANISH_TICK) {
                vanish.run();
                play(level, gate, VoyagerSounds.GATE_WARP.get(), 3.0f, 1.0f);
                spray(level, ParticleTypes.FLASH, sx, sy + 1.0, sz, 1, 0.0, 0.0, 0.0, 0.0);
                spray(level, ParticleTypes.END_ROD, sx, sy + 1.0, sz, 60, 0.4, 0.8, 0.4, 0.18);
                spray(level, ParticleTypes.REVERSE_PORTAL, gx, gy, gz, 160, 1.0, 1.0, 0.4, 0.35);
                beam(level, stand, true);   // and up they go
            }
            if (t < GATE_VANISH_TICK + 25) {
                spray(level, ParticleTypes.REVERSE_PORTAL, gx, gy, gz, 8, 2.0, 2.0, 0.3, 0.05);
                return true;
            }
            return false;
        }));
    }

    /** The ring lights up again and the Voyager steps out of the flash (callback). */
    public static void gateArrival(final ServerLevel level, final BlockPos gate, final BlockPos stand, final Runnable appear) {
        final double gx = gate.getX() + 0.5, gy = gate.getY() + 0.5, gz = gate.getZ() + 0.5;
        final double sx = stand.getX() + 0.5, sy = stand.getY(), sz = stand.getZ() + 0.5;
        SHOWS.add(new Show(level, t -> {
            if (t == 0) {
                play(level, gate, VoyagerSounds.GATE_CHARGE.get(), 2.0f, 1.15f);
                beam(level, stand, false);   // the beam comes down first, the Voyager with it
            }
            if (t < GATE_APPEAR_TICK) {
                vortex(level, gx, gy, gz, t, 1.0 + t * 0.11);
                return true;
            }
            if (t == GATE_APPEAR_TICK) {
                appear.run();
                play(level, gate, VoyagerSounds.GATE_WARP.get(), 2.5f, 0.9f);
                spray(level, ParticleTypes.FLASH, sx, sy + 1.0, sz, 1, 0.0, 0.0, 0.0, 0.0);
                spray(level, ParticleTypes.PORTAL, sx, sy + 1.0, sz, 80, 0.5, 1.0, 0.5, 0.4);
                spray(level, ParticleTypes.END_ROD, sx, sy + 1.0, sz, 30, 0.5, 0.8, 0.5, 0.1);
            }
            if (t < GATE_APPEAR_TICK + 20) {
                spray(level, ParticleTypes.REVERSE_PORTAL, gx, gy, gz, 6, 2.0, 2.0, 0.3, 0.05);
                return true;
            }
            return false;
        }));
    }

    // ------------------------------------------------------------------ Wizard's Tower
    //
    // The tower's numbers: the owner judges the show in the game, so every timing (in ticks), height and
    // distance (in blocks) and colour lives here, under a name of its own.

    /** The runes wake within this many ticks, one candle after another round the circle (3 s). */
    public static final int TOWER_RUNES_TICKS = 60;
    /** While the runes wake the Voyager is drawn to the centre of the circle in this many ticks... */
    private static final int TOWER_GLIDE_TICKS = 20;
    /** ...when they stand at most this far from it (further away they rise where they stand). */
    private static final double TOWER_GLIDE_MAX = 4.0;
    /** How high the Voyager floats above the floor of the circle, and how long the rise takes (3.5 s). */
    public static final double TOWER_LIFT = 3.0;
    private static final int TOWER_RISE_TICKS = 70;
    /** A breath at the top before the star takes them. */
    private static final int TOWER_HOVER_TICKS = 12;
    /** The tick the Voyager vanishes and the shooting star leaves: the hand-over to the journey (7.1 s). */
    public static final int TOWER_VANISH_TICK = TOWER_RUNES_TICKS + TOWER_RISE_TICKS + TOWER_HOVER_TICKS;
    /** The spiral of glyphs round the rising Voyager: its radius at the floor and at the top. */
    private static final double SPIRAL_WIDE = 2.4;
    private static final double SPIRAL_TIGHT = 0.5;
    /** The shooting star's arc: how high it climbs, how far it goes away from the tower, how long it takes. */
    private static final double STAR_CLIMB = 80.0;
    private static final double STAR_REACH = 110.0;
    private static final int STAR_FLIGHT_TICKS = 50;
    /** The trail: how far back along the arc (a share of the whole arc) the star still sparkles, in how many points. */
    private static final double STAR_TRAIL = 0.12;
    private static final int STAR_TRAIL_POINTS = 10;
    /** Homecoming: the falling star lands on this tick (2 s); the Voyager appears above the circle a little later and floats down. */
    public static final int TOWER_IMPACT_TICK = 40;
    public static final int TOWER_APPEAR_TICK = 50;
    private static final int TOWER_DESCEND_TICKS = 50;
    /** The ring of sparks that runs out along the floor from the impact, in blocks per tick. */
    private static final double RING_SPEED = 0.3;
    /** The idle shimmer over the circle: one glyph mote every so many ticks, idle and while the candles burn. */
    private static final int AMBIENT_IDLE_EVERY = 14;
    private static final int AMBIENT_BURNING_EVERY = 4;
    /** Starlight: a white-gold head, gold sparks, a warm trail, and night blue for the circle's own motes. No purple. */
    private static final DustParticleOptions STAR_WHITE = new DustParticleOptions(new Vector3f(1.0f, 0.97f, 0.86f), 2.0f);
    private static final DustParticleOptions STAR_GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.80f, 0.36f), 1.3f);
    private static final DustParticleOptions STAR_TRAIL_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.90f, 0.62f), 0.9f);
    private static final DustParticleOptions CIRCLE_BLUE = new DustParticleOptions(new Vector3f(0.42f, 0.60f, 1.0f), 0.7f);

    /** The scoreboard tag of a lifted entity. It is saved with the entity, so a lift cut short by a crash is found again. */
    public static final String LIFT_TAG = "voyager_star_lift";
    /** The entities a running show holds in the air right now. */
    private static final Set<UUID> LIFTING = new HashSet<>();
    /** The server is stopping: an interrupted send-off only lets go of the Voyager, it hands nobody over to a journey. */
    private static boolean stopping = false;

    /** Takes the entity out of gravity's hands for a show: from now on it is where the show puts it, tick by tick. */
    private static void hold(final LivingEntity entity) {
        entity.addTag(LIFT_TAG);
        LIFTING.add(entity.getUUID());
        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
    }

    /** Puts a held entity where the show wants it, with no path to follow and no speed of its own. */
    private static void place(final LivingEntity entity, final double x, final double y, final double z) {
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
        }
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0.0f;
        entity.setPos(x, y, z);
    }

    /** Gives the entity back to gravity, standing still with no fall to remember. Safe to call more than once. */
    private static void release(final LivingEntity entity) {
        LIFTING.remove(entity.getUUID());
        entity.removeTag(LIFT_TAG);
        entity.setNoGravity(false);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0.0f;
    }

    /** Whether a running show holds this entity in the air. */
    public static boolean isLifted(final Entity entity) {
        return entity != null && LIFTING.contains(entity.getUUID());
    }

    /**
     * An entity with the lift tag that no running show holds: the show was cut short (the server stopped
     * or crashed, the chunk unloaded, the entity was saved and loaded again). It gets gravity back, and the
     * log says so. Called as an entity joins a level, by the Departure Point every colony tick and by the
     * Voyager's AI. Returns whether anything had to be put right.
     */
    public static boolean settleIfStranded(final Entity entity) {
        if (entity == null || !entity.getTags().contains(LIFT_TAG) || LIFTING.contains(entity.getUUID())) {
            return false;
        }
        entity.removeTag(LIFT_TAG);
        entity.setNoGravity(false);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0.0f;
        Voyager.LOGGER.info("[Voyager] {} was left floating by a show that could not end - back on their feet", entity.getName().getString());
        return true;
    }

    private static double smooth(final double x) {
        final double c = Math.max(0.0, Math.min(1.0, x));
        return c * c * (3.0 - 2.0 * c);
    }

    /** The height feet stand at in this cell: the top of its floor block (a slab counts). */
    private static double floorOf(final ServerLevel level, final BlockPos stand) {
        final BlockPos below = stand.below();
        final VoxelShape shape = level.getBlockState(below).getCollisionShape(level, below);
        return shape.isEmpty() ? stand.getY() : below.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
    }

    /** Level, away from the tower: from the hut over the circle and on (north for the pack's own towers). */
    private static Vec3 awayFrom(final BlockPos stand, final BlockPos tower) {
        final double dx = stand.getX() - tower.getX();
        final double dz = stand.getZ() - tower.getZ();
        final double length = Math.sqrt(dx * dx + dz * dz);
        return length < 1.0e-3 ? new Vec3(0.0, 0.0, -1.0) : new Vec3(dx / length, 0.0, dz / length);
    }

    /** A point of the shooting star's arc, s from 0 (where it starts) to 1 (gone): steep at first, shallow at the end. */
    private static Vec3 arc(final Vec3 start, final Vec3 away, final double s) {
        final double up = STAR_CLIMB * (1.0 - (1.0 - s) * (1.0 - s));
        final double out = STAR_REACH * s * s;
        return start.add(away.x * out, up, away.z * out);
    }

    /**
     * The star at s on its arc, seen from far: a white-gold head and a trail of fading sparkles behind it.
     * behind is +1 when the trail lies toward the far end of the arc (the falling star), -1 toward its start.
     */
    private static void starAt(final ServerLevel level, final Vec3 start, final Vec3 away, final double s, final int behind) {
        final Vec3 head = arc(start, away, s);
        sprayFar(level, STAR_WHITE, head.x, head.y, head.z, 3, 0.12, 0.12, 0.12, 0.0);
        sprayFar(level, STAR_GOLD, head.x, head.y, head.z, 2, 0.3, 0.3, 0.3, 0.0);
        sprayFar(level, ParticleTypes.END_ROD, head.x, head.y, head.z, 1, 0.1, 0.1, 0.1, 0.01);
        for (int k = 1; k <= STAR_TRAIL_POINTS; k++) {
            final double at = s + behind * STAR_TRAIL * k / STAR_TRAIL_POINTS;
            if (at < 0.0 || at > 1.0 || RANDOM.nextInt(STAR_TRAIL_POINTS + 1) < k) {
                continue;
            }
            final Vec3 p = arc(start, away, at);
            sprayFar(level, STAR_TRAIL_DUST, p.x, p.y, p.z, 1, 0.2, 0.2, 0.2, 0.0);
            if (k <= 3 && RANDOM.nextInt(3) == 0) {
                sprayFar(level, ParticleTypes.FIREWORK, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0.02);
            }
        }
    }

    /** n enchanting glyphs that fly from (fx, fy, fz) to (tx, ty, tz) - the particle flies toward its spawn point. */
    private static void glyphs(final ServerLevel level, final double tx, final double ty, final double tz,
                               final double fx, final double fy, final double fz, final int n) {
        for (int i = 0; i < n; i++) {
            dart(level, ParticleTypes.ENCHANT, tx, ty, tz,
                    fx - tx + (RANDOM.nextDouble() - 0.5) * 0.4, fy - ty + (RANDOM.nextDouble() - 0.5) * 0.4, fz - tz + (RANDOM.nextDouble() - 0.5) * 0.4);
        }
    }

    /** Four arms of gold round the rising Voyager, each climbing from the floor past their head, shedding glyphs toward them. */
    private static void spiral(final ServerLevel level, final double cx, final double floor, final double cz, final double centreY,
                               final int t, final double radius) {
        final double height = centreY - floor + 1.4;
        for (int k = 0; k < 4; k++) {
            final double climb = (t * 0.04 + k * 0.25) % 1.0;
            final double a = t * 0.32 + k * Math.PI / 2.0;
            final double px = cx + Math.cos(a) * radius;
            final double pz = cz + Math.sin(a) * radius;
            final double py = floor + 0.1 + climb * height;
            spray(level, STAR_GOLD, px, py, pz, 1, 0.0, 0.0, 0.0, 0.0);
            if (RANDOM.nextInt(2) == 0) {
                glyphs(level, cx, centreY, cz, px, py, pz, 1);
            }
        }
        if (t % 4 == 0) {
            spray(level, CIRCLE_BLUE, cx, floor + 0.1, cz, 2, radius * 0.5, 0.05, radius * 0.5, 0.0);
        }
    }

    /** A ring of sparks on the floor of the circle. */
    private static void sparkRing(final ServerLevel level, final double cx, final double y, final double cz, final double radius) {
        final int points = Math.max(10, (int) (radius * 8.0));
        for (int i = 0; i < points; i++) {
            final double a = 2.0 * Math.PI * i / points + radius;
            final double px = cx + Math.cos(a) * radius;
            final double pz = cz + Math.sin(a) * radius;
            spray(level, STAR_GOLD, px, y, pz, 1, 0.03, 0.0, 0.03, 0.0);
            if (i % 3 == 0) {
                dart(level, ParticleTypes.FIREWORK, px, y + 0.05, pz, Math.cos(a) * 0.05, 0.03, Math.sin(a) * 0.05);
            }
        }
    }

    /**
     * The Wizard's Tower's send-off: the runes round the star circle wake one after another (each candle
     * lights and sends a stream of glyphs to the Voyager), the Voyager is drawn to the centre and rises
     * slowly inside a tightening spiral of glyphs, and at the top vanishes in a burst of sparks: a star
     * streaks up and away from the tower along an arc that bends from steep to shallow. The Voyager is
     * held in the air by the show and given back to gravity before the hand-over (vanish); a show that
     * cannot end that way (the Voyager or the building gone) lets go and hands over at once.
     *
     * @param stand   the departure cell over the circle's centre
     * @param tower   where the star flies away from (the hut)
     * @param candles the tagged candles in the order they wake
     * @param light   lights one candle (the building's own, which only touches tagged candles)
     * @param alive   whether the building still stands
     */
    public static void towerDeparture(final ServerLevel level, final BlockPos stand, final BlockPos tower, final List<BlockPos> candles,
                                      final Consumer<BlockPos> light, final LivingEntity voyager, final BooleanSupplier alive,
                                      final Runnable vanish) {
        final List<BlockPos> runes = List.copyOf(candles);
        final double cx = stand.getX() + 0.5;
        final double cz = stand.getZ() + 0.5;
        final double floor = floorOf(level, stand);
        final Vec3 away = awayFrom(stand, tower);
        final Vec3 from = voyager.position();
        final boolean glide = Math.hypot(from.x - cx, from.z - cz) <= TOWER_GLIDE_MAX;
        final double bx = glide ? cx : from.x;
        final double by = glide ? floor : from.y;
        final double bz = glide ? cz : from.z;
        final int perRune = runes.isEmpty() ? TOWER_RUNES_TICKS : Math.max(1, TOWER_RUNES_TICKS / runes.size());
        final boolean[] handedOver = {false};
        hold(voyager);
        SHOWS.add(new Show(level, t -> {
            if (!handedOver[0] && (voyager.isRemoved() || !voyager.isAlive() || (t % 20 == 0 && !alive.getAsBoolean()))) {
                handedOver[0] = true;
                release(voyager);
                vanish.run();
                return false;
            }
            final double chest = voyager.getY() + voyager.getBbHeight() * 0.6;
            if (t == 0) {
                play(level, stand, VoyagerSounds.RUNES_WAKE.get(), 2.0f, 1.0f);
            }
            if (t < TOWER_RUNES_TICKS) {
                final double g = glide ? smooth(t / (double) TOWER_GLIDE_TICKS) : 1.0;
                place(voyager, from.x + (bx - from.x) * g, from.y + (by - from.y) * g, from.z + (bz - from.z) * g);
                if (t % perRune == 0 && t / perRune < runes.size()) {
                    final BlockPos rune = runes.get(t / perRune);
                    light.accept(rune);
                    spray(level, STAR_GOLD, rune.getX() + 0.5, rune.getY() + 0.6, rune.getZ() + 0.5, 6, 0.15, 0.15, 0.15, 0.0);
                    spray(level, ParticleTypes.WAX_OFF, rune.getX() + 0.5, rune.getY() + 0.7, rune.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.5);
                }
                final int woken = Math.min(runes.size(), t / perRune + 1);
                for (int i = 0; i < woken; i++) {
                    // the rune waking now streams densely, the ones before it keep a thin thread
                    if (i == woken - 1 || RANDOM.nextInt(3) == 0) {
                        final BlockPos rune = runes.get(i);
                        glyphs(level, voyager.getX(), chest, voyager.getZ(), rune.getX() + 0.5, rune.getY() + 0.8, rune.getZ() + 0.5, i == woken - 1 ? 3 : 1);
                    }
                }
                return true;
            }
            if (t < TOWER_VANISH_TICK) {
                final double s = smooth((t - TOWER_RUNES_TICKS) / (double) TOWER_RISE_TICKS);
                place(voyager, bx, by + TOWER_LIFT * s, bz);
                spiral(level, bx, by, bz, chest, t, SPIRAL_WIDE + (SPIRAL_TIGHT - SPIRAL_WIDE) * s);
                return true;
            }
            // the vanish: a burst of sparks, and a star where the Voyager was
            handedOver[0] = true;
            final Vec3 top = new Vec3(bx, chest, bz);
            release(voyager);
            vanish.run();
            play(level, stand, VoyagerSounds.STAR_RISE.get(), 3.0f, 1.0f);
            spray(level, ParticleTypes.FIREWORK, top.x, top.y, top.z, 40, 0.3, 0.4, 0.3, 0.22);
            spray(level, STAR_GOLD, top.x, top.y, top.z, 30, 0.6, 0.7, 0.6, 0.0);
            spray(level, STAR_WHITE, top.x, top.y, top.z, 10, 0.2, 0.2, 0.2, 0.0);
            spray(level, ParticleTypes.WAX_OFF, top.x, top.y, top.z, 20, 0.5, 0.6, 0.5, 1.0);
            SHOWS.add(new Show(level, f -> {
                if (f > STAR_FLIGHT_TICKS) {
                    return false;
                }
                starAt(level, top, away, f / (double) STAR_FLIGHT_TICKS, -1);
                return true;
            }));
            return false;
        }, () -> {
            // ended any other way (the world unloaded, a step that threw): let go, and hand over unless stopping
            release(voyager);
            if (!handedOver[0] && !stopping) {
                handedOver[0] = true;
                vanish.run();
            }
        }));
    }

    /**
     * The Wizard's Tower's homecoming: a falling star comes down the mirrored arc and lands in the circle,
     * a ring of sparks runs out along the floor to the rune stones and puts the candles out as it passes
     * (snuff is null while another Voyager of the building is still in the End: then they keep burning),
     * and the Voyager appears above the circle (appear) and floats down to the floor. On the floor they
     * have gravity again, and done runs - once, also when the show cannot end that way (the Voyager
     * removed or dead, the server stopping).
     */
    public static void towerArrival(final ServerLevel level, final BlockPos stand, final BlockPos tower, final List<BlockPos> candles,
                                    final Consumer<BlockPos> snuff, final LivingEntity voyager, final Runnable appear, final Runnable done) {
        final List<BlockPos> runes = List.copyOf(candles);
        final double cx = stand.getX() + 0.5;
        final double cz = stand.getZ() + 0.5;
        final double floor = floorOf(level, stand);
        final Vec3 away = awayFrom(stand, tower);
        final Vec3 ground = new Vec3(cx, floor + 0.2, cz);
        double reach = 3.0;
        for (final BlockPos rune : runes) {
            reach = Math.max(reach, Math.hypot(rune.getX() + 0.5 - cx, rune.getZ() + 0.5 - cz) + 1.0);
        }
        final double ringEnd = reach;
        final boolean[] passed = new boolean[runes.size()];
        final boolean[] lifted = {false};
        final boolean[] finished = {false};
        final Runnable finish = () -> {
            if (finished[0]) {
                return;
            }
            finished[0] = true;
            if (lifted[0]) {
                release(voyager);
            }
            done.run();
        };
        SHOWS.add(new Show(level, t -> {
            if (t == 0) {
                play(level, stand, VoyagerSounds.STAR_FALL.get(), 3.0f, 1.0f);
            }
            if (t < TOWER_IMPACT_TICK) {
                starAt(level, ground, away, 1.0 - t / (double) TOWER_IMPACT_TICK, 1);
            } else if (t == TOWER_IMPACT_TICK) {
                spray(level, ParticleTypes.FIREWORK, cx, floor + 0.3, cz, 50, 0.4, 0.2, 0.4, 0.3);
                spray(level, STAR_GOLD, cx, floor + 0.3, cz, 40, 1.0, 0.3, 1.0, 0.0);
                spray(level, STAR_WHITE, cx, floor + 0.6, cz, 12, 0.3, 0.5, 0.3, 0.0);
                spray(level, ParticleTypes.WAX_OFF, cx, floor + 0.5, cz, 20, 0.8, 0.4, 0.8, 1.0);
            }
            final double radius = (t - TOWER_IMPACT_TICK) * RING_SPEED;
            if (radius >= 0.0 && radius <= ringEnd) {
                sparkRing(level, cx, floor + 0.12, cz, radius);
                for (int i = 0; i < runes.size(); i++) {
                    final BlockPos rune = runes.get(i);
                    if (passed[i] || Math.hypot(rune.getX() + 0.5 - cx, rune.getZ() + 0.5 - cz) > radius) {
                        continue;
                    }
                    passed[i] = true;
                    spray(level, STAR_GOLD, rune.getX() + 0.5, rune.getY() + 0.5, rune.getZ() + 0.5, 4, 0.15, 0.2, 0.15, 0.0);
                    if (snuff != null) {
                        snuff.accept(rune);
                        level.playSound(null, rune, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 1.0f);
                        spray(level, ParticleTypes.SMOKE, rune.getX() + 0.5, rune.getY() + 0.7, rune.getZ() + 0.5, 4, 0.05, 0.1, 0.05, 0.01);
                    }
                }
            }
            if (t == TOWER_APPEAR_TICK) {
                appear.run();
                if (!voyager.isRemoved() && voyager.isAlive()) {
                    hold(voyager);
                    lifted[0] = true;
                    place(voyager, cx, floor + TOWER_LIFT, cz);
                    final double chest = floor + TOWER_LIFT + voyager.getBbHeight() * 0.6;
                    spray(level, STAR_GOLD, cx, chest, cz, 25, 0.4, 0.6, 0.4, 0.0);
                    spray(level, ParticleTypes.WAX_OFF, cx, chest, cz, 15, 0.4, 0.6, 0.4, 1.0);
                } else {
                    finish.run();
                }
            } else if (t > TOWER_APPEAR_TICK && !finished[0]) {
                if (voyager.isRemoved() || !voyager.isAlive()) {
                    finish.run();
                } else {
                    final int d = t - TOWER_APPEAR_TICK;
                    final double s = smooth(d / (double) TOWER_DESCEND_TICKS);
                    place(voyager, cx, floor + TOWER_LIFT * (1.0 - s), cz);
                    final double chest = voyager.getY() + voyager.getBbHeight() * 0.6;
                    if (t % 2 == 0) {
                        final double a = RANDOM.nextDouble() * 2.0 * Math.PI;
                        glyphs(level, cx, chest, cz, cx + Math.cos(a) * 1.6, chest + RANDOM.nextDouble() - 0.3, cz + Math.sin(a) * 1.6, 1);
                    }
                    spray(level, STAR_GOLD, cx, voyager.getY() + 0.1, cz, 1, 0.3, 0.05, 0.3, 0.0);
                    if (d >= TOWER_DESCEND_TICKS) {
                        finish.run();
                        spray(level, ParticleTypes.WAX_OFF, cx, floor + 0.2, cz, 12, 0.5, 0.1, 0.5, 1.0);
                    }
                }
            }
            return !(finished[0] && radius > ringEnd);
        }, finish));
    }

    /**
     * The Wizard's Tower's idle shimmer: now and then an enchanting glyph drifts in over the star circle and
     * a faint blue mote rises from its floor; while the candles burn it comes thicker, with gold over the
     * flames. One per circle; it ends when the building is gone or unloaded.
     */
    public static void ambientTower(final ServerLevel level, final BlockPos stand, final List<BlockPos> candles,
                                    final BooleanSupplier alive, final BooleanSupplier burning) {
        if (!AMBIENT.add(stand)) {
            return;
        }
        final List<BlockPos> runes = List.copyOf(candles);
        final double cx = stand.getX() + 0.5;
        final double cz = stand.getZ() + 0.5;
        final double floor = floorOf(level, stand);
        final boolean[] lit = {burning.getAsBoolean()};
        SHOWS.add(new Show(level, t -> {
            if (t % 100 == 0 && !alive.getAsBoolean()) {
                return false;
            }
            if (t % 20 == 0) {
                lit[0] = burning.getAsBoolean();
            }
            if (t % (lit[0] ? AMBIENT_BURNING_EVERY : AMBIENT_IDLE_EVERY) == 0) {
                final double a = RANDOM.nextDouble() * 2.0 * Math.PI;
                final double r = 1.5 + RANDOM.nextDouble() * 2.0;
                glyphs(level, cx, floor + 0.9, cz, cx + Math.cos(a) * r, floor + 0.4 + RANDOM.nextDouble() * 1.2, cz + Math.sin(a) * r, 1);
            }
            if (t % 50 == 0) {
                spray(level, CIRCLE_BLUE, cx, floor + 0.15, cz, lit[0] ? 3 : 1, 1.2, 0.05, 1.2, 0.0);
            }
            if (lit[0] && t % 12 == 0 && !runes.isEmpty()) {
                final BlockPos rune = runes.get(RANDOM.nextInt(runes.size()));
                spray(level, STAR_GOLD, rune.getX() + 0.5, rune.getY() + 0.9, rune.getZ() + 0.5, 1, 0.08, 0.1, 0.08, 0.0);
            }
            return true;
        }, () -> AMBIENT.remove(stand)));
    }

    /** Six arms of End light spiralling in the vertical plane of the ring. */
    private static void vortex(final ServerLevel level, final double gx, final double gy, final double gz, final int t, final double radius) {
        for (int k = 0; k < 6; k++) {
            final double a = t * 0.32 + k * Math.PI / 3.0;
            final double px = gx + Math.cos(a) * radius;
            final double py = gy + Math.sin(a) * radius;
            dart(level, ParticleTypes.REVERSE_PORTAL, px, py, gz, -Math.cos(a) * 0.08, -Math.sin(a) * 0.08, 0.0);
            if (RANDOM.nextInt(3) == 0) {
                dart(level, ParticleTypes.END_ROD, px, py, gz + (RANDOM.nextDouble() - 0.5) * 0.6, -Math.sin(a) * 0.04, Math.cos(a) * 0.04, 0.0);
            }
        }
    }
}
