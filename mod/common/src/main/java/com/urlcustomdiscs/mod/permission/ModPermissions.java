package com.urlcustomdiscs.mod.permission;

import com.urlcustomdiscs.disc.AudioMode;
import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.mod.config.ModConfig;
import com.urlcustomdiscs.mod.command.CommandSources;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;

import java.util.UUID;
import java.util.function.Predicate;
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
        // Also needed to create a disc in this audio mode (with create.url or create.file): stereo files are bigger.
        CREATE_MONO("create.mono", PermissionLevel.ALL),
        CREATE_STEREO("create.stereo", PermissionLevel.ALL),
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

        /** CREATE_MONO or CREATE_STEREO. */
        public static Action create(AudioMode mode) {
            return mode == AudioMode.STEREO ? CREATE_STEREO : CREATE_MONO;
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
            // Same check as Minecraft's own command levels (Commands.LEVEL_*, removed in 26.4).
            return defaultLevel == PermissionLevel.ALL
                || permissions.hasPermission(new Permission.HasCommandLevel(defaultLevel));
        }
    }

    /** The loader's permission API; permission mods answer through it. */
    @FunctionalInterface
    public interface PermissionHook {
        /** Operator levels only (no permission API on this loader). */
        PermissionHook OPERATOR_LEVELS = (source, action) -> action.hasByDefault(source.permissions());

        boolean has(CommandSourceStack source, Action action);

        /**
         * What a command node requires, or null to use {@link #has}. Since Minecraft 26.4, command nodes only
         * accept Minecraft's or the loader's own permission predicates, not any lambda.
         */
        default Predicate<CommandSourceStack> commandRequirement(Action action) {
            return null;
        }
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

    /**
     * For Brigadier's requires(): the loader's own predicate when it has one (Fabric), our own otherwise.
     * Since Minecraft 26.4, commands only accept Minecraft's or the loader's predicates: ours are let through
     * by CommandBoxMixin.
     */
    @SuppressWarnings("unchecked")
    public Predicate<CommandSourceStack> commandRequirement(Action action) {
        Predicate<CommandSourceStack> requirement = hook.commandRequirement(action);
        if (requirement != null) {
            return requirement;
        }
        CommandSources.wrapParseContexts();
        // A Predicate<Object> on purpose: no cast to CommandSourceStack is added when Brigadier calls it.
        return (Predicate<CommandSourceStack>) (Predicate<?>) new CommandRequirement(action, source -> has(source, action));
    }

    /**
     * A permission check of this mod on a command node (see CommandBoxMixin). Since Minecraft 26.4, Brigadier also
     * tests requirements with a "suggestion context" instead of the command source (to send each player the
     * commands they can use): this accepts both.
     */
    public static final class CommandRequirement implements Predicate<Object> {

        private final Action action;
        private final Predicate<CommandSourceStack> check;

        CommandRequirement(Action action, Predicate<CommandSourceStack> check) {
            this.action = action;
            this.check = check;
        }

        @Override
        public boolean test(Object source) {
            return check(source);
        }

        private boolean check(Object source) {
            CommandSourceStack stack = CommandSources.of(source);
            if (stack != null) {
                return check.test(stack);
            }
            // Nobody behind it (a datapack function, for example): the operator level decides, as in Minecraft.
            PermissionSet permissions = CommandSources.permissionsOf(source);
            return permissions != null && action.hasByDefault(permissions);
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
