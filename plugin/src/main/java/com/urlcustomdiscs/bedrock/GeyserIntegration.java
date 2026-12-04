package com.urlcustomdiscs.bedrock;

import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.plugin.Plugin;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent;
import org.geysermc.geyser.api.event.bedrock.SessionLoadResourcePacksEvent;
import org.geysermc.geyser.api.pack.PackCodec;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.api.pack.option.ResourcePackOption;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Everything that talks to Geyser. Only created when Geyser runs on this server, so its classes are
 * never touched otherwise.
 *
 * <p>Bedrock clients only receive packs while they connect: each new connection gets the latest
 * pack, and players already connected are offered a quick reconnection when new discs arrive.
 */
public final class GeyserIntegration {

    private static final LegacyComponentSerializer TEXT = LegacyComponentSerializer.legacySection();

    private final Plugin plugin;
    private final Supplier<Optional<BedrockPackBuilder.Result>> latestPack;
    private final Supplier<Boolean> promptEnabled;
    private final Messages messages;
    private final Logger logger;
    /** Pack version each connected Bedrock player loaded, by XUID. */
    private final Map<String, Integer> loadedVersions = new ConcurrentHashMap<>();
    private volatile ResourcePack cachedPack;
    private volatile int cachedVersion = -1;

    public GeyserIntegration(Plugin plugin, Supplier<Optional<BedrockPackBuilder.Result>> latestPack,
                             Supplier<Boolean> promptEnabled, Messages messages, Logger logger) {
        this.plugin = plugin;
        this.latestPack = latestPack;
        this.promptEnabled = promptEnabled;
        this.messages = messages;
        this.logger = logger;
    }

    /**
     * Geyser's own "is this a Bedrock player?", which also works without Floodgate (Bedrock players then
     * join with a Java account and a normal UUID). Only call it when Geyser is on this server.
     */
    public static Predicate<UUID> bedrockPlayerCheck() {
        return uuid -> GeyserApi.api().isBedrockPlayer(uuid);
    }

    /** Run as each Bedrock player connects, before the packs (Geyser's texts are loaded by then). */
    private volatile Runnable onSession = () -> { };

    public void setOnSession(Runnable onSession) {
        this.onSession = onSession;
    }

    public void register() {
        var bus = GeyserApi.api().eventBus();
        EventRegistrar owner = EventRegistrar.of(plugin);
        bus.subscribe(owner, SessionLoadResourcePacksEvent.class, this::onLoadResourcePacks);
        bus.subscribe(owner, SessionDisconnectEvent.class, event -> loadedVersions.remove(event.connection().xuid()));
    }

    private void onLoadResourcePacks(SessionLoadResourcePacksEvent event) {
        onSession.run();
        Optional<BedrockPackBuilder.Result> latest = latestPack.get();
        if (latest.isEmpty()) {
            return;
        }
        try {
            // The overload with options; the single-argument one is removed in Geyser 2.13.
            event.register(pack(latest.get()), new ResourcePackOption<?>[0]);
            loadedVersions.put(event.connection().xuid(), latest.get().version());
            logger.info("Bedrock pack version {} sent for {}.", latest.get().version(), event.connection().bedrockUsername());
        } catch (RuntimeException e) {
            logger.error("Could not give the Bedrock disc pack to {}: {}", event.connection().bedrockUsername(), e.getMessage());
        }
    }

    /** Latest Bedrock pack version, -1 if none: for the debug command. */
    public int currentVersion() {
        return latestPack.get().map(BedrockPackBuilder.Result::version).orElse(-1);
    }

    /** Geyser reads a pack's size and hash when it is created: one object per version. */
    private synchronized ResourcePack pack(BedrockPackBuilder.Result result) {
        if (cachedPack == null || cachedVersion != result.version()) {
            cachedPack = ResourcePack.create(PackCodec.path(result.file()));
            cachedVersion = result.version();
        }
        return cachedPack;
    }

