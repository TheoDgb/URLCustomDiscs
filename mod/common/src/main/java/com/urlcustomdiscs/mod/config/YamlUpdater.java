package com.urlcustomdiscs.mod.config;

import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Brings a user's YAML file (config.yml, messages.yml) up to date with the mod version (plugin:
 * YamlFileUpdater). At each load:
 * <ul>
 *   <li>options a newer version introduced are added;</li>
 *   <li>options the admin never changed follow the new defaults (a reworded message, a new default address);</li>
 *   <li>options the admin changed are kept as they are;</li>
 *   <li>comments and order come from the file shipped in the jar.</li>
 * </ul>
 * "Never changed" is known from {@code .defaults/<name>}: a copy of the shipped file as it was last applied.
 * When something changes, the previous file is kept as {@code <name>.bak}.
 *
 * <p>SnakeYAML drops comments when it writes, so the new file is the shipped text with the admin's values
 * written back into it, line by line. This works for the layout of our own files: one {@code key: value} per
 * line, nested sections by indentation, and {@code |-} blocks for multi-line messages.
 */
public final class YamlUpdater {

    private static final String DEFAULTS_FOLDER = ".defaults";
    private static final Pattern KEY_LINE = Pattern.compile("^( *)([A-Za-z0-9_\\-]+):(?: +(.*))?$");

    /** What an update did. */
    public record Result(List<String> added, List<String> updated) {
        public boolean isEmpty() {
            return added.isEmpty() && updated.isEmpty();
        }
    }

    private YamlUpdater() {
    }

    /** {@link #update} that logs what it did, or why it could not. Never throws. */
    public static void updateAndLog(Path file, String name, Logger logger) {
        try {
            Result result = update(file, name);
            if (!result.added().isEmpty()) {
                logger.info("{}: added {} new option(s) {}.", name, result.added().size(), result.added());
            }
            if (!result.updated().isEmpty()) {
                logger.info("{}: {} option(s) you had not changed now have their new default {}.",
                        name, result.updated().size(), result.updated());
            }
            if (!result.isEmpty()) {
                logger.info("{}: previous file saved as {}.bak.", name, name);
            }
        } catch (IOException | RuntimeException e) {
            logger.warn("Could not update {}: {}. Missing options use their default values.", name, e.getMessage());
        }
    }

