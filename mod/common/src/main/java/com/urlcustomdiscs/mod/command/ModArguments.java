package com.urlcustomdiscs.mod.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;

import java.lang.reflect.Method;
import java.util.function.Supplier;

/**
 * Command argument types. Since Minecraft 26.4, commands only accept Minecraft's own argument types
 * (net.minecraft.commands.arguments.StringArgument...), which don't exist before: they are found by reflection,
 * with Brigadier's types on older versions. The values are read the same way on every version
 * (StringArgumentType.getString...).
 */
final class ModArguments {

    private static final String PACKAGE = "net.minecraft.commands.arguments.";

    private ModArguments() {
    }

    static ArgumentType<String> word() {
        return find("StringArgument", "word", StringArgumentType::word);
    }

    static ArgumentType<String> string() {
        return find("StringArgument", "string", StringArgumentType::string);
    }

    static ArgumentType<String> greedyString() {
        return find("StringArgument", "greedyString", StringArgumentType::greedyString);
    }

    static ArgumentType<Integer> integer(int min) {
        return find("IntegerArgument", "integer", () -> IntegerArgumentType.integer(min), int.class, min);
    }

    static ArgumentType<Double> doubleArg(double min) {
        return find("DoubleArgument", "doubleArg", () -> DoubleArgumentType.doubleArg(min), double.class, min);
    }

    @SuppressWarnings("unchecked")
    private static <T> ArgumentType<T> find(String className, String method, Supplier<ArgumentType<T>> brigadier) {
        try {
            Method factory = Class.forName(PACKAGE + className).getMethod(method);
            return (ArgumentType<T>) factory.invoke(null);
        } catch (ClassNotFoundException e) {
            return brigadier.get();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not create the " + className + "." + method + " argument", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> ArgumentType<T> find(String className, String method, Supplier<ArgumentType<T>> brigadier,
                                            Class<?> parameterType, Object parameter) {
        try {
            Method factory = Class.forName(PACKAGE + className).getMethod(method, parameterType);
            return (ArgumentType<T>) factory.invoke(null, parameter);
        } catch (ClassNotFoundException e) {
            return brigadier.get();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not create the " + className + "." + method + " argument", e);
        }
    }
}
