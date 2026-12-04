package com.urlcustomdiscs.bedrock;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscChangeListener;
import com.urlcustomdiscs.jukebox.SlotKeys;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Bedrock players see "Now playing: Custom disc": Geyser translates the jukebox text with its own copy of
 * Minecraft's English texts, which do not know our discs, so it shows the fallback. This adds every disc's name to
 * that copy (Geyser's public {@code MinecraftLocale.LOCALE_MAPPINGS}, English table: used for every language
 * missing a text). Geyser offers no API for it: reached by reflection, and if a Geyser version changes it, Bedrock
 * players simply see the old text again. Only built when Geyser runs on this server.
 */
public final class GeyserTranslations {

    private static final String LOCALE_CLASS = "org.geysermc.geyser.text.MinecraftLocale";

    private final Supplier<Collection<Disc>> discs;
    private final Logger logger;
    /** Keys added last time, removed when their disc goes. */
    private final Set<String> added = new HashSet<>();
    private boolean unavailable;

    public GeyserTranslations(Supplier<Collection<Disc>> discs, Logger logger) {
        this.discs = discs;
        this.logger = logger;
    }

    /** Called when a Bedrock player connects (Geyser's texts are loaded by then) and after every disc change. */
    public synchronized void refresh() {
        if (unavailable) {
            return;
        }
        Map<String, String> english = englishTexts();
        if (english == null) {
            return; // not loaded yet: next time
        }
        try {
            Set<String> keys = new HashSet<>();
            for (Disc disc : discs.get()) {
                String name = SlotKeys.bedrockSafe(disc.displayName());
                english.put(SlotKeys.descriptionKey(disc.slot()), name);
                english.put(SlotKeys.nameKey(disc.slot()), name);
                keys.add(SlotKeys.descriptionKey(disc.slot()));
                keys.add(SlotKeys.nameKey(disc.slot()));
            }
            added.removeAll(keys);
            added.forEach(english::remove);
            added.clear();
            added.addAll(keys);
        } catch (RuntimeException e) {
            giveUp(e);
        }
    }

    /** Refreshes after every disc change. */
    public DiscChangeListener listener() {
        return new DiscChangeListener() {
            @Override
            public void onDiscCreated(Disc disc) {
                refresh();
            }

            @Override
            public void onDiscRenamed(Disc disc, Disc overwritten) {
                refresh();
            }

            @Override
            public void onDiscDeleted(Disc disc) {
                refresh();
            }
        };
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> englishTexts() {
        try {
            Class<?> locale = Class.forName(LOCALE_CLASS, true, GeyserTranslations.class.getClassLoader());
            Field field = locale.getField("LOCALE_MAPPINGS");
            Map<String, Map<String, String>> mappings = (Map<String, Map<String, String>>) field.get(null);
            return mappings.get("en_us");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            giveUp(e);
            return null;
        }
    }

    private void giveUp(Throwable e) {
        unavailable = true;
        logger.info("Bedrock players will see \"{}\" in Now Playing: this Geyser version does not let "
                + "URLCustomDiscs add the disc names ({}).", SlotKeys.GENERIC_NAME, e.toString());
    }
}
