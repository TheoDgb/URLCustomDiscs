package com.urlcustomdiscs.mod.permission;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.mod.config.ModConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Who may do what. Same nodes and defaults as the plugin's permissions: every player can create discs from links,
 * list them and see their details; the rest is for operators (level 2, like /give). A permission mod (LuckPerms...)
 * can change them for each player or group, through the loader's permission API (see {@link PermissionHook}).
 */
public final class ModPermissions {

    public enum Action {
        USE("use", PermissionLevel.ALL),
        CREATE_URL("create.url", PermissionLevel.ALL),
        LIST("list", PermissionLevel.ALL),
        INFO("info", PermissionLevel.ALL),
        CREATE_FILE("create.file", PermissionLevel.GAMEMASTERS),
        GIVE("give", PermissionLevel.GAMEMASTERS),
        RENAME("rename", PermissionLevel.GAMEMASTERS),
        DELETE("delete", PermissionLevel.GAMEMASTERS),
        PREMIUM("premium", PermissionLevel.GAMEMASTERS),
        TOOLS("tools", PermissionLevel.GAMEMASTERS),
        RELOAD("reload", PermissionLevel.GAMEMASTERS),
        OVERWRITE_OTHERS("overwrite.others", PermissionLevel.GAMEMASTERS),
        DEBUG("debug", PermissionLevel.GAMEMASTERS);

        /** Namespace of every node: urlcustomdiscs.create.url... */
        public static final String NAMESPACE = "urlcustomdiscs";

        private final String path;
        private final PermissionLevel defaultLevel;

        Action(String path, PermissionLevel defaultLevel) {
            this.path = path;
            this.defaultLevel = defaultLevel;
        }

        /** "create.url" (the node without the namespace). */
        public String path() {
            return path;
        }

        /** "urlcustomdiscs.create.url", as in the plugin. */
        public String node() {
            return NAMESPACE + "." + path;
        }

        /** Who has it when no permission mod decides: operators of this level or higher. */
        public PermissionLevel defaultLevel() {
            return defaultLevel;
        }

        /** The default, with Minecraft's own operator levels. */
        public boolean hasByDefault(PermissionSet permissions) {
            return switch (defaultLevel) {
                case ALL -> Commands.LEVEL_ALL.check(permissions);
                case MODERATORS -> Commands.LEVEL_MODERATORS.check(permissions);
                case GAMEMASTERS -> Commands.LEVEL_GAMEMASTERS.check(permissions);
                case ADMINS -> Commands.LEVEL_ADMINS.check(permissions);
                case OWNERS -> Commands.LEVEL_OWNERS.check(permissions);
            };
        }
    }

    /** The loader's permission API; permission mods answer through it. */
    @FunctionalInterface
    public interface PermissionHook {
        /** Operator levels only (no permission API on this loader). */
        PermissionHook OPERATOR_LEVELS = (source, action) -> action.hasByDefault(source.permissions());

        boolean has(CommandSourceStack source, Action action);
    }

    private final Supplier<ModConfig> config;
    private final PermissionHook hook;

    public ModPermissions(Supplier<ModConfig> config, PermissionHook hook) {
        this.config = config;
        this.hook = hook;
    }

    public boolean has(CommandSourceStack source, Action action) {
        try {
            return hook.has(source, action);
        } catch (RuntimeException e) {
            // The permission API is not ready (or a permission mod failed): Minecraft's levels still apply.
            return action.hasByDefault(source.permissions());
        }
    }

    /** Recreating an existing name: needs a create right AND the right to delete, as in the plugin. */
    public boolean canOverwrite(CommandSourceStack source, Disc existing) {
        boolean canCreate = has(source, Action.CREATE_URL) || has(source, Action.CREATE_FILE);
        return canCreate && has(source, Action.DELETE) && ownsOrBypasses(source, existing);
    }

    public boolean canDelete(CommandSourceStack source, Disc disc) {
        return has(source, Action.DELETE) && ownsOrBypasses(source, disc);
    }

    public boolean canRename(CommandSourceStack source, Disc disc) {
        return has(source, Action.RENAME) && ownsOrBypasses(source, disc);
    }

    /** Always true when the ownership option is off. Discs created from the console belong to nobody. */
    public boolean ownsOrBypasses(CommandSourceStack source, Disc disc) {
        if (!config.get().ownershipEnabled() || has(source, Action.OVERWRITE_OTHERS)) {
            return true;
        }
        UUID player = source.getPlayer() == null ? null : source.getPlayer().getUUID();
        return player != null && player.equals(disc.creator());
    }
}
