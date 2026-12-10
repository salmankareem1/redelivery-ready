package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.util.Objects;

/**
 * One LLP line on the CURRENT sheet and its partner on the LAST_ACCEPTED sheet.
 * Either side may be null: a part with no partner on the other sheet.
 */
public record LinePair(LlpRecord current, LlpRecord accepted) {

    public boolean onBothSheets() {
        return current != null && accepted != null;
    }

    /** Paired, and both sheets state a serial number, and the serials differ: a different physical part. */
    public boolean serialChanged() {
        return onBothSheets()
                && current.getSerialNumber() != null
                && accepted.getSerialNumber() != null
                && !Objects.equals(current.getSerialNumber(), accepted.getSerialNumber());
    }

    /** Paired and the serials agree, so it is the same physical part on both sheets. */
    public boolean samePart() {
        return onBothSheets()
                && current.getSerialNumber() != null
                && current.getSerialNumber().equals(accepted.getSerialNumber());
    }
}
