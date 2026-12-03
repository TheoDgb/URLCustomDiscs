package com.urlcustomdiscs.mod.neoforge;

import com.urlcustomdiscs.mod.UrlCustomDiscsMod;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import com.urlcustomdiscs.mod.platform.Platform;
import com.urlcustomdiscs.mod.network.DiscCatalogPayload;
import com.urlcustomdiscs.mod.network.ModNetwork;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class NeoForgePlatform implements Platform {

    @Override
    public String loaderName() {
        return "NeoForge";
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public String modVersion() {
        // Written in the jar's manifest by the build (Implementation-Version); absent in the development run.
        String version = UrlCustomDiscsMod.class.getPackage().getImplementationVersion();
        return version == null ? "dev" : version;
    }

    /** NeoForge's permission API: LuckPerms and other permission mods answer it, operator levels otherwise. */
    @Override
    public ModPermissions.PermissionHook permissionHook() {
        return NeoForgePermissions::has;
    }

    @Override
    public boolean isPhysicalClient() {
        return FMLEnvironment.getDist().isClient();
    }

    @Override
    public ModNetwork network() {
        return NETWORK;
    }

    private static final ModNetwork NETWORK = new ModNetwork() {
        @Override
        public void send(ServerPlayer player, CustomPacketPayload payload) {
            PacketDistributor.sendToPlayer(player, payload);
        }

        @Override
        public boolean hasMod(ServerPlayer player) {
            return player.connection.hasChannel(DiscCatalogPayload.TYPE);
        }
    };

    @Override
    public String geyserFolderName() {
        return "Geyser-NeoForge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }
}
