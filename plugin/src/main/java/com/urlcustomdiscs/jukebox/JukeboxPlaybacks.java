package com.urlcustomdiscs.jukebox;

import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.item.DiscItemFactory;
import com.urlcustomdiscs.item.DiscItemInspector;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Stops jukeboxes at the real end of our discs.
 *
 * <p>Every slot is registered with a very long length, so Minecraft never cuts a song short;
 * without this class the jukebox would stay "playing" (comparator on, disc stuck) long after
 * the sound ended. A playback is remembered with its end time and checked twice a second.
 *
 * <p>Bedrock players (through Geyser) never stop a jukebox sound by themselves when they walk away,
 * and a stereo disc does not fade with distance there: they would hear it from anywhere until it ends.
 * So the Bedrock players who heard a stereo disc start get it stopped once they are out of range, as
 * Java players lose it when the jukebox unloads.
 *
 * <p>Main thread only.
 */
public final class JukeboxPlaybacks {

    /** Distance up to which a jukebox song is sent to players, as in vanilla. */
    private static final double HEARING_RANGE = 64;

    /** Small margin so the very end of the sound is never cut. */
    private static final long END_MARGIN_MILLIS = 500;

    private record Position(UUID world, int x, int y, int z) {
        static Position of(Block block) {
            return new Position(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }

    /** {@code bedrockListeners}: Bedrock players still in range of a stereo disc (empty for mono). */
    private record Playback(String discId, int slot, long endsAtMillis, Set<UUID> bedrockListeners) {
    }

    private final DiscItemFactory items;
    private final DiscItemInspector inspector;
    private final Map<Position, Playback> playbacks = new HashMap<>();
    private Predicate<UUID> bedrockCheck = uuid -> false;

    public JukeboxPlaybacks(DiscItemFactory items, DiscItemInspector inspector) {
        this.items = items;
        this.inspector = inspector;
    }

    /** Tells Bedrock players apart (same check as for the Java pack). */
    public void useBedrockCheck(Predicate<UUID> bedrockCheck) {
        this.bedrockCheck = bedrockCheck;
    }

    /**
     * Called one tick after something may have changed a jukebox (a song started, a player clicked it).
     *
     * @param freshInsert true when the jukebox was empty before, i.e. a disc may have just started.
     */
    public void check(Block block, boolean freshInsert) {
        Position position = Position.of(block);
        if (!(block.getState(false) instanceof Jukebox jukebox) || !jukebox.isPlaying()) {
            playbacks.remove(position);
            return;
        }
        if (!freshInsert) {
            return;
        }
        DiscItemInspector.Result result = inspector.inspect(jukebox.getRecord());
        switch (result.state()) {
            case NOT_OURS -> playbacks.remove(position);
            case WRONG_SLOT, INVALID -> {
                // Safety net: the insertion guards should already have refused it.
                jukebox.stopPlaying();
                playbacks.remove(position);
            }
            case VALID -> track(position, result.disc());
        }
    }

    /**
     * Called one tick after a jukebox emitted the {@code jukebox_play} game event. Minecraft emits it
     * when a song starts and then again every second while it plays, so a jukebox already tracked
     * with the same disc is left alone: tracking it again would push its end back forever.
     */
    public void songPlaying(Block block) {
        Playback current = playbacks.get(Position.of(block));
        if (current != null && block.getState(false) instanceof Jukebox jukebox && jukebox.isPlaying()) {
            DiscItemInspector.Result result = inspector.inspect(jukebox.getRecord());
            if (result.state() == DiscItemInspector.State.VALID && result.disc().id().equals(current.discId())) {
                return;
            }
        }
        check(block, true);
    }

    /** Runs twice a second: stops the jukeboxes whose disc has ended. */
    public void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Position, Playback>> iterator = playbacks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Position, Playback> entry = iterator.next();
            Position position = entry.getKey();
            stopForFarBedrockPlayers(position, entry.getValue());
            World world = Bukkit.getWorld(position.world());
            if (world == null) {
                iterator.remove();
                continue;
            }
            // Never load a chunk just to stop a jukebox: it is handled when the chunk loads again.
            if (!world.isChunkLoaded(position.x() >> 4, position.z() >> 4) || now < entry.getValue().endsAtMillis()) {
                continue;
            }
            stopIfPlaying(world.getBlockAt(position.x(), position.y(), position.z()), entry.getValue().discId());
            iterator.remove();
        }
    }

