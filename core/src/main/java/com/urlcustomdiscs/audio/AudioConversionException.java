package com.urlcustomdiscs.audio;

/** A conversion that failed, with a reason the player can be told about. */
public final class AudioConversionException extends Exception {

    public enum Reason {
        /** ffmpeg or ffprobe could not be started (not installed, wrong path). */
        TOOL_NOT_FOUND,
        /** The tool ran but failed, usually an unreadable or corrupted file. */
        FAILED,
        TIMEOUT
    }

    private final Reason reason;

    public AudioConversionException(Reason reason, String detail) {
        super(detail);
        this.reason = reason;
    }

    public AudioConversionException(Reason reason, String detail, Throwable cause) {
        super(detail, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
