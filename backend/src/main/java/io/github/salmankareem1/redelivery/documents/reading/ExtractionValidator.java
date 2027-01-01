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
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * "AI proposes, code decides": parses and checks every value the AI transcribed before anything is stored.
 * Nothing is guessed or corrected. A value that can't be trusted makes its line NEEDS_REVIEW; a document that
 * can't be a sheet at all (wrong engine, no date, no lines, unreadable output) fails as a whole.
 *
 * <p>The AI's own confidence is not enough on its own: a confident misread looks exactly like a correct reading.
 * So the validator also runs independent checks, each of which only flags a line for a person and never changes
 * a value:
 * <ul>
 *   <li>within the sheet: limit - used = remaining (calendar days within 1), and whole numbers for cycles,
 *       landings and days;</li>
 *   <li>against the latest earlier sheet a person accepted ({@link PriorSheet}): serial or part numbers that
 *       differ only by look-alike characters (O/0, I/1, S/5, B/8...), a serial that belongs to another part
 *       (a row read out of line), parts that weren't read, cycles that went down, a part gaining more cycles
 *       than its engine, and an engine CSN that went down.</li>
 * </ul>
 * A flag here means "check the reading against the document". If the document itself is wrong, the person
 * accepts the values as printed and the rules engine raises the finding.
 */
public class ExtractionValidator {

    /**
     * Plain digits, or thousands grouped by commas or by spaces (ordinary, no-break or thin), optional minus and
     * decimals: 15650, 15,650, 15 650, 29127.75, -120. Never a mix of separators.
     */
    private static final Pattern NUMBER = Pattern.compile(
            "-?(\\d{1,3}(,\\d{3})+|\\d{1,3}([ \\u00A0\\u2009\\u202F])\\d{3}(\\3\\d{3})*|\\d+)(\\.\\d+)?");
    private static final Pattern THOUSANDS_SEPARATOR = Pattern.compile("[, \\u00A0\\u2009\\u202F]");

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

    public ValidatedSheet validate(String rawOutput, String expectedAssetSerial) {
        return validate(rawOutput, expectedAssetSerial, List.of());
    }

    /** @param acceptedSheets earlier sheets for this engine that a person accepted; the latest one dated before
     *                       this sheet is used for the cross-sheet checks. */
    public ValidatedSheet validate(String rawOutput, String expectedAssetSerial, List<PriorSheet> acceptedSheets) {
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

        PriorSheet prior = acceptedSheets.stream()
                .filter(p -> p.asOfDate() != null && p.asOfDate().isBefore(asOf))
                .max(Comparator.comparing(PriorSheet::asOfDate))
                .orElse(null);
        if (prior != null) {
            headerProblems.addAll(sheetProblemsAgainst(prior, csn, sheet.lines()));
        }

        List<ValidatedSheet.Line> lines = new ArrayList<>();
        for (ExtractedSheet.Line line : sheet.lines()) {
            ValidatedSheet.Line checked = line(line, headerProblems);
            if (prior != null) {
                checked = withProblems(checked, lineProblemsAgainst(prior, csn, checked));
            }
            lines.add(checked);
        }
        if (prior != null) {
            lines = markRowMixUpPartners(prior, lines);
            lines = markEngineCsnNoPartAgreesWith(prior, csn, lines);
        }
        lines = markOddCharacters(lines, "Serial", ValidatedSheet.Line::serialNumber);
        lines = markOddCharacters(lines, "Part number", ValidatedSheet.Line::partNumber);
        return new ValidatedSheet(null, asOf, tsn, csn, rating, markDuplicates(lines));
    }

    // ---------------------------------------------------------------- checks against the accepted sheet

    /** Problems that concern the whole sheet: added to every line, like header problems. */
    private static List<String> sheetProblemsAgainst(PriorSheet prior, Integer csn, List<ExtractedSheet.Line> read) {
        List<String> problems = new ArrayList<>();
        String since = " on the accepted sheet of " + prior.asOfDate();
        if (csn != null && prior.engineCsn() != null && csn < prior.engineCsn()) {
            problems.add("Engine CSN " + csn + " is lower than " + prior.engineCsn() + since
                    + ": check the reading");
        }
        List<String> readPartNumbers = read.stream().filter(l -> l != null).map(l -> text(l.partNumber()))
                .filter(pn -> pn != null).toList();
        for (PriorSheet.Part part : prior.parts()) {
            boolean found = readPartNumbers.stream().anyMatch(pn ->
                    pn.equalsIgnoreCase(part.partNumber()) || lookAlike(pn, part.partNumber()));
            if (!found) {
                problems.add("Part " + part.partNumber() + " (serial " + part.serialNumber() + ")" + since
                        + " was not read from this document: check for a missed line");
            }
        }
        return problems;
    }

