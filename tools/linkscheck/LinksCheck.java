package me.lovkar.voyagerlinkscheck;

import com.mojang.authlib.GameProfile;
import me.lovkar.voyager.VoyagerConfig;
import me.lovkar.voyager.links.Welcome;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Headless check of the welcome line with the Discord and Patreon links on the dedicated test server.
 *
 * <p>Default run: a new fake player is offered the line once (one line, both links clickable, the shared marker
 * PlayerPersisted / lovkar_mods / welcome_shown set), a second login, a rejoin from the saved player data and a
 * death (restoreFrom) send nothing, and a player who already carries
 * the shared marker (as if Colony Seasons had set it) gets nothing and keeps the keys beside it. {@code -Mode off}
 * ({@code rigconfig-off/voyager-server.toml} with links.showWelcome = false): nothing is sent and no marker is
 * written, and after the switch is turned on the same player is greeted once. Prints "[linkscheck] CHECK ..." lines
 * and "[linkscheck] RESULT linkscheck: PASS|FAIL", then halts.</p>
 */
@Mod("voyagerlinkscheck")
public class LinksCheck {
    private static final Logger LOGGER = LoggerFactory.getLogger("voyagerlinkscheck");
    /** The approved sentence, written out here by hand so a changed constant in the mod cannot agree with itself. */
    private static final String APPROVED = "Thanks for playing Lovkar's mods! News, help and test builds on Discord: discord.gg/BVztrTtXFu"
            + " · Support the mods on Patreon: patreon.com/cw/Lovkar";
    private static final String DISCORD = "https://discord.gg/BVztrTtXFu";
    private static final String PATREON = "https://www.patreon.com/cw/Lovkar";
    private int ticks = 0;
    private boolean failed = false;
    private boolean loginPosted = true;

    /** A fake player that keeps every system message it is sent (FakePlayer itself drops them). */
    static final class Listener extends FakePlayer {
        final List<Component> got = new ArrayList<>();

        Listener(final ServerLevel level, final GameProfile profile) {
            super(level, profile);
        }

        @Override
        public void sendSystemMessage(final Component message, final boolean overlay) {
            got.add(message);
        }

        int welcomes() {
            int n = 0;
            for (final Component c : got) {
                n += c.getString().equals(APPROVED) ? 1 : 0;
            }
            return n;
        }
    }

    public LinksCheck() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void check(final String what, final boolean ok, final String detail) {
        LOGGER.info("[linkscheck] CHECK {}: {} {}", what, ok ? "OK" : "FAIL", detail);
        failed |= !ok;
    }

    private void onTick(final ServerTickEvent.Post event) {
        if (++ticks != 100) {
            return;
        }
        final MinecraftServer server = event.getServer();
        try {
            final String mode = readMode();
            LOGGER.info("[linkscheck] mode '{}'", mode);
            final ServerLevel level = server.getLevel(Level.OVERWORLD);
            check("overworld loaded", level != null, "");
            checkEq("Welcome.TEXT is the approved sentence word for word", Welcome.TEXT, APPROVED);
            if ("off".equals(mode)) {
                runOff(level);
            } else {
                runDefault(level);
            }
        } catch (final Throwable t) {
            check("probe ran to the end", false, t.toString());
        }
        LOGGER.info("[linkscheck] RESULT linkscheck: {}", failed ? "FAIL" : "PASS");
        server.halt(false);
    }

    private static String readMode() throws Exception {
        final Path file = Path.of("probe-mode.txt");
        return Files.exists(file) ? Files.readString(file, StandardCharsets.US_ASCII).trim() : "";
    }

    // ---------------------------------------------------------------- the default run

