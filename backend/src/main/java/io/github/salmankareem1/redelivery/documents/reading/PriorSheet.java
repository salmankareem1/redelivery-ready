package io.github.salmankareem1.redelivery.documents.reading;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * An earlier sheet for the same engine that a person has already accepted. The validator compares a new reading
 * with it to catch confident misreads the AI's own confidence would miss. It is a plausibility check only: it
 * never changes a value, and genuine differences are still left to the rules engine after acceptance.
 */
public record PriorSheet(LocalDate asOfDate, Integer engineCsn, List<Part> parts) {

    /** {@code cyclesUsed} is the CYCLES limit's used figure, or null if the part has none. */
    public record Part(String partNumber, String serialNumber, BigDecimal cyclesUsed) {
    }
}