    /** Stops every jukebox playing this disc: called when the disc is overwritten or deleted. */
    public void stopDisc(String discId) {
        Iterator<Map.Entry<Position, Playback>> iterator = playbacks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Position, Playback> entry = iterator.next();
            if (!entry.getValue().discId().equals(discId)) {
                continue;
            }
            Position position = entry.getKey();
            World world = Bukkit.getWorld(position.world());
            if (world != null && world.isChunkLoaded(position.x() >> 4, position.z() >> 4)) {
                stopIfPlaying(world.getBlockAt(position.x(), position.y(), position.z()), discId);
            }
            // Not loaded: no longer tracked, so it is stopped when its chunk loads.
            iterator.remove();
        }
    }

    /**
     * A chunk was loaded (or the plugin just started). A jukebox found playing one of our discs
     * without being tracked was playing before a restart or before its disc changed: players
     * no longer hear it, so it is stopped and its disc can come out.
     */
    public void handleLoadedChunk(Chunk chunk) {
        if (!chunk.isLoaded()) {
            return;
        }
        for (BlockState state : chunk.getTileEntities(block -> block.getType() == Material.JUKEBOX, false)) {
            if (!(state instanceof Jukebox jukebox) || !jukebox.isPlaying()) {
                continue;
            }
            if (playbacks.containsKey(Position.of(state.getBlock()))) {
                continue;
            }
            if (inspector.inspect(jukebox.getRecord()).state() != DiscItemInspector.State.NOT_OURS) {
                jukebox.stopPlaying();
            }
        }
    }

    /** Seconds before the automatic stop, for the debug command. */
    public OptionalDouble secondsUntilStop(Block block) {
        Playback playback = playbacks.get(Position.of(block));
        if (playback == null) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(Math.max(0, playback.endsAtMillis() - System.currentTimeMillis()) / 1000.0);
    }

    private void track(Position position, Disc disc) {
        if (disc.durationSeconds() <= 0) {
            // Unknown length (debug discs only): leave it to Minecraft's long slot length.
            playbacks.remove(position);
            return;
        }
        long length = Math.round(disc.durationSeconds() * 1000);
        Set<UUID> listeners = disc.mode() == AudioMode.STEREO ? bedrockPlayersInRange(position) : new HashSet<>();
        playbacks.put(position, new Playback(disc.id(), disc.slot(),
                System.currentTimeMillis() + length + END_MARGIN_MILLIS, listeners));
    }

    /** Bedrock players close enough to have been sent the song when it started. */
    private Set<UUID> bedrockPlayersInRange(Position position) {
        Set<UUID> listeners = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (bedrockCheck.test(player.getUniqueId()) && inRange(player, position)) {
                listeners.add(player.getUniqueId());
            }
        }
        return listeners;
    }

    /** Stops the stereo song for the Bedrock players who left its range (or the server). */
    private void stopForFarBedrockPlayers(Position position, Playback playback) {
        Iterator<UUID> iterator = playback.bedrockListeners().iterator();
        while (iterator.hasNext()) {
            Player player = Bukkit.getPlayer(iterator.next());
            if (player == null) {
                iterator.remove();
            } else if (!inRange(player, position)) {
                player.stopSound(SoundStop.namedOnSource(JukeboxSlots.soundKey(playback.slot()), Sound.Source.RECORD));
                iterator.remove();
            }
        }
    }

    private static boolean inRange(Player player, Position position) {
        var location = player.getLocation();
        if (!location.getWorld().getUID().equals(position.world())) {
            return false;
        }
        double dx = location.getX() - (position.x() + 0.5);
        double dy = location.getY() - (position.y() + 0.5);
        double dz = location.getZ() - (position.z() + 0.5);
        return dx * dx + dy * dy + dz * dz <= HEARING_RANGE * HEARING_RANGE;
    }

    /** Compares the raw disc id: after a deletion the disc no longer exists, but its jukeboxes must still stop. */
    private void stopIfPlaying(Block block, String discId) {
        if (block.getState(false) instanceof Jukebox jukebox
                && jukebox.isPlaying()
                && items.discIdOf(jukebox.getRecord()).filter(discId::equals).isPresent()) {
            jukebox.stopPlaying();
        }
    }
}
