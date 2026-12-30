package io.github.salmankareem1.redelivery.documents.reading;

import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.esn001Current;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.json;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.limits;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.partNumber;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withHeader;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withLine;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withLines;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Header;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Limit;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Line;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Cross-checks of a new reading against the latest earlier sheet a person accepted. */
class ExtractionValidatorPriorSheetTest {

    private final ExtractionValidator validator = new ExtractionValidator(new BigDecimal("0.9"));

    /** ESN-DEMO-001 a year earlier: 1000 engine cycles less, every part 1000 less, HPT disk with its old serial. */
    private static final PriorSheet ACCEPTED = new PriorSheet(LocalDate.of(2025, 11, 30), 14650, List.of(
            part("DEMO-FAN-D1", "SN-DEMO-001-1", 14650),
            part("DEMO-HPC-S12", "SN-DEMO-001-2", 6650),
            part("DEMO-HPT-D1", "SN-DEMO-001-3", 6650),
            part("DEMO-LPT-D1", "SN-DEMO-001-4", 14650),
            part("DEMO-LPT-SH", "SN-DEMO-001-5", 14650)));

    private static PriorSheet.Part part(String pn, String sn, int used) {
        return new PriorSheet.Part(pn, sn, BigDecimal.valueOf(used));
    }

    private ValidatedSheet validate(ExtractedSheet s) {
        return validator.validate(json(s), "ESN-DEMO-001", List.of(ACCEPTED));
    }

    private static Line serial(Line l, String sn) {
        return new Line(l.page(), l.row(), l.partNumber(), sn, l.description(), l.module(), l.limits(),
                l.confidence(), l.note());
    }

    private static Line cyclesUsed(Line l, String used, String remaining) {
        Limit c = l.limits().get(0);
        return limits(l, List.of(new Limit("CYCLES", c.limit(), used, remaining, "")));
    }

    // ---- must NOT fire ----

    @Test
    void aCorrectReadingAgainstTheAcceptedSheetHasNoProblems() {
        // Includes D1: SN-DEMO-777-3 is a genuinely different serial, which the rules engine handles.
        assertThat(validate(esn001Current()).lines()).allSatisfy(l -> assertThat(l.problems()).isEmpty());
    }

