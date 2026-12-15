package com.urlcustomdiscs.mod.message.text;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reads MiniMessage text (the format of messages.yml) into Minecraft components. The mod does not bundle
 * Adventure: another mod (Geyser...) may ship a different version of it, and two versions of the same library
 * cannot live together. This covers what messages need:
 * <ul>
 *   <li>colors: {@code <red>}, {@code <#ff8800>}, {@code <color:gold>};</li>
 *   <li>decorations: {@code <bold>/<b>}, {@code <italic>/<i>/<em>}, {@code <underlined>/<u>},
 *       {@code <strikethrough>/<st>}, {@code <obfuscated>/<obf>}, and {@code <!bold>} to turn one off;</li>
 *   <li>{@code <click:open_url|run_command|suggest_command|copy_to_clipboard:value>},
 *       {@code <hover:show_text:'text'>}, {@code <newline>/<br>}, {@code <reset>};</li>
 *   <li>closing tags ({@code </red>}, or {@code </>} for the last one), {@code \<} for a literal "&lt;";</li>
 *   <li>the placeholders of each message ({@code <name>}, {@code <prefix>}...).</li>
 * </ul>
 * Anything else (gradients...) is shown as written, like MiniMessage does with unknown tags.
 */
public final class MiniText {

    private static final int MAX_DEPTH = 8;

    private static final Map<String, Boolean> DECORATIONS_ON = Map.ofEntries(
            Map.entry("bold", true), Map.entry("b", true),
            Map.entry("italic", true), Map.entry("i", true), Map.entry("em", true),
            Map.entry("underlined", true), Map.entry("u", true),
            Map.entry("strikethrough", true), Map.entry("st", true),
            Map.entry("obfuscated", true), Map.entry("obf", true));

    private MiniText() {
    }

    public static MutableComponent parse(String input, TagResolver tags) {
        return parse(input, tags, 0);
    }

    /** An open tag and the style inside it. */
    private record Open(String name, Style style) {
    }

    private static MutableComponent parse(String input, TagResolver tags, int depth) {
        MutableComponent root = Component.empty();
        Deque<Open> open = new ArrayDeque<>();
        StringBuilder text = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            char c = input.charAt(i);
            if (c == '\\' && i + 1 < input.length() && (input.charAt(i + 1) == '<' || input.charAt(i + 1) == '\\')) {
                text.append(input.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c != '<') {
                text.append(c);
                i++;
                continue;
            }
            int end = tagEnd(input, i);
            if (end < 0) {
                text.append(input, i, input.length());
                break;
            }
            String content = input.substring(i + 1, end);
            Style current = open.isEmpty() ? Style.EMPTY : open.peek().style();
            // Text before the tag keeps the style it was written in.
            flush(root, text, current);
            if (!apply(content, root, open, current, tags, depth)) {
                text.append('<').append(content).append('>');
            }
            i = end + 1;
        }
        flush(root, text, open.isEmpty() ? Style.EMPTY : open.peek().style());
        return root;
    }

    /** False when the tag is unknown (then shown as text). */
    private static boolean apply(String content, MutableComponent root, Deque<Open> open, Style current,
                                 TagResolver tags, int depth) {
        if (content.isEmpty()) {
            return false;
        }
        if (content.charAt(0) == '/') {
            close(open, content.substring(1).strip().toLowerCase(Locale.ROOT));
            return true;
        }
        List<String> parts = split(content);
        String name = parts.get(0).toLowerCase(Locale.ROOT);
        boolean negated = name.startsWith("!");
        String bare = negated ? name.substring(1) : name;

        // The message's own tags first: <name> may be a placeholder even if it looks like something else.
        Tag tag = tags.get(name);
        if (tag instanceof Tag.Insert insert) {
            root.append(Component.empty().withStyle(current).append(insert.component()));
            return true;
        }
        if (tag instanceof Tag.Parsed parsed) {
            if (depth < MAX_DEPTH) {
                root.append(Component.empty().withStyle(current).append(parse(parsed.text(), tags, depth + 1)));
            }
            return true;
        }
        if (tag instanceof Tag.Styling styling) {
            open.push(new Open(name, styling.style().apply(current)));
            return true;
        }

        if (name.equals("reset")) {
            open.clear();
            return true;
        }
        if (name.equals("newline") || name.equals("br")) {
            root.append(Component.literal("\n").withStyle(current));
            return true;
        }
        if (DECORATIONS_ON.containsKey(bare)) {
            boolean on = !negated && !(parts.size() > 1 && parts.get(1).equalsIgnoreCase("false"));
            open.push(new Open(bare, decorate(current, bare, on)));
            return true;
        }
        if ((name.equals("color") || name.equals("colour") || name.equals("c")) && parts.size() > 1) {
            Optional<TextColor> color = color(parts.get(1));
            if (color.isPresent()) {
                open.push(new Open(name, current.withColor(color.get())));
                return true;
            }
            return false;
        }
        if (name.equals("click") && parts.size() > 2) {
            ClickEvent event = click(parts.get(1).toLowerCase(Locale.ROOT), parts.get(2));
            if (event == null) {
                return false;
            }
            open.push(new Open(name, current.withClickEvent(event)));
            return true;
        }
        if (name.equals("hover") && parts.size() > 2 && parts.get(1).equalsIgnoreCase("show_text")) {
            Component hover = depth < MAX_DEPTH ? parse(parts.get(2), tags, depth + 1) : Component.literal(parts.get(2));
            open.push(new Open(name, current.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover))));
            return true;
        }
        Optional<TextColor> color = color(name);
        if (color.isPresent()) {
            open.push(new Open(name, current.withColor(color.get())));
            return true;
        }
        return false;
    }

    /** Closes the named tag and everything opened inside it; "</>" closes the last one. */
    private static void close(Deque<Open> open, String name) {
        if (name.isEmpty()) {
            open.poll();
            return;
        }
        String bare = name.startsWith("!") ? name.substring(1) : name;
        int index = 0;
        for (Iterator<Open> it = open.iterator(); it.hasNext(); index++) {
            String openName = it.next().name();
            if (openName.equals(bare) || openName.equals(name)) {
                for (int j = 0; j <= index; j++) {
                    open.pop();
                }
                return;
            }
        }
        // Closing a tag that is not open: ignored, as MiniMessage does.
    }

    private static Style decorate(Style style, String name, boolean on) {
        return switch (name) {
            case "bold", "b" -> style.withBold(on);
            case "italic", "i", "em" -> style.withItalic(on);
            case "underlined", "u" -> style.withUnderlined(on);
            case "strikethrough", "st" -> style.withStrikethrough(on);
            default -> style.withObfuscated(on);
        };
    }

    /** "red", "dark_gray", "grey", "#ff8800". */
    private static Optional<TextColor> color(String value) {
        String name = value.toLowerCase(Locale.ROOT).replace("grey", "gray");
        if (name.startsWith("#") && name.length() != 7) {
            return Optional.empty();
        }
        return TextColor.parseColor(name).result();
    }

    private static ClickEvent click(String action, String value) {
        try {
            return switch (action) {
                // Before 1.21.5: one ClickEvent class with an action. URI.create still rejects invalid URLs.
                case "open_url" -> new ClickEvent(ClickEvent.Action.OPEN_URL, URI.create(value).toString());
                case "run_command" -> new ClickEvent(ClickEvent.Action.RUN_COMMAND, value);
                case "suggest_command" -> new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, value);
                case "copy_to_clipboard" -> new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, value);
                default -> null;
            };
        } catch (IllegalArgumentException e) {
            return null; // not a valid URL
        }
    }

    private static void flush(MutableComponent root, StringBuilder text, Style style) {
        if (!text.isEmpty()) {
            root.append(Component.literal(text.toString()).withStyle(style));
            text.setLength(0);
        }
    }

    /** Index of the ">" closing the tag opened at {@code start}, outside quotes; -1 if none. */
    private static int tagEnd(String input, int start) {
        char quote = 0;
        for (int i = start + 1; i < input.length(); i++) {
            char c = input.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < input.length()) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '>') {
                return i;
            } else if (c == '<') {
                return -1;
            }
        }
        return -1;
    }

    /** "click:open_url:'https://a.b'" into its parts, quotes removed (a quoted part may contain ':'). */
    private static List<String> split(String content) {
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        char quote = 0;
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < content.length()) {
                    part.append(content.charAt(++i));
                } else if (c == quote) {
                    quote = 0;
                } else {
                    part.append(c);
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == ':' && !isUrlScheme(parts, content, i)) {
                parts.add(part.toString());
                part.setLength(0);
            } else {
                part.append(c);
            }
        }
        parts.add(part.toString());
        return parts;
    }

    /** An unquoted URL's "https:" is part of the value: {@code <click:open_url:https://a.b>}. */
    private static boolean isUrlScheme(List<String> parts, String content, int colon) {
        return parts.size() >= 2 && content.startsWith("//", colon + 1);
    }
}
