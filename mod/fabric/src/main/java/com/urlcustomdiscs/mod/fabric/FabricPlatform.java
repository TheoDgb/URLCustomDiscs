package com.urlcustomdiscs.mod.fabric;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.mod.platform.Platform;
import me.lucko.fabric.api.permissions.v0.Permissions;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import com.urlcustomdiscs.mod.network.ModNetwork;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.CommandSourceStack;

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
     * lucko's fabric-permissions-api (Fabric API has no permission API before 26.1.2): LuckPerms and other
     * permission mods answer it, operator levels otherwise. Same nodes as the plugin: urlcustomdiscs.create.url...
     */
    @Override
    public ModPermissions.PermissionHook permissionHook() {
        return new ModPermissions.PermissionHook() {
            @Override
            public boolean has(CommandSourceStack source, ModPermissions.Action action) {
                return Permissions.check(source, action.node(), action.defaultLevel());
            }

            @Override
            public Predicate<CommandSourceStack> commandRequirement(ModPermissions.Action action) {
                return Permissions.require(action.node(), action.defaultLevel());
            }
        };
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
