package com.urlcustomdiscs.mod.message.text;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.function.UnaryOperator;

/** Tags for one message (same names as MiniMessage's, which the plugin uses). */
public final class Placeholder {

    private Placeholder() {
    }

    /** {@code <name>} becomes this text, as is (a disc name with "<" in it stays text). */
    public static TagResolver unparsed(String name, String value) {
        return TagResolver.single(name, new Tag.Insert(Component.literal(value == null ? "" : value)));
    }

    /** {@code <name>} becomes this MiniMessage text. */
    public static TagResolver parsed(String name, String miniMessage) {
        return TagResolver.single(name, new Tag.Parsed(miniMessage == null ? "" : miniMessage));
    }

    public static TagResolver component(String name, Component component) {
        return TagResolver.single(name, new Tag.Insert(component));
    }

    /** {@code <name>...</name>} gets this style (a click action, a hover text...). */
    public static TagResolver styling(String name, UnaryOperator<Style> style) {
        return TagResolver.single(name, new Tag.Styling(style));
    }
}
