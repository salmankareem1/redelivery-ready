package io.github.salmankareem1.redelivery.documents.reading;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * "AI proposes, code decides": parses and checks every value the AI transcribed before anything is stored.
 * Nothing is guessed or corrected. A value that can't be trusted makes its line NEEDS_REVIEW; a document that
 * can't be a sheet at all (wrong engine, no date, no lines, unreadable output) fails as a whole.
 * Arithmetic (limit - used = remaining) is not checked here: the rules engine does that on accepted sheets.
 */
public class ExtractionValidator {

    /** Plain digits or comma-grouped thousands, optional minus and decimals: 15650, 15,650, 29127.75, -120. */
    private static final Pattern NUMBER = Pattern.compile("-?(\\d{1,3}(,\\d{3})+|\\d+)(\\.\\d+)?");

    // Column sizes from V2__llp_model.sql
    private static final int PART_NUMBER_MAX = 60;
    private static final int SERIAL_MAX = 60;
    private static final int DESCRIPTION_MAX = 200;
    private static final int MODULE_MAX = 40;
    private static final int THRUST_RATING_MAX = 20;
    private static final int LIMIT_INTEGER_DIGITS = 10;   // NUMERIC(12,2)
    private static final int TSN_INTEGER_DIGITS = 8;      // NUMERIC(10,2)

    private final ObjectMapper json = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final BigDecimal minConfidence;

    public ExtractionValidator(BigDecimal minConfidence) {
        this.minConfidence = minConfidence.setScale(2, RoundingMode.HALF_UP);
    }

    /** Whether the text is JSON at all (the extraction record can only keep JSON). */
    public boolean isJson(String rawOutput) {
        if (rawOutput == null) {
            return false;
        }
        try {
            json.readTree(rawOutput);
            return true;
        } catch (JsonProcessingException e) {
            return false;
        }
    }

    public ValidatedSheet validate(String rawOutput, String expectedAssetSerial) {
        ExtractedSheet sheet;
        try {
            sheet = json.readValue(rawOutput, ExtractedSheet.class);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return ValidatedSheet.unusable("The AI output could not be read as a status sheet");
        }
        if (sheet == null || sheet.header() == null) {
            return ValidatedSheet.unusable("The AI output has no sheet header");
        }
        ExtractedSheet.Header h = sheet.header();

        String serial = text(h.engineSerialNumber());
        if (serial == null) {
            return ValidatedSheet.unusable("No engine serial number was read from the document, so it can't be "
                    + "matched to " + expectedAssetSerial);
        }
        if (!serial.equalsIgnoreCase(expectedAssetSerial.strip())) {
            return ValidatedSheet.unusable("The document is for engine " + serial + ", not " + expectedAssetSerial
                    + " (wrong file, or the serial was misread)");
        }
        LocalDate asOf = date(h.asOfDate());
        if (asOf == null) {
            return ValidatedSheet.unusable("No valid status date was read from the document (read: '"
                    + nullToEmpty(h.asOfDate()) + "')");
        }
        if (sheet.lines() == null || sheet.lines().isEmpty()) {
            return ValidatedSheet.unusable("No LLP lines were read from the document");
        }

        // Header problems affect every line: the rules compare each part against the engine's figures.
        List<String> headerProblems = new ArrayList<>();
        BigDecimal tsn = number(h.engineTsn(), "engine TSN", TSN_INTEGER_DIGITS, headerProblems);
        BigDecimal csnValue = number(h.engineCsn(), "engine CSN", 10, headerProblems);
        Integer csn = null;
        if (csnValue != null) {
            if (csnValue.stripTrailingZeros().scale() > 0 || csnValue.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
                headerProblems.add("Sheet header: engine CSN '" + h.engineCsn() + "' is not a whole number of cycles");
            } else {
                csn = csnValue.intValueExact();
            }
        }
        String rating = text(h.thrustRating());
        if (rating != null && rating.length() > THRUST_RATING_MAX) {
            headerProblems.add("Sheet header: thrust rating '" + rating + "' is longer than " + THRUST_RATING_MAX
                    + " characters");
            rating = null;
        }
        if (sheet.readingNotes() != null) {
            sheet.readingNotes().stream().map(ExtractionValidator::text).filter(n -> n != null)
                    .forEach(n -> headerProblems.add("Reader's note on the document: " + n));
        }

        List<ValidatedSheet.Line> lines = new ArrayList<>();
        for (ExtractedSheet.Line line : sheet.lines()) {
            lines.add(line(line, headerProblems));
        }
        return new ValidatedSheet(null, asOf, tsn, csn, rating, markDuplicates(lines));
    }