    private static List<String> lineProblemsAgainst(PriorSheet prior, Integer csn, ValidatedSheet.Line line) {
        List<String> problems = new ArrayList<>();
        if (line.partNumber() == null) {
            return problems;
        }
        String since = " on the accepted sheet of " + prior.asOfDate();
        List<PriorSheet.Part> samePart = prior.parts().stream()
                .filter(p -> p.partNumber().equalsIgnoreCase(line.partNumber())).toList();
        if (samePart.isEmpty()) {
            prior.parts().stream().filter(p -> lookAlike(line.partNumber(), p.partNumber())).findFirst()
                    .ifPresent(p -> problems.add("Part number " + line.partNumber() + " differs from "
                            + p.partNumber() + since + " only by look-alike characters ("
                            + differences(line.partNumber(), p.partNumber()) + "): likely misread"));
            return problems;
        }
        if (line.serialNumber() == null) {
            return problems;
        }
        PriorSheet.Part same = samePart.stream()
                .filter(p -> p.serialNumber().equalsIgnoreCase(line.serialNumber())).findFirst().orElse(null);
        if (same == null) {
            // A different serial is a genuine part change (the rules flag it), unless it's only look-alikes,
            // or the serial belongs to another part on the accepted sheet (a row read out of line).
            samePart.stream().filter(p -> lookAlike(line.serialNumber(), p.serialNumber())).findFirst()
                    .ifPresent(p -> problems.add("Serial " + line.serialNumber() + " differs from "
                            + p.serialNumber() + since + " only by look-alike characters ("
                            + differences(line.serialNumber(), p.serialNumber()) + "): likely misread"));
            prior.parts().stream()
                    .filter(p -> !p.partNumber().equalsIgnoreCase(line.partNumber())
                            && p.serialNumber().equalsIgnoreCase(line.serialNumber()))
                    .findFirst()
                    .ifPresent(p -> problems.add("Serial " + line.serialNumber() + " belongs to part "
                            + p.partNumber() + since + ": check that this row was read in line"));
            return problems;
        }
        BigDecimal used = line.limits().stream().filter(l -> l.unit() == LimitUnit.CYCLES)
                .map(ValidatedSheet.Limit::used).filter(u -> u != null).findFirst().orElse(null);
        if (used == null || same.cyclesUsed() == null) {
            return problems;
        }
        if (used.compareTo(same.cyclesUsed()) < 0) {
            problems.add("Cycles used " + plain(used) + " is lower than " + plain(same.cyclesUsed()) + since
                    + ": check the reading");
        } else if (csn != null && prior.engineCsn() != null && csn >= prior.engineCsn()) {
            // A part that stayed fitted gains exactly the engine's cycles (Q17). Any other gain is either a
            // misread (often of the engine CSN) or a real difference the cycle gain rule assesses after acceptance.
            BigDecimal partGain = used.subtract(same.cyclesUsed());
            int engineGain = csn - prior.engineCsn();
            if (partGain.compareTo(BigDecimal.valueOf(engineGain)) != 0) {
                problems.add("The part gained " + plain(partGain) + " cycles but the engine " + engineGain
                        + " since the accepted sheet of " + prior.asOfDate() + ": check the reading; if it is "
                        + "right, the cycle gain rule will assess it");
            }
        }
        return problems;
    }

    /**
     * When a line carries a serial that belongs to part X on the accepted sheet, X's own line was probably read
     * out of line too (two serials swapped): flag it as well, even if its serial looks like a genuine change.
     */
    private static List<ValidatedSheet.Line> markRowMixUpPartners(PriorSheet prior, List<ValidatedSheet.Line> lines) {
        // part number X (upper case) -> where X's accepted serial was read instead
        Map<String, String> movedTo = new HashMap<>();
        for (ValidatedSheet.Line l : lines) {
            if (l.partNumber() == null || l.serialNumber() == null) {
                continue;
            }
            prior.parts().stream()
                    .filter(p -> !p.partNumber().equalsIgnoreCase(l.partNumber())
                            && p.serialNumber().equalsIgnoreCase(l.serialNumber()))
                    .findFirst()
                    .ifPresent(p -> movedTo.put(p.partNumber().toUpperCase(Locale.ROOT),
                            p.serialNumber() + ", was read on row " + l.row()));
        }
        List<ValidatedSheet.Line> out = new ArrayList<>();
        for (ValidatedSheet.Line l : lines) {
            String moved = l.partNumber() == null ? null : movedTo.get(l.partNumber().toUpperCase(Locale.ROOT));
            boolean alreadyFlagged = l.problems().stream().anyMatch(p -> p.endsWith("was read in line"));
            out.add(moved == null || alreadyFlagged ? l : withProblems(l, List.of("This part's serial on the "
                    + "accepted sheet, " + moved + ": check that this row was read in line")));
        }
        return out;
    }

