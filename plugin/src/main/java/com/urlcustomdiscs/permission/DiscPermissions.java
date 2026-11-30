package com.urlcustomdiscs.permission;

import com.urlcustomdiscs.config.ConfigService;
import com.urlcustomdiscs.disc.Disc;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Who may change an existing disc.
 * <ul>
 *   <li>Overwriting = recreating an existing name: needs a create permission AND {@link Permissions#DELETE}.</li>
 *   <li>With {@code ownership.enabled}, changing a disc created by someone else also needs
 *       {@link Permissions#OVERWRITE_OTHERS}.</li>
 * </ul>
 */
public final class DiscPermissions {

    private final ConfigService config;

    public DiscPermissions(ConfigService config) {
        this.config = config;
    }

    public boolean canOverwrite(CommandSender sender, Disc existing) {
        boolean canCreate = sender.hasPermission(Permissions.CREATE_URL) || sender.hasPermission(Permissions.CREATE_FILE);
        return canCreate && sender.hasPermission(Permissions.DELETE) && ownsOrBypasses(sender, existing);
    }

    public boolean canDelete(CommandSender sender, Disc disc) {
        return sender.hasPermission(Permissions.DELETE) && ownsOrBypasses(sender, disc);
    }

    public boolean canRename(CommandSender sender, Disc disc) {
        return sender.hasPermission(Permissions.RENAME) && ownsOrBypasses(sender, disc);
    }

    /** Always true when the ownership option is off. Discs created from the console belong to nobody. */
    public boolean ownsOrBypasses(CommandSender sender, Disc disc) {
        if (!config.get().ownershipEnabled() || sender.hasPermission(Permissions.OVERWRITE_OTHERS)) {
            return true;
        }
        return sender instanceof Player player && player.getUniqueId().equals(disc.creator());
    }
}
