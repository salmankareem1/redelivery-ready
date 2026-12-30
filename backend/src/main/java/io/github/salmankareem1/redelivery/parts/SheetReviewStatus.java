package io.github.salmankareem1.redelivery.parts;

/** Whether a person has accepted a status sheet. Only ACCEPTED sheets are used by the rules engine. */
public enum SheetReviewStatus {
    /** Read by AI and validated by code, but no person has accepted it yet. */
    AWAITING_REVIEW,
    ACCEPTED,
    REJECTED
}