    /**
     * If no part that stayed fitted gained the engine's cycles, the engine CSN itself is the likely misread: flag
     * every line, so the header value is checked too. Needs at least two comparable parts.
     */
    private static List<ValidatedSheet.Line> markEngineCsnNoPartAgreesWith(PriorSheet prior, Integer csn,
                                                                         List<ValidatedSheet.Line> lines) {
        if (csn == null || prior.engineCsn() == null) {
            return lines;
        }
        int engineGain = csn - prior.engineCsn();
        int comparable = 0;
        for (ValidatedSheet.Line l : lines) {
            BigDecimal used = cyclesUsed(l);
            PriorSheet.Part same = prior.parts().stream()
                    .filter(p -> l.partNumber() != null && l.serialNumber() != null
                            && p.partNumber().equalsIgnoreCase(l.partNumber())
                            && p.serialNumber().equalsIgnoreCase(l.serialNumber()))
                    .findFirst().orElse(null);
            if (used == null || same == null || same.cyclesUsed() == null) {
                continue;
            }
            comparable++;
            if (used.subtract(same.cyclesUsed()).compareTo(BigDecimal.valueOf(engineGain)) == 0) {
                return lines;   // at least one part agrees with the engine
            }
        }
        if (comparable < 2) {
            return lines;
        }
        String problem = "Engine CSN " + csn + ": none of the " + comparable + " parts that stayed fitted gained the "
                + "engine's " + engineGain + " cycles since the accepted sheet of " + prior.asOfDate()
                + ": check the engine CSN reading";
        return lines.stream().map(l -> withProblems(l, List.of(problem))).toList();
    }

    private static BigDecimal cyclesUsed(ValidatedSheet.Line l) {
        return l.limits().stream().filter(x -> x.unit() == LimitUnit.CYCLES).map(ValidatedSheet.Limit::used)
                .filter(u -> u != null).findFirst().orElse(null);
    }

    /**
     * Within one sheet: a look-alike letter where every other value of the same layout has a digit at that position
     * (or a look-alike digit where they all have a letter), e.g. DEM0-LPT-D1 among DEMO-... part numbers. Needs at
     * least two other values to compare with; works without any accepted sheet.
     *
     * <p>Only meaningful when the other values share a pattern of letters and digits. Serials with no common
     * pattern (L8B16N, GNZ305, ...) differ at most positions anyway, so they are not checked here. One mixed
     * position is allowed, so that a misread on another line doesn't switch the check off.
     */
    private static List<ValidatedSheet.Line> markOddCharacters(List<ValidatedSheet.Line> lines, String label,
                                                               Function<ValidatedSheet.Line, String> value) {
        List<ValidatedSheet.Line> out = new ArrayList<>();
        for (ValidatedSheet.Line l : lines) {
            String v = value.apply(l);
            List<String> others = v == null ? List.of() : lines.stream().filter(o -> o != l).map(value)
                    .filter(o -> o != null && sameLayout(o, v)).toList();
            List<String> odd = new ArrayList<>();
            for (int i = 0; others.size() >= 2 && sharePattern(others) && i < v.length(); i++) {
                char c = Character.toUpperCase(v.charAt(i));
                int at = i;
                if (Character.isLetter(c) && LOOK_ALIKE_LETTERS.indexOf(c) >= 0
                        && others.stream().allMatch(o -> Character.isDigit(o.charAt(at)))) {
                    odd.add("letter '" + v.charAt(i) + "' at position " + (i + 1) + " where the other lines have a digit");
                } else if (Character.isDigit(c) && LOOK_ALIKE_DIGITS.indexOf(c) >= 0
                        && others.stream().allMatch(o -> Character.isLetter(o.charAt(at)))) {
                    odd.add("digit '" + v.charAt(i) + "' at position " + (i + 1) + " where the other lines have a letter");
                }
            }
            out.add(odd.isEmpty() ? l : withProblems(l, List.of(label + " " + v + " has a " + String.join(", and a ", odd)
                    + ": possible look-alike misread")));
        }
        return out;
    }

