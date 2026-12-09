package com.urlcustomdiscs.mod.mixin;

import com.urlcustomdiscs.mod.command.CommandSources;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Since Minecraft 26.4, commands are parsed with a "parse context" that only knows the operator level, and that
 * is the only time permissions are checked. This remembers who parses the command, so that this mod's checks can
 * ask LuckPerms and the like (see CommandSources). ParseContext doesn't exist before 26.4: this then does nothing.
 */
@Pseudo
@Mixin(targets = "net.minecraft.commands.ParseContext")
public interface ParseContextMixin {

    @Inject(method = "of(Lnet/minecraft/commands/CommandSourceStack;)Lnet/minecraft/commands/ParseContext;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void urlcustomdiscs$ofSource(CommandSourceStack source, CallbackInfoReturnable<Object> cir) {
        cir.setReturnValue(CommandSources.wrapParseContext(cir.getReturnValue(), source));
    }

    @Inject(method = "of(Lnet/minecraft/server/level/ServerPlayer;)Lnet/minecraft/commands/ParseContext;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void urlcustomdiscs$ofPlayer(ServerPlayer player, CallbackInfoReturnable<Object> cir) {
        cir.setReturnValue(CommandSources.wrapParseContext(cir.getReturnValue(), player.createCommandSourceStack()));
    }
}
