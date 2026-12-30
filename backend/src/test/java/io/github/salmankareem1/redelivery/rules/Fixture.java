package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetType;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds a last accepted and a current sheet in memory (no database) for rule unit tests.
 * Fictional values only. Defaults: engine CSN 14,200 then 15,650 (gained 1,450).
 */
final class Fixture {

    static final LocalDate ACCEPTED_DATE = LocalDate.of(2025, 6, 30);
    static final LocalDate CURRENT_DATE = LocalDate.of(2026, 11, 30);

    private final Asset engine = new Asset(null, AssetType.ENGINE, null, "Demo Engine Works", "DEMO-ENG-A",
            "DEMO-27K", "ESN-TEST-001", 2013);
    private final LlpStatusSheet accepted;
    private final LlpStatusSheet current;
    private final List<LlpRecord> acceptedLines = new ArrayList<>();
    private final List<LlpRecord> currentLines = new ArrayList<>();
    private final Map<LlpRecord, List<LlpLimit>> limits = new IdentityHashMap<>();
    private boolean withAccepted = true;

    Fixture() {
        this(14200, 15650);
    }

    Fixture(Integer acceptedCsn, Integer currentCsn) {
        this(acceptedCsn, currentCsn, "DEMO-27K", "DEMO-27K");
    }

    /** With the thrust rating each sheet states (null = not stated). */
    Fixture(Integer acceptedCsn, Integer currentCsn, String acceptedRating, String currentRating) {
        accepted = new LlpStatusSheet(engine, null, ACCEPTED_DATE, SheetKind.LAST_ACCEPTED, null, acceptedCsn, acceptedRating);
        current = new LlpStatusSheet(engine, null, CURRENT_DATE, SheetKind.CURRENT, null, currentCsn, currentRating);
    }

    /** A line on the last accepted sheet with a CYCLES limit. Pass null for a value the sheet doesn't state. */
    LlpRecord accepted(String partNumber, String serial, String limit, String used, String remaining) {
        return line(accepted, acceptedLines, partNumber, serial, limit, used, remaining);
    }

    /** A line on the current sheet with a CYCLES limit. Pass null for a value the sheet doesn't state. */
    LlpRecord current(String partNumber, String serial, String limit, String used, String remaining) {
        return line(current, currentLines, partNumber, serial, limit, used, remaining);
    }

    /** Adds another limit to a line. */
    Fixture limit(LlpRecord line, LimitUnit unit, String limit, String used, String remaining, LocalDate start) {
        limits.computeIfAbsent(line, l -> new ArrayList<>())
                .add(new LlpLimit(line, unit, dec(limit), dec(used), dec(remaining), start));
        return this;
    }

    /** Compare with no last accepted sheet at all. */
    Fixture withoutAcceptedSheet() {
        withAccepted = false;
        return this;
    }

    Comparison compare() {
        return withAccepted
                ? Comparison.of(current, currentLines, accepted, acceptedLines, limits)
                : Comparison.of(current, currentLines, null, List.of(), limits);
    }

    private LlpRecord line(LlpStatusSheet sheet, List<LlpRecord> lines, String partNumber, String serial,
                           String limit, String used, String remaining) {
        LlpRecord line = new LlpRecord(sheet, partNumber, serial, "Test part", "HPT");
        lines.add(line);
        limits.put(line, new ArrayList<>());
        if (limit != null) {
            limit(line, LimitUnit.CYCLES, limit, used, remaining, null);
        }
        return line;
    }

    private static BigDecimal dec(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