    private static final String LOOK_ALIKE_LETTERS = "OQDILZSGB";
    private static final String LOOK_ALIKE_DIGITS = "012568";

    /** True if the values (all of one layout) have letters and digits in the same places, bar one position. */
    private static boolean sharePattern(List<String> values) {
        int mixed = 0;
        for (int i = 0; i < values.get(0).length(); i++) {
            int at = i;
            long digits = values.stream().filter(v -> Character.isDigit(v.charAt(at))).count();
            if (digits > 0 && digits < values.size()) {
                mixed++;
            }
        }
        return mixed <= 1;
    }

    /** Same length, with separators (anything not a letter or digit) in the same places. */
    private static boolean sameLayout(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            boolean sepA = !Character.isLetterOrDigit(a.charAt(i));
            if (sepA != !Character.isLetterOrDigit(b.charAt(i)) || (sepA && a.charAt(i) != b.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** Characters scans and handwriting commonly confuse, mapped to one shape. */
    private static String shape(String s) {
        StringBuilder out = new StringBuilder();
        for (char c : s.strip().toUpperCase(Locale.ROOT).toCharArray()) {
            out.append(switch (c) {
                case 'O', 'Q', 'D' -> '0';
                case 'I', 'L' -> '1';
                case 'Z' -> '2';
                case 'S' -> '5';
                case 'G' -> '6';
                case 'B' -> '8';
                default -> c;
            });
        }
        return out.toString();
    }

    /** Different text, same shape: e.g. SN-DEMO-0O1-3 and SN-DEMO-001-3. */
    static boolean lookAlike(String a, String b) {
        return !a.strip().equalsIgnoreCase(b.strip()) && shape(a).equals(shape(b));
    }

    /** "O/0, I/1": the read character / the accepted one, for each position that differs. */
    private static String differences(String read, String accepted) {
        String a = read.strip().toUpperCase(Locale.ROOT);
        String b = accepted.strip().toUpperCase(Locale.ROOT);
        Set<String> pairs = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(a.length(), b.length()); i++) {
            if (a.charAt(i) != b.charAt(i)) {
                pairs.add(a.charAt(i) + "/" + b.charAt(i));
            }
        }
        return String.join(", ", pairs);
    }

    private static ValidatedSheet.Line withProblems(ValidatedSheet.Line l, List<String> extra) {
        if (extra.isEmpty()) {
            return l;
        }
        List<String> problems = new ArrayList<>(l.problems());
        problems.addAll(extra);
        return new ValidatedSheet.Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(),
                l.module(), l.confidence(), l.limits(), problems);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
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
        // The prompt asks for ? in place of a character that can't be read
        if (partNumber != null && partNumber.contains("?")) {
            problems.add("Part number " + partNumber + " has a character that could not be read");
        }
        if (serial != null && serial.contains("?")) {
            problems.add("Serial " + serial + " has a character that could not be read");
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
        if (unit != LimitUnit.HOURS) {
            String[] names = {"limit", "used", "remaining"};
            BigDecimal[] values = {limit, used, remaining};
            for (int i = 0; i < names.length; i++) {
                if (values[i] != null && values[i].stripTrailingZeros().scale() > 0) {
                    problems.add(capitalise(label) + " " + names[i] + " " + plain(values[i])
                            + " is not a whole number");
                }
            }
        }
        if (used != null && remaining != null) {
            BigDecimal expected = limit.subtract(used);
            BigDecimal tolerance = unit == LimitUnit.CALENDAR_DAYS ? BigDecimal.ONE : BigDecimal.ZERO;
            if (expected.subtract(remaining).abs().compareTo(tolerance) > 0) {
                problems.add(capitalise(label) + " figures don't add up: limit " + plain(limit) + " - used "
                        + plain(used) + " = " + plain(expected) + ", but remaining reads " + plain(remaining)
                        + ". Check the reading; if the sheet itself is wrong, accept it as printed and the rules"
                        + " will flag it");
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
        BigDecimal value = new BigDecimal(THOUSANDS_SEPARATOR.matcher(s).replaceAll(""));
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