    @Test
    void anAcceptedSheetDatedOnOrAfterThisOneIsNotUsed() {
        PriorSheet sameDay = new PriorSheet(LocalDate.of(2026, 11, 30), 99999, List.of(
                part("DEMO-OTHER", "SN-X", 1)));

        ValidatedSheet v = validator.validate(json(esn001Current()), "ESN-DEMO-001", List.of(sameDay));

        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems()).isEmpty());
    }

    @Test
    void withNoAcceptedSheetOnlyTheChecksWithinTheSheetRun() {
        // The other serials on the sheet still give the look-alike away (see ExtractionValidatorTest)
        ValidatedSheet v = validator.validate(json(withLine(esn001Current(), 1, l -> serial(l, "SN-DEMO-0O1-1"))),
                "ESN-DEMO-001", List.of());

        assertThat(v.lines().get(0).problems()).singleElement().asString().startsWith("Serial SN-DEMO-0O1-1 has a letter");
    }

    // ---- fires ----

    @Test
    void aSerialThatDiffersOnlyByLookAlikeCharactersIsALikelyMisread() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> serial(l, "SN-DEMO-0O1-1")));

        assertThat(v.lines().get(0).problems()).contains("Serial SN-DEMO-0O1-1 differs from SN-DEMO-001-1 "
                + "on the accepted sheet of 2025-11-30 only by look-alike characters (O/0): likely misread");
        assertThat(v.lines().get(0).serialNumber()).isEqualTo("SN-DEMO-0O1-1");   // kept as read
    }

    @Test
    void swappedSerialsAreFlaggedAsRowsReadOutOfLine() {
        ExtractedSheet swapped = withLine(withLine(esn001Current(), 1, l -> serial(l, "SN-DEMO-001-2")),
                2, l -> serial(l, "SN-DEMO-001-1"));

        ValidatedSheet v = validate(swapped);

        assertThat(v.lines().get(0).problems()).containsExactly("Serial SN-DEMO-001-2 belongs to part DEMO-HPC-S12 "
                + "on the accepted sheet of 2025-11-30: check that this row was read in line");
        assertThat(v.lines().get(1).problems()).containsExactly("Serial SN-DEMO-001-1 belongs to part DEMO-FAN-D1 "
                + "on the accepted sheet of 2025-11-30: check that this row was read in line");
    }

    @Test
    void aPartNumberThatDiffersOnlyByLookAlikeCharactersIsALikelyMisread() {
        ValidatedSheet v = validate(withLine(esn001Current(), 5, l -> partNumber(l, "DEMO-LPT-5H")));

        assertThat(v.lines().get(4).problems()).contains("Part number DEMO-LPT-5H differs from DEMO-LPT-SH "
                + "on the accepted sheet of 2025-11-30 only by look-alike characters (5/S): likely misread");
    }

    @Test
    void aPartOnTheAcceptedSheetThatWasntReadFlagsTheWholeSheet() {
        ValidatedSheet v = validate(withLines(esn001Current(), esn001Current().lines().subList(0, 4)));

        assertThat(v.lines()).hasSize(4).allSatisfy(l -> assertThat(l.problems()).containsExactly(
                "Part DEMO-LPT-SH (serial SN-DEMO-001-5) on the accepted sheet of 2025-11-30 was not read from "
                        + "this document: check for a missed line"));
    }

    @Test
    void cyclesUsedLowerThanOnTheAcceptedSheetIsFlagged() {
        // e.g. 15650 misread as 13650
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> cyclesUsed(l, "13650", "16350")));

        assertThat(v.lines().get(0).problems()).containsExactly(
                "Cycles used 13650 is lower than 14650 on the accepted sheet of 2025-11-30: check the reading");
    }

    @Test
    void aPartGainingMoreCyclesThanTheEngineIsFlagged() {
        // e.g. 7650 misread as 7850 with remaining misread to match: +1200 for the part, +1000 for the engine
        ValidatedSheet v = validate(withLine(esn001Current(), 2, l -> cyclesUsed(l, "7850", "12150")));

        assertThat(v.lines().get(1).problems()).containsExactly("The part gained 1200 cycles but the engine 1000 "
                + "since the accepted sheet of 2025-11-30: check the reading; if it is right, the cycle gain rule "
                + "will assess it");
    }

    @Test
    void aPartGainingFewerCyclesIsFlaggedForACheckToo() {
        // Q17: a part that stayed fitted gains exactly the engine's cycles. Fewer can be legitimate (planted D3),
        // so the message leaves the verdict to the cycle gain rule; but a misread looks the same, so a person checks.
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> cyclesUsed(l, "15400", "14600")));

        assertThat(v.lines().get(0).problems()).singleElement().asString()
                .startsWith("The part gained 750 cycles but the engine 1000");
    }

    @Test
    void aMisreadEngineCsnShowsUpInEveryPartsGain() {
        // 15650 misread as 15850: no part gained the engine's 1200 cycles
        Header h = esn001Current().header();
        ValidatedSheet v = validate(withHeader(esn001Current(), new Header(h.engineSerialNumber(), h.engineModel(),
                h.asOfDate(), h.engineTsn(), "15,850", h.thrustRating())));

        assertThat(v.lines()).filteredOn(l -> !l.serialNumber().equals("SN-DEMO-777-3"))
                .allSatisfy(l -> assertThat(l.problems()).first().asString()
                        .startsWith("The part gained 1000 cycles but the engine 1200"));
        // ...and since no part agrees with the engine, the header value itself is put in question on every line
        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems()).contains("Engine CSN 15850: none of the 4 "
                + "parts that stayed fitted gained the engine's 1200 cycles since the accepted sheet of 2025-11-30: "
                + "check the engine CSN reading"));
    }

    @Test
    void oneOddPartDoesNotPutTheEngineCsnInQuestion() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> cyclesUsed(l, "15400", "14600")));

        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems()).noneMatch(p -> p.startsWith("Engine CSN")));
    }

    @Test
    void theRowOfASerialThatMovedIsFlaggedEvenNextToAReplacedPart() {
        // Rows 2 and 3 swapped, where row 3 (D1) holds a genuinely new serial: row 2's SN-DEMO-777-3 alone would
        // look like a second replacement.
        ExtractedSheet swapped = withLine(withLine(esn001Current(), 2, l -> serial(l, "SN-DEMO-777-3")),
                3, l -> serial(l, "SN-DEMO-001-2"));

        ValidatedSheet v = validate(swapped);

        assertThat(v.lines().get(2).problems()).containsExactly("Serial SN-DEMO-001-2 belongs to part DEMO-HPC-S12 "
                + "on the accepted sheet of 2025-11-30: check that this row was read in line");
        assertThat(v.lines().get(1).problems()).containsExactly("This part's serial on the accepted sheet, "
                + "SN-DEMO-001-2, was read on row 3: check that this row was read in line");
    }

    @Test
    void anEngineCsnLowerThanOnTheAcceptedSheetFlagsEveryLine() {
        Header h = esn001Current().header();
        ValidatedSheet v = validate(withHeader(esn001Current(), new Header(h.engineSerialNumber(), h.engineModel(),
                h.asOfDate(), h.engineTsn(), "14,560", h.thrustRating())));

        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems())
                .contains("Engine CSN 14560 is lower than 14650 on the accepted sheet of 2025-11-30: check the reading"));
    }

    @Test
    void theLatestEarlierAcceptedSheetIsTheOneUsed() {
        PriorSheet older = new PriorSheet(LocalDate.of(2024, 11, 30), 13650, List.of(
                part("DEMO-OLD", "SN-OLD", 1)));

        ValidatedSheet v = validator.validate(json(esn001Current()), "ESN-DEMO-001", List.of(older, ACCEPTED));

        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems()).isEmpty());
    }
}
