package io.github.salmankareem1.redelivery.parts;

/** Outcome of calculating one life limit. */
public enum LimitState {
    /** Life remains on this limit. */
    OK,
    /** No life left (remaining is zero or negative): the part must not stay in service. */
    EXPIRED,
    /** Values are missing or invalid, so remaining life can't be calculated. A human must look. */
    CANNOT_CALCULATE
}