    private ValidatedSheet.Line line(ExtractedSheet.Line in, List<String> headerProblems) {
        List<String> problems = new ArrayList<>(headerProblems);
        if (in == null) {
            problems.add("Empty line in the AI output");
            return new ValidatedSheet.Line(null, null, null, null, null, null, null, List.of(), problems);
        }
        String partNumber = sized(in.partNumber(), "part number", PART_NUMBER_MAX, problems);
        String serial = sized(in.serialNumber(), "serial number", SERIAL_MAX, problems);
        String description = sized(in.description(), "description", DESCRIPTION_MAX, problems);
        String module = sized(in.module(), "module", MODULE_MAX, problems);
        if (partNumber == null) {
            problems.add("No part number");
        }
        if (serial == null) {
            problems.add("No serial number");
        }
        Integer page = in.page() != null && in.page() >= 1 ? in.page() : null;
        Integer row = in.row() != null && in.row() >= 1 ? in.row() : null;
        if (page == null) {
            problems.add("Source page unknown");
        }

        BigDecimal confidence = null;
        if (in.confidence() == null || in.confidence().isNaN() || in.confidence() < 0 || in.confidence() > 1) {
            problems.add("No valid confidence from the reader");
        } else {
            confidence = BigDecimal.valueOf(in.confidence()).setScale(2, RoundingMode.DOWN);
            if (confidence.compareTo(minConfidence) < 0) {
                problems.add("Reader's confidence " + confidence.toPlainString() + " is below "
                        + minConfidence.toPlainString());
            }
        }
        String note = text(in.note());
        if (note != null) {
            problems.add("Reader's note: " + note);
        }

        List<ValidatedSheet.Limit> limits = new ArrayList<>();
        Set<LimitUnit> seen = EnumSet.noneOf(LimitUnit.class);
        if (in.limits() == null || in.limits().isEmpty()) {
            problems.add("No life limit read");
        } else {
            for (ExtractedSheet.Limit l : in.limits()) {
                ValidatedSheet.Limit limit = limit(l, problems);
                if (limit == null) {
                    continue;
                }
                if (!seen.add(limit.unit())) {
                    problems.add("Two " + limit.unit() + " limits; only the first is kept");
                    continue;
                }
                limits.add(limit);
            }
        }
        return new ValidatedSheet.Line(page, row, partNumber, serial, description, module, confidence, limits, problems);
    }

    /** Null when the limit can't be stored (problem recorded); the line is then NEEDS_REVIEW. */
    private ValidatedSheet.Limit limit(ExtractedSheet.Limit in, List<String> problems) {
        if (in == null) {
            problems.add("Empty limit in the AI output");
            return null;
        }
        String unitText = text(in.unit());
        LimitUnit unit;
        try {
            unit = unitText == null ? null : LimitUnit.valueOf(unitText.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            unit = null;
        }
        if (unit == null) {
            problems.add("Unknown limit unit '" + nullToEmpty(unitText) + "'");
            return null;
        }
        String label = unit.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        BigDecimal limit = number(in.limit(), label + " limit", LIMIT_INTEGER_DIGITS, problems);
        if (limit == null) {
            if (text(in.limit()) == null) {
                problems.add("No " + label + " limit value");
            }
            return null;
        }
        BigDecimal used = number(in.used(), label + " used", LIMIT_INTEGER_DIGITS, problems);
        if (used == null && text(in.used()) == null) {
            problems.add("No " + label + " used value");
        }
        BigDecimal remaining = number(in.remaining(), label + " remaining", LIMIT_INTEGER_DIGITS, problems);
        LocalDate start = null;
        String startText = text(in.startDate());
        if (startText != null) {
            if (unit != LimitUnit.CALENDAR_DAYS) {
                problems.add("A start date was read for a " + label + " limit; ignored");
            } else {
                start = date(startText);
                if (start == null) {
                    problems.add("Calendar limit start date '" + startText + "' is not a valid date");
                }
            }
        }
        return new ValidatedSheet.Limit(unit, limit, used, remaining, start);
    }

    /** The same part and serial twice on one sheet: both lines need a person. */
    private static List<ValidatedSheet.Line> markDuplicates(List<ValidatedSheet.Line> lines) {
        Map<String, Integer> counts = new HashMap<>();
        for (ValidatedSheet.Line l : lines) {
            if (l.partNumber() != null && l.serialNumber() != null) {
                counts.merge(key(l), 1, Integer::sum);
            }
        }
        List<ValidatedSheet.Line> out = new ArrayList<>();
        for (ValidatedSheet.Line l : lines) {
            if (l.partNumber() != null && l.serialNumber() != null && counts.get(key(l)) > 1) {
                List<String> problems = new ArrayList<>(l.problems());
                problems.add("Part " + l.partNumber() + " serial " + l.serialNumber() + " appears more than once");
                l = new ValidatedSheet.Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(),
                        l.module(), l.confidence(), l.limits(), problems);
            }
            out.add(l);
        }
        return out;
    }

    private static String key(ValidatedSheet.Line l) {
        return l.partNumber() + "\u0000" + l.serialNumber();
    }

    /** Null if blank. A value that isn't a plain number, or doesn't fit the column, is recorded as a problem. */
    private static BigDecimal number(String raw, String label, int maxIntegerDigits, List<String> problems) {
        String s = text(raw);
        if (s == null) {
            return null;
        }
        if (!NUMBER.matcher(s).matches()) {
            problems.add(capitalise(label) + " '" + s + "' is not a number");
            return null;
        }
        BigDecimal value = new BigDecimal(s.replace(",", ""));
        if (value.scale() > 2 || value.precision() - value.scale() > maxIntegerDigits) {
            problems.add(capitalise(label) + " '" + s + "' is too large or too precise to store");
            return null;
        }
        return value;
    }

    private static String sized(String raw, String label, int max, List<String> problems) {
        String s = text(raw);
        if (s != null && s.length() > max) {
            problems.add(capitalise(label) + " is longer than " + max + " characters");
            return null;
        }
        return s;
    }

    private static LocalDate date(String raw) {
        String s = text(raw);
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.strip();
        return s.isEmpty() ? null : s;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
