package com.urlcustomdiscs.mod.message.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * A component as legacy formatting codes, for Bedrock forms (Geyser's Cumulus takes legacy text). Colors outside the 16 named
 * ones take the nearest of them: Bedrock has no other text colors. Click and hover actions are dropped.
 */
public final class LegacyText {

    private static final ChatFormatting[] COLORS = {
        ChatFormatting.BLACK, ChatFormatting.DARK_BLUE, ChatFormatting.DARK_GREEN, ChatFormatting.DARK_AQUA,
        ChatFormatting.DARK_RED, ChatFormatting.DARK_PURPLE, ChatFormatting.GOLD, ChatFormatting.GRAY,
        ChatFormatting.DARK_GRAY, ChatFormatting.BLUE, ChatFormatting.GREEN, ChatFormatting.AQUA,
        ChatFormatting.RED, ChatFormatting.LIGHT_PURPLE, ChatFormatting.YELLOW, ChatFormatting.WHITE};

    private LegacyText() {
    }

    public static String serialize(Component component) {
        // Character by character, grouped by style. Works on every 26.x version
        // (Component.visit changed its parameters in 26.4).
        StringBuilder out = new StringBuilder();
        StringBuilder run = new StringBuilder();
        Style[] runStyle = {null};
        component.getVisualOrderText().accept((index, style, codePoint) -> {
            if (!style.equals(runStyle[0])) {
                flush(out, run, runStyle[0]);
                runStyle[0] = style;
            }
            run.appendCodePoint(codePoint);
            return true;
        });
        flush(out, run, runStyle[0]);
        return out.toString();
    }

    private static void flush(StringBuilder out, StringBuilder run, Style style) {
        if (run.isEmpty()) {
            return;
        }
        out.append(ChatFormatting.RESET);
        appendStyle(out, style);
        out.append(run);
        run.setLength(0);
    }

    private static void appendStyle(StringBuilder out, Style style) {
        TextColor color = style.getColor();
        if (color != null) {
            out.append(nearest(color.getValue()));
        }
        if (style.isBold()) {
            out.append(ChatFormatting.BOLD);
        }
        if (style.isItalic()) {
            out.append(ChatFormatting.ITALIC);
        }
        if (style.isUnderlined()) {
            out.append(ChatFormatting.UNDERLINE);
        }
        if (style.isStrikethrough()) {
            out.append(ChatFormatting.STRIKETHROUGH);
        }
        if (style.isObfuscated()) {
            out.append(ChatFormatting.OBFUSCATED);
        }
    }

    private static ChatFormatting nearest(int rgb) {
        ChatFormatting best = ChatFormatting.WHITE;
        long bestDistance = Long.MAX_VALUE;
        for (ChatFormatting format : COLORS) {
            int value = TextColor.fromLegacyFormat(format).getValue();
            long dr = ((rgb >> 16) & 0xFF) - ((value >> 16) & 0xFF);
            long dg = ((rgb >> 8) & 0xFF) - ((value >> 8) & 0xFF);
            long db = (rgb & 0xFF) - (value & 0xFF);
            long distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = format;
            }
        }
        return best;
    }
}