    /**
     * New discs: offers every Bedrock player with an older pack to reconnect and get the new one.
     * {@code force} (debug) asks everyone, whatever pack they have. Returns how many forms were sent.
     */
    public int offerReload(int newVersion, boolean force) {
        if (!force && !promptEnabled.get()) {
            return 0;
        }
        int sent = 0;
        List<?> connections = GeyserApi.api().onlineConnections();
        for (Object connection : connections) {
            if (!(connection instanceof GeyserConnection geyser)) {
                continue;
            }
            Integer loaded = loadedVersions.get(geyser.xuid());
            if (!force && loaded != null && loaded >= newVersion) {
                logger.info("Bedrock reload: {} already has pack version {}.", geyser.bedrockUsername(), loaded);
                continue;
            }
            if (sendReloadForm(geyser)) {
                sent++;
            }
        }
        logger.info("Bedrock reload: pack version {}, {} Bedrock connection(s), form sent to {}.",
                newVersion, connections.size(), sent);
        return sent;
    }

    /**
     * Sends the "reconnect now?" form. Cumulus (the form library) is bundled by Geyser AND by Floodgate:
     * naming its classes here could link them to Floodgate's copy while Geyser expects its own
     * (LinkageError). So the form is built by reflection, from the classes of Geyser's own class loader.
     */
    private boolean sendReloadForm(GeyserConnection geyser) {
        String address = geyser.joinAddress();
        int port = geyser.joinPort();
        try {
            ClassLoader geyserLoader = geyser.getClass().getClassLoader();
            Class<?> modalForm = Class.forName("org.geysermc.cumulus.form.ModalForm", true, geyserLoader);
            Class<?> modalBuilder = Class.forName("org.geysermc.cumulus.form.ModalForm$Builder", true, geyserLoader);
            Class<?> formBuilder = Class.forName("org.geysermc.cumulus.form.util.FormBuilder", true, geyserLoader);
            Class<?> modalResponse = Class.forName("org.geysermc.cumulus.response.ModalFormResponse", true, geyserLoader);
            Class<?> connectionType = Class.forName("org.geysermc.api.connection.Connection", true, geyserLoader);
            Method clickedFirst = modalResponse.getMethod("clickedFirst");

            Object builder = modalForm.getMethod("builder").invoke(null);
            formBuilder.getMethod("title", String.class).invoke(builder, text(MessageKey.BEDROCK_RELOAD_TITLE));
            modalBuilder.getMethod("content", String.class).invoke(builder, text(MessageKey.BEDROCK_RELOAD_CONTENT));
            modalBuilder.getMethod("button1", String.class).invoke(builder, text(MessageKey.BEDROCK_RELOAD_ACCEPT));
            modalBuilder.getMethod("button2", String.class).invoke(builder, text(MessageKey.BEDROCK_RELOAD_LATER));
            Consumer<Object> onAnswer = response -> {
                try {
                    if ((boolean) clickedFirst.invoke(response) && address != null && !address.isBlank()) {
                        // Reconnects to the same address: the client downloads the new pack on the way.
                        geyser.transfer(address, port);
                    }
                } catch (ReflectiveOperationException e) {
                    logger.error("Bedrock reload: could not read the answer of {}: {}", geyser.bedrockUsername(), e.toString());
                }
            };
            formBuilder.getMethod("validResultHandler", Consumer.class).invoke(builder, onAnswer);

            boolean accepted = (boolean) connectionType.getMethod("sendForm", formBuilder).invoke(geyser, builder);
            if (!accepted) {
                logger.warn("Bedrock reload: Geyser refused to send the form to {}.", geyser.bedrockUsername());
            }
            return accepted;
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            logger.error("Bedrock reload: could not send the form to {}: {}", geyser.bedrockUsername(), e.toString());
            return false;
        }
    }

    private String text(MessageKey key) {
        return TEXT.serialize(messages.get(key));
    }
}
