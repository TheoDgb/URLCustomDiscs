package com.urlcustomdiscs.disc;

import java.util.Locale;

/** How the audio is converted: mono is positional (heard around the jukebox), stereo is not. */
public enum AudioMode {
    MONO,
    STEREO;

    /** Lowercase name used in commands and messages: "mono", "stereo". */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