    private void runDefault(final ServerLevel level) {
        check("links.showWelcome is on by default", VoyagerConfig.showWelcome() && VoyagerConfig.DEFAULT_SHOW_WELCOME, "");
        final int sent0 = Welcome.sent();
        final Listener first = listener(level, "first");
        check("a new player has no marker", !marked(first), "");
        login(first);
        checkEq("the first login: exactly one welcome line", first.welcomes(), 1);
        final Component line = first.got.stream().filter(c -> c.getString().equals(APPROVED)).findFirst().orElse(null);
        final List<String> links = new ArrayList<>();
        if (line != null) {
            line.visit((FormattedText.StyledContentConsumer<Void>) (style, text) -> {
                final ClickEvent click = style.getClickEvent();
                if (click != null) {
                    links.add(text + " -> " + click.getAction().name() + " " + click.getValue());
                }
                return Optional.empty();
            }, Style.EMPTY);
        }
        checkEq("its two links open their URLs from the right words", links,
                List.of("discord.gg/BVztrTtXFu -> OPEN_URL " + DISCORD, "patreon.com/cw/Lovkar -> OPEN_URL " + PATREON));
        check("the marker is set at PlayerPersisted / lovkar_mods / welcome_shown", marked(first) && Welcome.shown(first), "");
        checkEq("the line was counted once", Welcome.sent() - sent0, 1);
        login(first);
        checkEq("a second login (a rejoin): no line", first.welcomes(), 1);
        check("a second offer: false", !Welcome.offer(first), "");
        checkEq("still counted once", Welcome.sent() - sent0, 1);
        // a real rejoin: a new player object read back from the saved player data
        final Listener rejoined = listener(level, "first");
        rejoined.load(first.saveWithoutId(new CompoundTag()));
        check("a rejoin (saved and loaded player data) keeps the marker", marked(rejoined), "");
        login(rejoined);
        checkEq("and its login sends no line", rejoined.welcomes(), 0);
        // death: the new player object of the same player keeps the marker
        final Listener reborn = listener(level, "first");
        try {
            reborn.restoreFrom(first, false);
        } catch (final RuntimeException refused) {
            LOGGER.info("[linkscheck] restoreFrom on a fake player: {}", refused.getClass().getSimpleName());
        }
        check("after death (restoreFrom) the marker is kept", marked(reborn), "");
        login(reborn);
        checkEq("and a login after it sends no line", reborn.welcomes(), 0);
        checkEq("still counted once after the rejoin and the death", Welcome.sent() - sent0, 1);

        // another of the owner's mods set the marker first, and keeps a key of its own beside it
        final Listener other = listener(level, "other");
        final CompoundTag persisted = new CompoundTag();
        final CompoundTag shared = new CompoundTag();
        shared.putBoolean("welcome_shown", true);
        shared.putInt("other_mod_key", 7);
        persisted.put("lovkar_mods", shared);
        persisted.putString("another_compound", "kept");
        other.getPersistentData().put("PlayerPersisted", persisted);
        login(other);
        check("the marker already set by another mod: no line, its keys untouched", other.welcomes() == 0
                && sharedOf(other) != null && sharedOf(other).getInt("other_mod_key") == 7 && marked(other)
                && "kept".equals(other.getPersistentData().getCompound("PlayerPersisted").getString("another_compound")),
                other.got.size() + " messages");
        checkEq("the counter did not move for it", Welcome.sent() - sent0, 1);

        // a shared compound with another mod's key but no marker: the line, and the key is kept
        final Listener sibling = listener(level, "sibling");
        final CompoundTag p2 = new CompoundTag();
        final CompoundTag s2 = new CompoundTag();
        s2.putInt("other_mod_key", 9);
        p2.put("lovkar_mods", s2);
        sibling.getPersistentData().put("PlayerPersisted", p2);
        login(sibling);
        check("a shared compound with another key and no marker: the line, the marker, the other key kept", sibling.welcomes() == 1
                && marked(sibling) && sharedOf(sibling).getInt("other_mod_key") == 9, sibling.got.size() + " messages");
        check("the real login event reached the welcome (no fallback was needed)", loginPosted, "");
    }

    // ---------------------------------------------------------------- -Mode off

    private void runOff(final ServerLevel level) {
        check("links.showWelcome is off from the seeded file", !VoyagerConfig.showWelcome(), "");
        final int sent0 = Welcome.sent();
        final Listener p = listener(level, "off");
        login(p);
        check("switch off: no line and no marker written", p.welcomes() == 0 && p.got.isEmpty() && !marked(p)
                && !p.getPersistentData().contains("PlayerPersisted"), p.got.size() + " messages");
        checkEq("switch off: nothing counted", Welcome.sent() - sent0, 0);
        showWelcome(true);
        check("the switch is on now", VoyagerConfig.showWelcome(), "");
        login(p);
        checkEq("switched on later: the same player is greeted once", p.welcomes(), 1);
        check("and the marker is written then", marked(p), "");
        login(p);
        checkEq("and not again", p.welcomes(), 1);
        showWelcome(false);
    }

    // ---------------------------------------------------------------- helpers

    private Listener listener(final ServerLevel level, final String name) {
        final UUID id = UUID.nameUUIDFromBytes(("linkscheck-" + name).getBytes(StandardCharsets.US_ASCII));
        return new Listener(level, new GameProfile(id, "linkscheck_" + name));
    }

    /** The real login event, posted on the game bus the way the player list posts it; if another listener chokes on a fake player, Welcome.offer is called. */
    private void login(final Listener p) {
        try {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
        } catch (final Throwable choked) {
            loginPosted = false;
            LOGGER.info("[linkscheck] the login event did not get through for a fake player ({}); Welcome.offer is called instead",
                    choked.getClass().getSimpleName());
            Welcome.offer(p);
        }
    }

    /** The persistent marker compound, read with the literal names. */
    private static CompoundTag sharedOf(final Player p) {
        final CompoundTag data = p.getPersistentData();
        if (!data.contains("PlayerPersisted", Tag.TAG_COMPOUND)) {
            return null;
        }
        final CompoundTag persisted = data.getCompound("PlayerPersisted");
        return persisted.contains("lovkar_mods", Tag.TAG_COMPOUND) ? persisted.getCompound("lovkar_mods") : null;
    }

    private static boolean marked(final Player p) {
        final CompoundTag shared = sharedOf(p);
        return shared != null && shared.getBoolean("welcome_shown");
    }

    private void showWelcome(final boolean on) {
        try {
            final Field f = VoyagerConfig.class.getDeclaredField("SHOW_WELCOME");
            f.setAccessible(true);
            final ModConfigSpec.BooleanValue b = (ModConfigSpec.BooleanValue) f.get(null);
            b.set(on);
            b.clearCache();
        } catch (final ReflectiveOperationException | ClassCastException unreadable) {
            check("the switch links.showWelcome can be set", false, unreadable.getClass().getSimpleName());
        }
    }

    private void checkEq(final String what, final Object got, final Object want) {
        check(what, java.util.Objects.equals(got, want), "got " + got + ", want " + want);
    }
}
