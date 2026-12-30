package io.github.salmankareem1.redelivery.documents.reading;

import io.github.salmankareem1.redelivery.parts.LimitUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The AI's output after Java has checked it. Either the whole document is unusable ({@code documentProblem}),
 * or it becomes a sheet whose lines are each VALID (no problems) or NEEDS_REVIEW (problems listed).
 * Values are as stated on the document; nothing is corrected.
 */
public record ValidatedSheet(String documentProblem, LocalDate asOfDate, BigDecimal engineTsn, Integer engineCsn,
                             String thrustRating, List<Line> lines) {

    static ValidatedSheet unusable(String problem) {
        return new ValidatedSheet(problem, null, null, null, null, List.of());
    }

    public boolean usable() {
        return documentProblem == null;
    }

    public record Line(Integer page, Integer row, String partNumber, String serialNumber, String description,
                       String module, BigDecimal confidence, List<Limit> limits, List<String> problems) {

        public boolean valid() {
            return problems.isEmpty();
        }

        public String problemNote() {
            return String.join("; ", problems);
        }
    }

    public record Limit(LimitUnit unit, BigDecimal limit, BigDecimal used, BigDecimal remaining, LocalDate startDate) {
    }
}
