package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.permission.ModPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.EnumMap;
import java.util.Map;

/**
 * The mod's permission nodes in NeoForge's permission API (urlcustomdiscs.create.url...), which LuckPerms and
 * other permission mods answer. Their default is the operator level of each action.
 */
final class NeoForgePermissions {

    private static final Map<ModPermissions.Action, PermissionNode<Boolean>> NODES = new EnumMap<>(ModPermissions.Action.class);

    static {
        for (ModPermissions.Action action : ModPermissions.Action.values()) {
            NODES.put(action, new PermissionNode<>(ModPermissions.Action.NAMESPACE, action.path(), PermissionTypes.BOOLEAN,
                    (player, uuid, context) -> player != null && action.hasByDefault(player.createCommandSourceStack().permissions())));
        }
    }

    private NeoForgePermissions() {
    }

    static void registerNodes(PermissionGatherEvent.Nodes event) {
        event.addNodes(NODES.values().toArray(PermissionNode<?>[]::new));
    }

    /** Players through the permission API; the console and command blocks keep their operator level. */
    static boolean has(CommandSourceStack source, ModPermissions.Action action) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return action.hasByDefault(source.permissions());
        }
        return PermissionAPI.getPermission(player, NODES.get(action));
    }
}