    /** Creates the file if needed, then adds new options and refreshes unchanged ones. */
    public static Result update(Path file, String name) throws IOException {
        Path snapshot = file.resolveSibling(DEFAULTS_FOLDER).resolve(name);
        String shippedText = YamlFiles.readDefaultText(name);
        if (!Files.exists(file)) {
            YamlFiles.createIfMissing(file, name);
            writeSnapshot(snapshot, shippedText);
            return new Result(List.of(), List.of());
        }
        String previousText = Files.isRegularFile(snapshot) ? Files.readString(snapshot, StandardCharsets.UTF_8) : null;
        if (shippedText.equals(previousText)) {
            return new Result(List.of(), List.of()); // same defaults as last time: nothing new to bring
        }

        Map<String, Object> shipped = YamlFiles.parse(shippedText);
        // Without a snapshot (first start of this mechanism), nothing is known to be unchanged: only add.
        Map<String, Object> previous = previousText == null ? null : YamlFiles.parse(previousText);
        Map<String, Object> current = YamlFiles.read(file);

        List<String> added = new ArrayList<>();
        List<String> updated = new ArrayList<>();
        Set<String> leaves = new LinkedHashSet<>();
        collectLeaves(shipped, "", leaves);
        for (String path : leaves) {
            Object value = scalar(YamlFiles.get(current, path));
            if (value == null) {
                added.add(path);
            } else if (previous != null) {
                Object before = scalar(YamlFiles.get(previous, path));
                if (before != null && Objects.equals(value, before) && !Objects.equals(value, YamlFiles.get(shipped, path))) {
                    updated.add(path);
                }
            }
        }
        if (added.isEmpty() && updated.isEmpty()) {
            writeSnapshot(snapshot, shippedText);
            return new Result(List.of(), List.of());
        }

        String merged = merge(shippedText, shipped, current, Set.copyOf(updated));
        Files.copy(file, file.resolveSibling(name + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(file, merged, StandardCharsets.UTF_8);
        writeSnapshot(snapshot, shippedText);
        return new Result(List.copyOf(added), List.copyOf(updated));
    }

    /** The shipped text, with the admin's value on each option they have (except those to update). */
    static String merge(String shippedText, Map<String, Object> shipped, Map<String, Object> current,
                        Set<String> useShipped) {
        List<String> lines = shippedText.lines().toList();
        List<String> out = new ArrayList<>(lines.size());
        Deque<Section> sections = new ArrayDeque<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                out.add(line);
                continue;
            }
            Matcher matcher = KEY_LINE.matcher(line);
            if (!matcher.matches()) {
                out.add(line);
                continue;
            }
            int indent = matcher.group(1).length();
            while (!sections.isEmpty() && sections.peek().indent() >= indent) {
                sections.pop();
            }
            String key = matcher.group(2);
            String rest = matcher.group(3) == null ? "" : matcher.group(3).strip();
            if (rest.isEmpty() || rest.startsWith("#")) {
                sections.push(new Section(indent, key));
                out.add(line);
                continue;
            }

            // A block (|- or >) runs over the following lines that are more indented.
            int end = i + 1;
            if (rest.startsWith("|") || rest.startsWith(">")) {
                while (end < lines.size() && (lines.get(end).isBlank() || indentOf(lines.get(end)) > indent)) {
                    end++;
                }
                while (end > i + 1 && lines.get(end - 1).isBlank()) {
                    end--;
                }
            }
            String path = path(sections, key);
            Object value = scalar(YamlFiles.get(current, path));
            // A value equal to the shipped one keeps the shipped line(s) as written.
            if (value != null && !useShipped.contains(path) && !Objects.equals(value, YamlFiles.get(shipped, path))) {
                out.add(" ".repeat(indent) + key + ": " + render(value, indent));
            } else {
                out.addAll(lines.subList(i, end));
            }
            i = end - 1;
        }
        return String.join("\n", out) + "\n";
    }

    private record Section(int indent, String key) {
    }

    private static String path(Deque<Section> sections, String key) {
        StringBuilder path = new StringBuilder();
        for (Iterator<Section> it = sections.descendingIterator(); it.hasNext(); ) {
            path.append(it.next().key()).append('.');
        }
        return path.append(key).toString();
    }

    private static int indentOf(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    /** Only single values are written back: a section or a list where a value is expected counts as missing. */
    private static Object scalar(Object value) {
        return value instanceof String || value instanceof Boolean || value instanceof Number ? value : null;
    }

    static String render(Object value, int indent) {
        if (!(value instanceof String text)) {
            return String.valueOf(value);
        }
        if (text.contains("\n")) {
            boolean finalNewline = text.endsWith("\n");
            String body = finalNewline ? text.substring(0, text.length() - 1) : text;
            StringBuilder block = new StringBuilder(finalNewline ? "|" : "|-");
            for (String line : body.split("\n", -1)) {
                block.append('\n');
                if (!line.isEmpty()) {
                    block.append(" ".repeat(indent + 2)).append(line);
                }
            }
            return block.toString();
        }
        StringBuilder quoted = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> quoted.append("\\\"");
                case '\\' -> quoted.append("\\\\");
                case '\t' -> quoted.append("\\t");
                case '\r' -> quoted.append("\\r");
                default -> {
                    if (c < 0x20) {
                        quoted.append(String.format("\\x%02x", (int) c));
                    } else {
                        quoted.append(c);
                    }
                }
            }
        }
        return quoted.append('"').toString();
    }

    @SuppressWarnings("unchecked")
    private static void collectLeaves(Map<String, Object> map, String prefix, Set<String> leaves) {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String path = prefix + entry.getKey();
            if (entry.getValue() instanceof Map<?, ?> child) {
                collectLeaves((Map<String, Object>) child, path + ".", leaves);
            } else {
                leaves.add(path);
            }
        }
    }

    private static void writeSnapshot(Path snapshot, String text) throws IOException {
        Files.createDirectories(snapshot.getParent());
        Files.writeString(snapshot, text, StandardCharsets.UTF_8);
    }
}
