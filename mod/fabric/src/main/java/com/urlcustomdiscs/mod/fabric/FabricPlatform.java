package com.urlcustomdiscs.mod.fabric;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.mod.platform.Platform;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import com.urlcustomdiscs.mod.network.ModNetwork;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.function.Predicate;

public final class FabricPlatform implements Platform {

    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance().getModContainer(UrlCustomDiscsMod.MOD_ID)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown");
    }

    @Override
    public String geyserFolderName() {
        return "Geyser-Fabric";
    }

    /**
     * Fabric API's permission API: LuckPerms and other permission mods answer it, operator levels otherwise.
     * Nodes are identifiers here: urlcustomdiscs:create.url (urlcustomdiscs.create.url in LuckPerms).
     */
    @Override
    public ModPermissions.PermissionHook permissionHook() {
        return new ModPermissions.PermissionHook() {
            @Override
            public boolean has(CommandSourceStack source, ModPermissions.Action action) {
                return ((PermissionContextOwner) (Object) source).checkPermission(node(action), action.defaultLevel());
            }

            /** Fabric's own predicate: the only kind Minecraft 26.4 accepts on a command besides its own. */
            @Override
            @SuppressWarnings("unchecked")
            public Predicate<CommandSourceStack> commandRequirement(ModPermissions.Action action) {
                Predicate<?> requirement = PermissionPredicates.<PermissionContextOwner>require(node(action), action.defaultLevel());
                return (Predicate<CommandSourceStack>) requirement;
            }
        };
    }

    private static Identifier node(ModPermissions.Action action) {
        return Identifier.fromNamespaceAndPath(ModPermissions.Action.NAMESPACE, action.path());
    }

    @Override
    public boolean isPhysicalClient() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
    }

    @Override
    public ModNetwork network() {
        return NETWORK;
    }

    private static final ModNetwork NETWORK = new ModNetwork() {
        @Override
        public void send(ServerPlayer player, CustomPacketPayload payload) {
            ServerPlayNetworking.send(player, payload);
        }

        @Override
        public boolean hasMod(ServerPlayer player) {
            return ServerPlayNetworking.canSend(player, DiscCatalogPayload.TYPE);
        }
    };

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }
}
