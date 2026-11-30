package com.urlcustomdiscs.disc;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Rules for display names and internal ids. */
public final class DiscNames {

    public static final int MAX_DISPLAY_NAME_LENGTH = 64;
    private static final int MAX_ID_LENGTH = 48;

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_ID_CHAR = Pattern.compile("[^a-z0-9]+");
    /** Every id the plugin generates matches: slugs, "_2" suffixes, "disc_xxxxxx". Safe in file and zip entry names. */
    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_]{1,64}");

    private DiscNames() {
    }

    /**
     * Cleans a name typed by a player: trims, collapses spaces, removes one pair of surrounding quotes.
     * Returns empty if the result is not a valid display name.
     */
    public static Optional<String> clean(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String name = raw.strip();
        if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
            name = name.substring(1, name.length() - 1).strip();
        }
        name = WHITESPACE.matcher(name).replaceAll(" ");
        if (name.isEmpty() || name.length() > MAX_DISPLAY_NAME_LENGTH || name.chars().anyMatch(Character::isISOControl)) {
            return Optional.empty();
        }
        return Optional.of(name);
    }

    /** True for an internal id that is safe to use in file names (checked by the API on what plugins send). */
    public static boolean isValidId(String id) {
        return id != null && VALID_ID.matcher(id).matches();
    }

    /** Key used to compare names: "No Surprises" and " no  surprises " are the same disc. */
    public static String comparisonKey(String displayName) {
        return WHITESPACE.matcher(displayName.strip()).replaceAll(" ").toLowerCase(Locale.ROOT);
    }

    /**
     * Base for an internal id: "No Surprises" → "no_surprises", "Café" → "cafe".
     * Empty when the name has no usable character (e.g. a Japanese title); the caller then generates a random id.
     */
    public static String slug(String displayName) {
        String ascii = DIACRITICS.matcher(Normalizer.normalize(displayName, Normalizer.Form.NFKD)).replaceAll("");
        String slug = NOT_ID_CHAR.matcher(ascii.toLowerCase(Locale.ROOT)).replaceAll("_");
        slug = trimUnderscores(slug);
        if (slug.length() > MAX_ID_LENGTH) {
            slug = trimUnderscores(slug.substring(0, MAX_ID_LENGTH));
        }
        return slug;
    }

    private static String trimUnderscores(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '_') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '_') {
            end--;
        }
        return value.substring(start, end);
    }
}
