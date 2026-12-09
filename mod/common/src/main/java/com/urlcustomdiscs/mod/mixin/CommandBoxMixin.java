package com.urlcustomdiscs.mod.mixin;

import com.mojang.brigadier.tree.CommandNode;
import com.urlcustomdiscs.mod.permission.ModPermissions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/**
 * Since Minecraft 26.4, commands only accept Minecraft's own permission checks, which only know the operator
 * level, not the player. Fabric API adds its own for permission mods; NeoForge has none. This lets this mod's
 * checks through (ModPermissions.CommandRequirement, which ask LuckPerms and the like), and nothing else.
 * CommandBox doesn't exist before 26.4: this mixin then does nothing.
 */
@Pseudo
@Mixin(targets = "net.minecraft.commands.CommandBox")
public abstract class CommandBoxMixin {

    @Inject(method = "canNodeRun", at = @At("HEAD"), cancellable = true, require = 0)
    private static void urlcustomdiscs$canNodeRun(CommandNode<?> node, @Coerce Object source,
                                                  CallbackInfoReturnable<Boolean> cir) {
        if (node.getRequirement() instanceof ModPermissions.CommandRequirement requirement) {
            cir.setReturnValue(requirement.test(source));
        }
    }

    @Inject(method = "convertNodePermissionCheck", at = @At("HEAD"), cancellable = true, require = 0)
    private static void urlcustomdiscs$convertNodePermissionCheck(Predicate<?> predicate,
                                                                 CallbackInfoReturnable<Predicate<?>> cir) {
        if (predicate instanceof ModPermissions.CommandRequirement) {
            cir.setReturnValue(predicate);
        }
    }
}
