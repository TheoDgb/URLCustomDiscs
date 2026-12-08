package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.CompletableFuture;

/**
 * Tab suggestions. Since Minecraft 26.4, commands only accept Minecraft's own suggestion types, and the suggestions
 * are computed with a "suggestion context" instead of the command source: our suggestions are wrapped in
 * SuggestionProviders.serverOnly(...) by reflection there, and passed as they are on older versions.
 */
final class ModSuggestions {

    private static final String PACKAGE = "net.minecraft.commands.suggestions.";

    private ModSuggestions() {
    }

    /** What our suggestions compute: the source is null when it can't be found (then suggest only what's public). */
    @FunctionalInterface
    interface Suggester {
        CompletableFuture<Suggestions> suggest(CommandSourceStack source, SuggestionsBuilder builder);
    }

    static SuggestionProvider<CommandSourceStack> of(Suggester suggester) {
        SuggestionProvider<CommandSourceStack> plain = (context, builder) -> suggester.suggest(sourceOf(context), builder);
        try {
            Class<?> serverOnly = Class.forName(PACKAGE + "ServerOnlyCustomSuggestion");
            Method wrap = Class.forName(PACKAGE + "SuggestionProviders").getMethod("serverOnly", serverOnly);
            InvocationHandler handler = (proxy, method, args) -> {
                if (method.getName().equals("generate") && args != null && args.length == 3) {
                    // generate(MinecraftServer, CommandContext, SuggestionsBuilder)
                    return suggester.suggest(sourceOf((CommandContext<?>) args[1]), (SuggestionsBuilder) args[2]);
                }
                if (method.isDefault()) {
                    return InvocationHandler.invokeDefault(proxy, method, args);
                }
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "URLCustomDiscs suggestion";
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            };
            Object custom = Proxy.newProxyInstance(ModSuggestions.class.getClassLoader(), new Class<?>[]{serverOnly}, handler);
            @SuppressWarnings("unchecked")
            SuggestionProvider<CommandSourceStack> wrapped = (SuggestionProvider<CommandSourceStack>) wrap.invoke(null, custom);
            return wrapped;
        } catch (ClassNotFoundException e) {
            return plain;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not set up the command suggestions", e);
        }
    }

    /**
     * The command source: the context's source before 26.4; since, the player of the suggestion context
     * (its entity()), or null.
     */
    private static CommandSourceStack sourceOf(CommandContext<?> context) {
        Object source = context.getSource();
        if (source instanceof CommandSourceStack stack) {
            return stack;
        }
        try {
            Object entity = source.getClass().getMethod("entity").invoke(source);
            return entity instanceof ServerPlayer player ? player.createCommandSourceStack() : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
