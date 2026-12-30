package io.github.salmankareem1.redelivery.documents.evaluation;

import java.util.Set;
import java.util.HashSet;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import io.github.salmankareem1.redelivery.documents.reading.ExtractionValidator;
import io.github.salmankareem1.redelivery.documents.reading.PriorSheet;
import io.github.salmankareem1.redelivery.documents.reading.ValidatedSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Scores one AI reading against a document's answer file. The reading goes through the real
 * {@link ExtractionValidator} first, so what is scored is what the app would actually store.
 *
 * <p>Every expected field is CORRECT, CAUGHT (wrong, but a person would see it: the line needs review or the whole
 * document failed) or SILENT (wrong and not flagged). Lines that were read but don't exist are scored too.
 */
public class ReadingScorer {

    public enum Outcome { CORRECT, CAUGHT, SILENT }

    /** One scored field. {@code row} is 0 for header fields. */
    public record Field(String document, String format, int row, String field, String expected, String actual,
                        Outcome outcome) {

        public boolean partOrSerial() {
            return field.equals("partNumber") || field.equals("serialNumber");
        }
    }

    /**
     * @param flaggedLines   lines stored as NEEDS_REVIEW
     * @param falseAlarms    lines flagged although everything on them was right and no review was expected
     * @param expectedReview rows the answer file says a careful reader should flag
     * @param missedReview   of those, rows that were not flagged (or not read at all)
     */
    public record DocumentScore(String document, String format, String documentProblem, List<Field> fields,
                                int linesRead, int flaggedLines, int falseAlarms,
                                List<Integer> expectedReview, List<Integer> missedReview) {

        public long count(Outcome outcome) {
            return fields.stream().filter(f -> f.outcome() == outcome).count();
        }
    }

    private final ExtractionValidator validator;

    public ReadingScorer(ExtractionValidator validator) {
        this.validator = validator;
    }

    public DocumentScore score(ExpectedSheet expected, String rawOutput) {
        return score(expected, rawOutput, List.of());
    }

    /** As the app validates: against the engine's sheets a person has already accepted. */
    public DocumentScore score(ExpectedSheet expected, String rawOutput, List<PriorSheet> acceptedSheets) {
        ValidatedSheet read = validator.validate(rawOutput, expected.header().engineSerialNumber(), acceptedSheets);
        String doc = expected.document();
        String format = expected.format();
        List<Field> fields = new ArrayList<>();

        if (!read.usable()) {
            // Nothing is stored and the document is shown as FAILED: every value is caught, none is correct
            for (Field f : allExpectedFields(expected)) {
                fields.add(new Field(doc, format, f.row(), f.field(), f.expected(), "(document failed)", Outcome.CAUGHT));
            }
            List<Integer> review = reviewRows(expected);
            return new DocumentScore(doc, format, read.documentProblem(), fields, 0, 0, 0, review, List.of());
        }

        boolean allLinesFlagged = !read.lines().isEmpty() && read.lines().stream().noneMatch(ValidatedSheet.Line::valid);
        ExpectedSheet.Header h = expected.header();
        // The engine serial matched, or the document would have failed
        fields.add(header(doc, format, "engineSerialNumber", h.engineSerialNumber(), h.engineSerialNumber(), allLinesFlagged));
        fields.add(header(doc, format, "asOfDate", LocalDate.parse(h.asOfDate()), read.asOfDate(), allLinesFlagged));
        fields.add(header(doc, format, "engineTsn", h.engineTsn(), read.engineTsn(), allLinesFlagged));
        fields.add(header(doc, format, "engineCsn", h.engineCsn(), read.engineCsn(), allLinesFlagged));
        fields.add(header(doc, format, "thrustRating", blankToNull(h.thrustRating()), read.thrustRating(), allLinesFlagged));

        Map<ExpectedSheet.Line, ValidatedSheet.Line> matches = match(expected.lines(), read.lines());
        Set<Integer> flaggedEvenIfPerfect = flaggedOnAPerfectReading(expected, acceptedSheets);
        int falseAlarms = 0;
        List<Integer> missedReview = new ArrayList<>();
        for (ExpectedSheet.Line e : expected.lines()) {
            ValidatedSheet.Line r = matches.get(e);
            if (r == null) {
                // A missing line can only be noticed if the reader's notes flagged every line
                Outcome o = allLinesFlagged ? Outcome.CAUGHT : Outcome.SILENT;
                for (Field f : lineFields(doc, format, e)) {
                    fields.add(new Field(doc, format, e.row(), f.field(), f.expected(), "(line not read)", o));
                }
                if (e.expectReview()) {
                    missedReview.add(e.row());
                }
                continue;
            }
            boolean flagged = !r.valid();
            List<Field> lineScores = scoreLine(doc, format, e, r, flagged);
            fields.addAll(lineScores);
            if (e.expectReview() && !flagged) {
                missedReview.add(e.row());
            }
            // A line even a perfect reading gets flagged on shows the sheet's own error to a person (planted D2,
            // D3): that is the point, not a false alarm.
            if (flagged && !e.expectReview() && !flaggedEvenIfPerfect.contains(e.row())
                    && lineScores.stream().allMatch(f -> f.outcome() == Outcome.CORRECT)) {
                falseAlarms++;
            }
        }
        for (ValidatedSheet.Line r : read.lines()) {
            if (!matches.containsValue(r)) {
                fields.add(new Field(doc, format, r.row() == null ? -1 : r.row(), "extraLine", "(no such line)",
                        r.partNumber() + " " + r.serialNumber(), r.valid() ? Outcome.SILENT : Outcome.CAUGHT));
            }
        }
        int flaggedLines = (int) read.lines().stream().filter(l -> !l.valid()).count();
        return new DocumentScore(doc, format, null, fields, read.lines().size(), flaggedLines, falseAlarms,
                reviewRows(expected), missedReview);
    }

