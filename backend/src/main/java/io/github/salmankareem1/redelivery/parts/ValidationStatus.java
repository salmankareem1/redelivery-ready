package io.github.salmankareem1.redelivery.parts;

/** Whether Java validation has checked an LLP line. AI-read lines start as PENDING. */
public enum ValidationStatus {
    PENDING, VALID, NEEDS_REVIEW
}
