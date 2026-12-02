package com.urlcustomdiscs.disc;

/** A disc operation that was refused for a reason the player should see. */
public final class DiscException extends Exception {

    public enum Reason {
        INVALID_NAME,
        NO_FREE_SLOT
    }

    private final Reason reason;

    public DiscException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