    /** Pairs lines by exact part and serial number first, then by row number for the rest. */
    static Map<ExpectedSheet.Line, ValidatedSheet.Line> match(List<ExpectedSheet.Line> expected,
                                                              List<ValidatedSheet.Line> read) {
        Map<ExpectedSheet.Line, ValidatedSheet.Line> matches = new LinkedHashMap<>();
        List<ValidatedSheet.Line> left = new ArrayList<>(read);
        for (ExpectedSheet.Line e : expected) {
            left.stream().filter(r -> e.partNumber().equals(r.partNumber()) && e.serialNumber().equals(r.serialNumber()))
                    .findFirst().ifPresent(r -> {
                        matches.put(e, r);
                        left.remove(r);
                    });
        }
        for (ExpectedSheet.Line e : expected) {
            if (!matches.containsKey(e)) {
                left.stream().filter(r -> Objects.equals(r.row(), e.row())).findFirst().ifPresent(r -> {
                    matches.put(e, r);
                    left.remove(r);
                });
            }
        }
        return matches;
    }

    private List<Field> scoreLine(String doc, String format, ExpectedSheet.Line e, ValidatedSheet.Line r,
                                  boolean flagged) {
        List<Field> out = new ArrayList<>();
        out.add(field(doc, format, e.row(), "page", e.page(), r.page(), flagged));
        out.add(field(doc, format, e.row(), "row", e.row(), r.row(), flagged));
        out.add(field(doc, format, e.row(), "partNumber", e.partNumber(), r.partNumber(), flagged));
        out.add(field(doc, format, e.row(), "serialNumber", e.serialNumber(), r.serialNumber(), flagged));
        out.add(field(doc, format, e.row(), "description", blankToNull(e.description()), r.description(), flagged));
        out.add(field(doc, format, e.row(), "module", blankToNull(e.module()), r.module(), flagged));
        for (ExpectedSheet.Limit el : e.limits()) {
            String unit = el.unit();
            ValidatedSheet.Limit rl = r.limits().stream().filter(l -> l.unit().name().equals(unit)).findFirst().orElse(null);
            out.add(field(doc, format, e.row(), unit + ".limit", el.limit(), rl == null ? null : rl.limit(), flagged));
            out.add(field(doc, format, e.row(), unit + ".used", el.used(), rl == null ? null : rl.used(), flagged));
            out.add(field(doc, format, e.row(), unit + ".remaining", el.remainingStated(),
                    rl == null ? null : rl.remaining(), flagged));
            if (unit.equals("CALENDAR_DAYS")) {
                out.add(field(doc, format, e.row(), unit + ".startDate",
                        el.startDate() == null || el.startDate().isBlank() ? null : LocalDate.parse(el.startDate()),
                        rl == null ? null : rl.startDate(), flagged));
            }
        }
        for (ValidatedSheet.Limit rl : r.limits()) {
            if (e.limits().stream().noneMatch(el -> el.unit().equals(rl.unit().name()))) {
                out.add(new Field(doc, format, e.row(), rl.unit().name() + ".extraLimit", "(no such limit)",
                        String.valueOf(rl.limit()), flagged ? Outcome.CAUGHT : Outcome.SILENT));
            }
        }
        return out;
    }

