package com.urlcustomdiscs.mod.message.text;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Named tags available to one message: placeholders, and styling tags like a clickable link. */
public final class TagResolver {

    private static final TagResolver EMPTY = new TagResolver(Map.of());

    private final Map<String, Tag> tags;

    TagResolver(Map<String, Tag> tags) {
        this.tags = tags;
    }

    public static TagResolver empty() {
        return EMPTY;
    }

    /** All of them; for a name given twice, the last one wins. */
    public static TagResolver resolver(TagResolver... resolvers) {
        Map<String, Tag> all = new HashMap<>();
        for (TagResolver resolver : resolvers) {
            if (resolver != null) {
                all.putAll(resolver.tags);
            }
        }
        return new TagResolver(Map.copyOf(all));
    }

    Tag get(String name) {
        return tags.get(name.toLowerCase(Locale.ROOT));
    }

    static TagResolver single(String name, Tag tag) {
        return new TagResolver(Map.of(name.toLowerCase(Locale.ROOT), tag));
    }
}
