package com.urlcustomdiscs.message;

/**
 * Every message path in messages.yml. Using an enum instead of raw strings
 * means a typo is a compile error, not a blank message in game.
 */
public enum MessageKey {
    PREFIX("prefix"),

    HELP_HEADER("help.header"),
    HELP_ENTRY("help.entry"),

    COMMAND_HELP_DESCRIPTION("command.help.description"),
    COMMAND_VERSION_DESCRIPTION("command.version.description"),
    COMMAND_VERSION_OUTPUT("command.version.output"),
    COMMAND_PREMIUM_DESCRIPTION("command.premium.description"),
    PREMIUM_LOADING("command.premium.loading"),
    PREMIUM_STATUS("command.premium.status"),
    PREMIUM_ACTIVE("command.premium.active"),
    PREMIUM_OFFER("command.premium.offer"),
    PREMIUM_CODE("command.premium.code"),
    PREMIUM_MOVED("command.premium.moved"),
    PREMIUM_LINKED("command.premium.linked"),
    PREMIUM_LINK_NONE("command.premium.link-none"),
    PREMIUM_LINK_EXPIRED("command.premium.link-expired"),
    PREMIUM_MOVE_NONE("command.premium.move-none"),
    PREMIUM_MOVE_SAME("command.premium.move-same"),
    PREMIUM_MOVE_UNKNOWN("command.premium.move-unknown"),
    PREMIUM_UNREACHABLE("command.premium.unreachable"),
    COMMAND_RELOAD_DESCRIPTION("command.reload.description"),
    COMMAND_RELOAD_SUCCESS("command.reload.success"),
    COMMAND_RELOAD_FAILURE("command.reload.failure"),

    CREATE_DESCRIPTION("command.create.description"),
    CREATE_STARTED("command.create.started"),
    CREATE_CREATED("command.create.created"),
    CREATE_REPLACED("command.create.replaced"),
    CREATE_GIVEN("command.create.given"),
    CREATE_PACK_READY("command.create.pack-ready"),
    CREATE_FILE_NOT_FOUND("command.create.file-not-found"),
    CREATE_UNSUPPORTED_FORMAT("command.create.unsupported-format"),
    CREATE_DOWNLOADING("command.create.downloading"),
    CREATE_INVALID_URL("command.create.invalid-url"),
    CREATE_TOOLS_INSTALLING("command.create.tools-installing"),
    CREATE_TOOL_MISSING("command.create.tool-missing"),
    CREATE_FAILED("command.create.failed"),
    CREATE_QUEUED("command.create.queued"),
    CREATE_API_DIRECT_LINK_ONLY("command.create.api-direct-link-only"),

    TOOLS_DESCRIPTION("command.tools.description"),
    TOOLS_CHECKING("command.tools.checking"),
    TOOLS_HEADER("command.tools.header"),
    TOOLS_UP_TO_DATE("command.tools.status.up-to-date"),
    TOOLS_UPDATE_AVAILABLE("command.tools.status.update-available"),
    TOOLS_UNKNOWN("command.tools.status.unknown"),
    TOOLS_MANUAL("command.tools.status.manual"),
    TOOLS_PROBLEM("command.tools.status.problem"),
    TOOLS_HINT_UPDATE("command.tools.hint-update"),
    TOOLS_UPDATING("command.tools.updating"),
    TOOLS_UPDATED("command.tools.updated"),
    TOOLS_NOTHING_TO_UPDATE("command.tools.nothing-to-update"),
    TOOLS_UPDATE_FAILED("command.tools.update-failed"),
    TOOLS_BUSY("command.tools.busy"),

    GIVE_DESCRIPTION("command.give.description"),
    GIVE_SUCCESS("command.give.success"),
    GIVE_RECEIVED("command.give.received"),

    LIST_DESCRIPTION("command.list.description"),
    LIST_EMPTY("command.list.empty"),
    LIST_HEADER("command.list.header"),
    LIST_ENTRY("command.list.entry"),
    LIST_HOVER("command.list.hover"),
    LIST_NEXT_PAGE("command.list.next-page"),

    INFO_DESCRIPTION("command.info.description"),
    INFO_DETAILS("command.info.details"),
    INFO_NOT_A_DISC("command.info.not-a-disc"),
    INFO_UNKNOWN_DISC("command.info.unknown-disc"),

    DELETE_DESCRIPTION("command.delete.description"),
    DELETE_SUCCESS("command.delete.success"),

    RENAME_DESCRIPTION("command.rename.description"),
    RENAME_SUCCESS("command.rename.success"),
    RENAME_OVERWRITTEN("command.rename.overwritten"),

    DEBUG_DESCRIPTION("command.debug.description"),
    DEBUG_CREATED("command.debug.created"),
    DEBUG_REPLACED("command.debug.replaced"),
    DEBUG_JUKEBOX_STATUS("command.debug.jukebox-status"),
    DEBUG_JUKEBOX_STOPPED("command.debug.jukebox-stopped"),
    DEBUG_NO_JUKEBOX("command.debug.no-jukebox"),
    DEBUG_BEDROCK_RELOAD("command.debug.bedrock-reload"),
    DEBUG_NO_GEYSER("command.debug.no-geyser"),

    DISC_NOT_FOUND("disc.not-found"),

    PACK_PROMPT("pack.prompt"),
    PACK_SIZE_WARNING("pack.size-warning"),
    PACK_SIZE_OVER("pack.size-over"),

    BEDROCK_RELOAD_TITLE("bedrock.reload.title"),
    BEDROCK_RELOAD_CONTENT("bedrock.reload.content"),
    BEDROCK_RELOAD_ACCEPT("bedrock.reload.accept"),
    BEDROCK_RELOAD_LATER("bedrock.reload.later"),

    JUKEBOX_INVALID_DISC("jukebox.invalid-disc"),
    JUKEBOX_DISC_UPDATED("jukebox.disc-updated"),
    ITEM_DELETED_NAME("item.deleted-name"),

    ERROR_PLAYER_ONLY("error.player-only"),
    ERROR_NO_PERMISSION("error.no-permission"),
    ERROR_NO_PERMISSION_MODE("error.no-permission-mode"),
    ERROR_NOT_OWNER("error.not-owner"),
    ERROR_INVALID_NAME("error.invalid-name"),
    ERROR_NO_FREE_SLOT("error.no-free-slot"),
    ERROR_STORAGE("error.storage"),

    API_UNREACHABLE("api.unreachable"),
    API_BUSY("api.busy"),
    API_DISC_LIMIT("api.disc-limit"),
    API_AUDIO_TOO_LARGE("api.audio-too-large"),
    API_AUDIO_TOO_LONG("api.audio-too-long"),
    API_PACK_TOO_LARGE("api.pack-too-large"),
    API_LINK_REFUSED("api.link-refused"),
    API_DOWNLOAD_FAILED("api.download-failed"),
    API_NOT_AUDIO_LINK("api.not-audio-link"),
    API_UNSUPPORTED_AUDIO("api.unsupported-audio"),
    API_OTHER("api.other"),

    // Mod only, client mode (the mod adds these messages to its messages.yml).
    CLIENT_UNSUPPORTED_FORMAT("client.unsupported-format"),
    CLIENT_NOT_AUDIO_LINK("client.not-audio-link"),
    CLIENT_TOO_LARGE("client.too-large"),
    CLIENT_MOD_REQUIRED("client.mod-required"),
    CLIENT_DOWNLOADING("client.downloading"),
    CLIENT_DOWNLOADED("client.downloaded");

    private final String path;

    MessageKey(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }
}