    /** The fields a perfect reading would give, for scoring documents that failed or lines that weren't read. */
    private List<Field> allExpectedFields(ExpectedSheet expected) {
        String doc = expected.document();
        List<Field> out = new ArrayList<>();
        ExpectedSheet.Header h = expected.header();
        for (String[] f : new String[][] {{"engineSerialNumber", h.engineSerialNumber()}, {"asOfDate", h.asOfDate()},
                {"engineTsn", String.valueOf(h.engineTsn())}, {"engineCsn", String.valueOf(h.engineCsn())},
                {"thrustRating", String.valueOf(h.thrustRating())}}) {
            out.add(new Field(doc, expected.format(), 0, f[0], f[1], null, null));
        }
        for (ExpectedSheet.Line e : expected.lines()) {
            out.addAll(lineFields(doc, expected.format(), e));
        }
        return out;
    }

    private List<Field> lineFields(String doc, String format, ExpectedSheet.Line e) {
        List<Field> out = new ArrayList<>();
        out.add(new Field(doc, format, e.row(), "page", String.valueOf(e.page()), null, null));
        out.add(new Field(doc, format, e.row(), "row", String.valueOf(e.row()), null, null));
        out.add(new Field(doc, format, e.row(), "partNumber", e.partNumber(), null, null));
        out.add(new Field(doc, format, e.row(), "serialNumber", e.serialNumber(), null, null));
        out.add(new Field(doc, format, e.row(), "description", e.description(), null, null));
        out.add(new Field(doc, format, e.row(), "module", e.module(), null, null));
        for (ExpectedSheet.Limit l : e.limits()) {
            out.add(new Field(doc, format, e.row(), l.unit() + ".limit", text(l.limit()), null, null));
            out.add(new Field(doc, format, e.row(), l.unit() + ".used", text(l.used()), null, null));
            out.add(new Field(doc, format, e.row(), l.unit() + ".remaining", text(l.remainingStated()), null, null));
            if (l.unit().equals("CALENDAR_DAYS")) {
                out.add(new Field(doc, format, e.row(), l.unit() + ".startDate", l.startDate(), null, null));
            }
        }
        return out;
    }

    /** Rows the validator flags when every value was read exactly right. */
    private Set<Integer> flaggedOnAPerfectReading(ExpectedSheet expected, List<PriorSheet> acceptedSheets) {
        String perfect;
        try {
            perfect = new ObjectMapper().writeValueAsString(MisreadInjection.perfectReading(expected));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        ValidatedSheet v = validator.validate(perfect, expected.header().engineSerialNumber(), acceptedSheets);
        Set<Integer> rows = new HashSet<>();
        v.lines().stream().filter(l -> !l.valid()).forEach(l -> rows.add(l.row()));
        return rows;
    }

    private static List<Integer> reviewRows(ExpectedSheet expected) {
        return expected.lines().stream().filter(ExpectedSheet.Line::expectReview).map(ExpectedSheet.Line::row).toList();
    }

    private static Field header(String doc, String format, String name, Object expected, Object actual,
                                boolean allLinesFlagged) {
        return field(doc, format, 0, name, expected, actual, allLinesFlagged);
    }

    private static Field field(String doc, String format, int row, String name, Object expected, Object actual,
                               boolean flagged) {
        Outcome o = same(expected, actual) ? Outcome.CORRECT : flagged ? Outcome.CAUGHT : Outcome.SILENT;
        return new Field(doc, format, row, name, text(expected), text(actual), o);
    }

    /** Numbers are equal whatever their scale (15650 = 15650.00); everything else must match exactly. */
    static boolean same(Object expected, Object actual) {
        if (expected instanceof BigDecimal e && actual instanceof BigDecimal a) {
            return e.compareTo(a) == 0;
        }
        return Objects.equals(expected, actual);
    }

    private static String text(Object value) {
        if (value instanceof BigDecimal b) {
            return b.stripTrailingZeros().toPlainString();
        }
        return value == null ? null : value.toString();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
