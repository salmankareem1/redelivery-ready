package io.github.salmankareem1.redelivery.documents.evaluation;

import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Plants realistic misreads into a perfect reading of a sheet, one at a time, each read with confidence 0.98: the
 * kind of mistake the AI's own confidence would not reveal. Used to measure what the validator catches without
 * any API calls.
 */
final class MisreadInjection {

    enum Kind {
        SERIAL_LOOKALIKE("Serial number: a digit read as a look-alike letter (0 as O, 1 as I, 5 as S...)"),
        PART_LOOKALIKE("Part number: a letter read as a look-alike digit (O as 0, S as 5...)"),
        USED_DIGIT("Cycles used: one digit misread (3 as 8, 5 as 6...), each position"),
        REMAINING_DIGIT("Cycles remaining: one digit misread, each position"),
        LIMIT_DIGIT("Cycle limit: one digit misread, each position"),
        USED_TRANSPOSED("Cycles used: two neighbouring digits swapped"),
        USED_AND_REMAINING_CONSISTENT("Cycles used misread, remaining misread to match (figures still add up)"),
        SERIALS_SWAPPED("Two neighbouring rows' serial numbers swapped"),
        LINE_DROPPED("A whole line missed"),
        ENGINE_CSN_DIGIT("Engine CSN in the header: one digit misread, each position");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /** {@code rows}: the lines the misread touches (empty for the header). */
    record Misread(Kind kind, List<Integer> rows, String what, ExtractedSheet reading) {
    }

    static final double CONFIDENCE = 0.98;

    private static final Map<Character, Character> DIGIT_CONFUSION = Map.of('0', '8', '1', '7', '2', '7', '3', '8',
            '4', '9', '5', '6', '6', '5', '7', '1', '8', '3', '9', '4');
    private static final Map<Character, Character> DIGIT_AS_LETTER = Map.of('0', 'O', '1', 'I', '2', 'Z', '5', 'S',
            '6', 'G', '8', 'B');
    private static final Map<Character, Character> LETTER_AS_DIGIT = Map.of('O', '0', 'I', '1', 'Z', '2', 'S', '5',
            'G', '6', 'B', '8');

    private MisreadInjection() {
    }

    /** Exactly what a perfect reader would return for the sheet, at confidence 0.98 and with no notes. */
    static ExtractedSheet perfectReading(ExpectedSheet e) {
        ExpectedSheet.Header h = e.header();
        ExtractedSheet.Header header = new ExtractedSheet.Header(h.engineSerialNumber(), h.engineModel(),
                h.asOfDate(), plain(h.engineTsn()), h.engineCsn() == null ? "" : h.engineCsn().toString(),
                h.thrustRating() == null ? "" : h.thrustRating());
        List<ExtractedSheet.Line> lines = new ArrayList<>();
        for (ExpectedSheet.Line l : e.lines()) {
            List<ExtractedSheet.Limit> limits = l.limits().stream().map(x -> new ExtractedSheet.Limit(x.unit(),
                    plain(x.limit()), plain(x.used()), plain(x.remainingStated()),
                    x.startDate() == null ? "" : x.startDate())).toList();
            lines.add(new ExtractedSheet.Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(),
                    l.module(), limits, CONFIDENCE, ""));
        }
        return new ExtractedSheet(header, lines, List.of());
    }

