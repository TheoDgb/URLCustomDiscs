package com.urlcustomdiscs.mod.command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Finds the command source behind what Minecraft passes around. Before 26.4 it is always the command source.
 * Since 26.4, permission checks and suggestions may get other objects instead:
 * - a "suggestion context" (to send each player their commands, and for suggestions), whose entity() is the player;
 * - a "parse context" (commands are parsed before they run, and only then are permissions checked), which only
 *   knows the operator level. ParseContextMixin wraps the ones made for a command source or a player, so that
 *   the player can be found (Fabric API does the same for its own permission checks).
 */
public final class CommandSources {

    private static volatile boolean wrapParseContexts;

    private CommandSources() {
    }

    /** Called when this mod's own permission checks are used on commands (loaders without their own). */
    public static void wrapParseContexts() {
        wrapParseContexts = true;
    }

    /** The command source, or null when there is no player or command source behind it. */
    public static CommandSourceStack of(Object source) {
        if (source instanceof CommandSourceStack stack) {
            return stack;
        }
        if (source == null) {
            return null;
        }
        if (Proxy.isProxyClass(source.getClass()) && Proxy.getInvocationHandler(source) instanceof ParseContextHandler handler) {
            return handler.source();
        }
        try {
            Object entity = source.getClass().getMethod("entity").invoke(source);
            return entity instanceof ServerPlayer player ? player.createCommandSourceStack() : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** The operator levels of what Minecraft passed (it has permissions() since 26.4), or null. */
    public static PermissionSet permissionsOf(Object source) {
        if (source == null) {
            return null;
        }
        try {
            return source.getClass().getMethod("permissions").invoke(source) instanceof PermissionSet set ? set : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Called by ParseContextMixin: the same parse context, which also remembers who parses the command. */
    public static Object wrapParseContext(Object context, CommandSourceStack source) {
        if (!wrapParseContexts || context == null || source == null) {
            return context;
        }
        Class<?> parseContext;
        try {
            parseContext = Class.forName("net.minecraft.commands.ParseContext", false, context.getClass().getClassLoader());
        } catch (ClassNotFoundException e) {
            return context;
        }
        return Proxy.newProxyInstance(CommandSources.class.getClassLoader(), new Class<?>[]{parseContext},
                new ParseContextHandler(context, source));
    }

    /** Every call goes to Minecraft's own parse context. */
    private record ParseContextHandler(Object target, CommandSourceStack source) implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
