package com.urlcustomdiscs.mod.permission;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.mod.config.ModConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Who may do what, with Minecraft's operator levels and the same defaults as the plugin's permissions:
 * every player can create discs from links, list them and see their details; the rest is for operators
 * (level 2, like /give). Permission mods (LuckPerms...) are not supported yet.
 */
public final class ModPermissions {

    public enum Action {
        USE(Commands.LEVEL_ALL),
        CREATE_URL(Commands.LEVEL_ALL),
        LIST(Commands.LEVEL_ALL),
        INFO(Commands.LEVEL_ALL),
        CREATE_FILE(Commands.LEVEL_GAMEMASTERS),
        GIVE(Commands.LEVEL_GAMEMASTERS),
        RENAME(Commands.LEVEL_GAMEMASTERS),
        DELETE(Commands.LEVEL_GAMEMASTERS),
        PREMIUM(Commands.LEVEL_GAMEMASTERS),
        RELOAD(Commands.LEVEL_GAMEMASTERS),
        OVERWRITE_OTHERS(Commands.LEVEL_GAMEMASTERS),
        DEBUG(Commands.LEVEL_GAMEMASTERS);

        private final PermissionCheck check;

        Action(PermissionCheck check) {
            this.check = check;
        }
    }

    private final Supplier<ModConfig> config;

    public ModPermissions(Supplier<ModConfig> config) {
        this.config = config;
    }

    public boolean has(CommandSourceStack source, Action action) {
        return action.check.check(source.permissions());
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