    static List<Misread> all(ExpectedSheet expected) {
        ExtractedSheet perfect = perfectReading(expected);
        List<Misread> out = new ArrayList<>();
        List<ExtractedSheet.Line> lines = perfect.lines();
        for (int i = 0; i < lines.size(); i++) {
            ExtractedSheet.Line l = lines.get(i);
            int row = l.row();
            List<Integer> rows = List.of(row);

            String sn = lookAlike(l.serialNumber(), DIGIT_AS_LETTER);
            if (sn != null) {
                out.add(new Misread(Kind.SERIAL_LOOKALIKE, rows, l.serialNumber() + " read as " + sn,
                        withLine(perfect, i, x -> line(x, x.partNumber(), sn, x.limits()))));
            }
            String pn = lookAlike(l.partNumber(), LETTER_AS_DIGIT);
            if (pn != null) {
                out.add(new Misread(Kind.PART_LOOKALIKE, rows, l.partNumber() + " read as " + pn,
                        withLine(perfect, i, x -> line(x, pn, x.serialNumber(), x.limits()))));
            }

            ExtractedSheet.Limit c = l.limits().stream().filter(x -> x.unit().equals("CYCLES")).findFirst().orElse(null);
            if (c == null) {
                continue;
            }
            int at = i;
            for (String used : eachDigitMisread(c.used())) {
                out.add(new Misread(Kind.USED_DIGIT, rows, "used " + c.used() + " read as " + used,
                        withLine(perfect, at, x -> line(x, cycles(x, c.limit(), used, c.remaining())))));
            }
            for (String rem : eachDigitMisread(c.remaining())) {
                out.add(new Misread(Kind.REMAINING_DIGIT, rows, "remaining " + c.remaining() + " read as " + rem,
                        withLine(perfect, at, x -> line(x, cycles(x, c.limit(), c.used(), rem)))));
            }
            for (String lim : eachDigitMisread(c.limit())) {
                out.add(new Misread(Kind.LIMIT_DIGIT, rows, "limit " + c.limit() + " read as " + lim,
                        withLine(perfect, at, x -> line(x, cycles(x, lim, c.used(), c.remaining())))));
            }
            for (String used : eachTransposition(c.used())) {
                out.add(new Misread(Kind.USED_TRANSPOSED, rows, "used " + c.used() + " read as " + used,
                        withLine(perfect, at, x -> line(x, cycles(x, c.limit(), used, c.remaining())))));
            }
            if (!c.remaining().isEmpty()) {
                for (String used : eachDigitMisread(c.used())) {
                    BigDecimal rem = new BigDecimal(c.limit()).subtract(new BigDecimal(used));
                    if (rem.signum() >= 0) {
                        out.add(new Misread(Kind.USED_AND_REMAINING_CONSISTENT, rows, "used " + c.used() + " read as "
                                + used + ", remaining " + c.remaining() + " as " + plain(rem),
                                withLine(perfect, at, x -> line(x, cycles(x, c.limit(), used, plain(rem))))));
                    }
                }
            }
        }
        for (int i = 0; i + 1 < lines.size(); i++) {
            ExtractedSheet.Line a = lines.get(i);
            ExtractedSheet.Line b = lines.get(i + 1);
            List<ExtractedSheet.Line> swapped = new ArrayList<>(lines);
            swapped.set(i, line(a, a.partNumber(), b.serialNumber(), a.limits()));
            swapped.set(i + 1, line(b, b.partNumber(), a.serialNumber(), b.limits()));
            out.add(new Misread(Kind.SERIALS_SWAPPED, List.of(a.row(), b.row()), "rows " + a.row() + " and "
                    + b.row(), new ExtractedSheet(perfect.header(), swapped, perfect.readingNotes())));
        }
        for (int i = 0; i < lines.size(); i++) {
            List<ExtractedSheet.Line> dropped = new ArrayList<>(lines);
            ExtractedSheet.Line gone = dropped.remove(i);
            out.add(new Misread(Kind.LINE_DROPPED, List.of(gone.row()), "row " + gone.row() + " missed",
                    new ExtractedSheet(perfect.header(), dropped, perfect.readingNotes())));
        }
        ExtractedSheet.Header h = perfect.header();
        for (String csn : eachDigitMisread(h.engineCsn())) {
            out.add(new Misread(Kind.ENGINE_CSN_DIGIT, List.of(), "engine CSN " + h.engineCsn() + " read as " + csn,
                    new ExtractedSheet(new ExtractedSheet.Header(h.engineSerialNumber(), h.engineModel(),
                            h.asOfDate(), h.engineTsn(), csn, h.thrustRating()), lines, perfect.readingNotes())));
        }
        return out;
    }

    /** The rightmost character that has a look-alike, replaced; null if there is none. */
    private static String lookAlike(String s, Map<Character, Character> confusion) {
        for (int i = s.length() - 1; i >= 0; i--) {
            Character c = confusion.get(Character.toUpperCase(s.charAt(i)));
            if (c != null) {
                return s.substring(0, i) + c + s.substring(i + 1);
            }
        }
        return null;
    }

    private static List<String> eachDigitMisread(String number) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < number.length(); i++) {
            Character c = DIGIT_CONFUSION.get(number.charAt(i));
            if (c != null && !(i == 0 && c == '0')) {
                out.add(number.substring(0, i) + c + number.substring(i + 1));
            }
        }
        return out;
    }

    private static List<String> eachTransposition(String number) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i + 1 < number.length(); i++) {
            char a = number.charAt(i);
            char b = number.charAt(i + 1);
            if (a != b && Character.isDigit(a) && Character.isDigit(b) && !(i == 0 && b == '0')) {
                out.add(number.substring(0, i) + b + a + number.substring(i + 2));
            }
        }
        return out;
    }

    private static List<ExtractedSheet.Limit> cycles(ExtractedSheet.Line l, String limit, String used, String rem) {
        return l.limits().stream().map(x -> x.unit().equals("CYCLES")
                ? new ExtractedSheet.Limit("CYCLES", limit, used, rem, x.startDate()) : x).toList();
    }

    private static ExtractedSheet.Line line(ExtractedSheet.Line l, List<ExtractedSheet.Limit> limits) {
        return line(l, l.partNumber(), l.serialNumber(), limits);
    }

    private static ExtractedSheet.Line line(ExtractedSheet.Line l, String pn, String sn,
                                            List<ExtractedSheet.Limit> limits) {
        return new ExtractedSheet.Line(l.page(), l.row(), pn, sn, l.description(), l.module(), limits,
                l.confidence(), l.note());
    }

    private static ExtractedSheet withLine(ExtractedSheet s, int index, UnaryOperator<ExtractedSheet.Line> change) {
        List<ExtractedSheet.Line> lines = new ArrayList<>(s.lines());
        lines.set(index, change.apply(lines.get(index)));
        return new ExtractedSheet(s.header(), lines, s.readingNotes());
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }
}
