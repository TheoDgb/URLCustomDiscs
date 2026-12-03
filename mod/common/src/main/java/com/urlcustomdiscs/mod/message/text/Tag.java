package com.urlcustomdiscs.mod.message.text;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.function.UnaryOperator;

/** What a named tag does in a message. */
sealed interface Tag {

    /** Inserts this component, in the style around it ({@code <name>}). */
    record Insert(Component component) implements Tag {
    }

    /** Inserts this MiniMessage text, read with the same tags ({@code <prefix>}). */
    record Parsed(String text) implements Tag {
    }

    /** Styles what it encloses ({@code <link>...</link>}). */
    record Styling(UnaryOperator<Style> style) implements Tag {
    }
}
