package com.urlcustomdiscs.permission;

import com.urlcustomdiscs.disc.AudioMode;

/** Every permission node, declared with its default in paper-plugin.yml. */
public final class Permissions {

    public static final String USE = "urlcustomdiscs.use";
    public static final String CREATE_URL = "urlcustomdiscs.create.url";
    public static final String CREATE_FILE = "urlcustomdiscs.create.file";
    /** Also needed to create a disc in this audio mode (with create.url or create.file): stereo files are bigger. */
    public static final String CREATE_MONO = "urlcustomdiscs.create.mono";
    public static final String CREATE_STEREO = "urlcustomdiscs.create.stereo";
    public static final String GIVE = "urlcustomdiscs.give";
    public static final String LIST = "urlcustomdiscs.list";
    public static final String INFO = "urlcustomdiscs.info";
    public static final String DELETE = "urlcustomdiscs.delete";
    public static final String RENAME = "urlcustomdiscs.rename";
    public static final String TOOLS = "urlcustomdiscs.tools";
    public static final String PREMIUM = "urlcustomdiscs.premium";
    public static final String RELOAD = "urlcustomdiscs.reload";
    public static final String OVERWRITE_OTHERS = "urlcustomdiscs.overwrite.others";
    public static final String DEBUG = "urlcustomdiscs.debug";

    private Permissions() {
    }

    /** create.mono or create.stereo. */
    public static String create(AudioMode mode) {
        return mode == AudioMode.STEREO ? CREATE_STEREO : CREATE_MONO;
    }
}
