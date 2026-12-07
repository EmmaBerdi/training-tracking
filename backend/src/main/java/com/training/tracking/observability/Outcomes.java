package com.training.tracking.observability;

/**
 * The {@code outcome} label every domain metric shares, so a query reads the same on each: it
 * worked, it broke on our side, or a reason of the metric's own why the request was refused.
 */
public final class Outcomes {

    public static final String LABEL = "outcome";
    public static final String SUCCESS = "success";
    /** Not the caller's fault: an exception nothing turned into a response, a 5xx, a mail server failing. */
    public static final String ERROR = "error";

    private Outcomes() {
    }
}
