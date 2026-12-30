package io.github.salmankareem1.redelivery.documents.reading;

import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.confidence;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.esn001Current;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.json;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.limits;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.note;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.partNumber;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withHeader;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withLine;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withLines;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withNotes;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Header;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Limit;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExtractionValidatorTest {

    // As Spring reads 0.90 from application.yml: the YAML number 0.9
    private final ExtractionValidator validator = new ExtractionValidator(new BigDecimal("0.9"));

    private ValidatedSheet validate(ExtractedSheet s) {
        return validator.validate(json(s), "ESN-DEMO-001");
    }

    // ---- a clean reading: nothing is flagged ----

    @Test
    void aCleanReadingGivesValidLinesWithTheValuesAsStated() {
        ValidatedSheet v = validate(esn001Current());

        assertThat(v.usable()).isTrue();
        assertThat(v.asOfDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(v.engineTsn()).isEqualByComparingTo("29890.25");
        assertThat(v.engineCsn()).isEqualTo(15650);
        assertThat(v.thrustRating()).isEqualTo("DEMO-27K");
        assertThat(v.lines()).hasSize(5).allSatisfy(l -> assertThat(l.problems()).isEmpty());
        ValidatedSheet.Line fan = v.lines().get(0);
        assertThat(fan.partNumber()).isEqualTo("DEMO-FAN-D1");
        assertThat(fan.page()).isEqualTo(1);
        assertThat(fan.row()).isEqualTo(1);
        assertThat(fan.confidence()).isEqualByComparingTo("0.98");
        assertThat(fan.limits()).singleElement().satisfies(l -> {
            assertThat(l.unit()).isEqualTo(LimitUnit.CYCLES);
            assertThat(l.limit()).isEqualByComparingTo("30000");
            assertThat(l.used()).isEqualByComparingTo("15650");      // "15,650" as printed
            assertThat(l.remaining()).isEqualByComparingTo("14350");
        });
    }

    @Test
    void aWrongRemainingFigureIsStoredAsStatedNotFlaggedHere() {
        // Arithmetic is the rules engine's job on accepted sheets; the reader's job is to copy faithfully.
        ValidatedSheet v = validate(withLine(esn001Current(), 4, l -> limits(l,
                List.of(new Limit("CYCLES", "25000", "15650", "12020", "")))));

        assertThat(v.lines().get(3).problems()).isEmpty();
        assertThat(v.lines().get(3).limits().get(0).remaining()).isEqualByComparingTo("12020");
    }

    @Test
    void anUnstatedRemainingFigureIsFine() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l,
                List.of(new Limit("CYCLES", "30000", "15650", "", "")))));

        assertThat(v.lines().get(0).problems()).isEmpty();
        assertThat(v.lines().get(0).limits().get(0).remaining()).isNull();
    }

    @Test
    void theSerialMatchIgnoresCaseAndSurroundingSpaces() {
        Header h = esn001Current().header();
        ValidatedSheet v = validate(withHeader(esn001Current(),
                new Header(" esn-demo-001 ", h.engineModel(), h.asOfDate(), h.engineTsn(), h.engineCsn(), h.thrustRating())));

        assertThat(v.usable()).isTrue();
    }

    @Test
    void confidenceExactlyAtTheThresholdIsAccepted() {
        ValidatedSheet v = validate(withLine(esn001Current(), 2, l -> confidence(l, 0.90)));

        assertThat(v.lines().get(1).problems()).isEmpty();
    }

    // ---- the whole document fails ----

    @Test
    void aDocumentForAnotherEngineFails() {
        Header h = esn001Current().header();
        ValidatedSheet v = validate(withHeader(esn001Current(),
                new Header("ESN-DEMO-002", h.engineModel(), h.asOfDate(), h.engineTsn(), h.engineCsn(), h.thrustRating())));

        assertThat(v.usable()).isFalse();
        assertThat(v.documentProblem()).isEqualTo(
                "The document is for engine ESN-DEMO-002, not ESN-DEMO-001 (wrong file, or the serial was misread)");
        assertThat(v.lines()).isEmpty();
    }

    @Test
    void aMisreadEngineSerialFailsRatherThanBeingGuessed() {
        Header h = esn001Current().header();
        ValidatedSheet v = validate(withHeader(esn001Current(),
                new Header("ESN-DEMO-00I", h.engineModel(), h.asOfDate(), h.engineTsn(), h.engineCsn(), h.thrustRating())));

        assertThat(v.usable()).isFalse();
    }

    @Test
    void aDocumentWithoutEngineSerialDateOrLinesFails() {
        Header h = esn001Current().header();
        assertThat(validate(withHeader(esn001Current(),
                new Header("", h.engineModel(), h.asOfDate(), h.engineTsn(), h.engineCsn(), h.thrustRating())))
                .documentProblem()).startsWith("No engine serial number was read");
        assertThat(validate(withHeader(esn001Current(),
                new Header(h.engineSerialNumber(), h.engineModel(), "30/11/2026", h.engineTsn(), h.engineCsn(), h.thrustRating())))
                .documentProblem()).isEqualTo("No valid status date was read from the document (read: '30/11/2026')");
        assertThat(validate(withLines(esn001Current(), List.of())).documentProblem())
                .isEqualTo("No LLP lines were read from the document");
    }

    @Test
    void outputThatIsNotASheetFails() {
        assertThat(validator.validate("not json", "ESN-DEMO-001").documentProblem())
                .isEqualTo("The AI output could not be read as a status sheet");
        assertThat(validator.validate("{}", "ESN-DEMO-001").documentProblem())
                .isEqualTo("The AI output has no sheet header");
    }

    // ---- single lines need review ----

    @Test
    void aLineTheReaderIsUnsureOfNeedsReview() {
        ValidatedSheet v = validate(withLine(esn001Current(), 3, l -> confidence(l, 0.62)));

        assertThat(v.lines().get(2).problems()).containsExactly("Reader's confidence 0.62 is below 0.90");
        assertThat(v.lines()).filteredOn(ValidatedSheet.Line::valid).hasSize(4);
    }

    @Test
    void aConfidenceOutsideZeroToOneIsNotTrusted() {
        ValidatedSheet v = validate(withLine(esn001Current(), 3, l -> confidence(l, 1.7)));

        assertThat(v.lines().get(2).problems()).containsExactly("No valid confidence from the reader");
        assertThat(v.lines().get(2).confidence()).isNull();
    }

    @Test
    void aHandCorrectionNotedByTheReaderNeedsReview() {
        ValidatedSheet v = validate(withLine(esn001Current(), 2, l -> note(l,
                "Remaining 14620 struck through, 14520 written by hand")));

        assertThat(v.lines().get(1).problemNote())
                .isEqualTo("Reader's note: Remaining 14620 struck through, 14520 written by hand");
    }

    @Test
    void aValueThatIsNotANumberIsNotStoredAndNeedsReview() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l,
                List.of(new Limit("CYCLES", "30000", "1S,650", "14350", "")))));

        ValidatedSheet.Line line = v.lines().get(0);
        assertThat(line.problems()).containsExactly("Cycles used '1S,650' is not a number");
        assertThat(line.limits().get(0).used()).isNull();
    }

    @Test
    void aLimitWithAnUnknownUnitOrNoValueIsDropped() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l, List.of(
                new Limit("STARTS", "30000", "15650", "14350", ""),
                new Limit("HOURS", "", "100", "", "")))));

        assertThat(v.lines().get(0).problems())
                .containsExactly("Unknown limit unit 'STARTS'", "No hours limit value");
        assertThat(v.lines().get(0).limits()).isEmpty();
    }

    @Test
    void twoLimitsInTheSameUnitKeepOnlyTheFirst() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l, List.of(
                new Limit("CYCLES", "30000", "15650", "14350", ""),
                new Limit("cycles", "31000", "15650", "15350", "")))));

        assertThat(v.lines().get(0).problems()).containsExactly("Two CYCLES limits; only the first is kept");
        assertThat(v.lines().get(0).limits()).singleElement()
                .satisfies(l -> assertThat(l.limit()).isEqualByComparingTo("30000"));
    }

    @Test
    void aValueTooPreciseForTheDatabaseNeedsReview() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l,
                List.of(new Limit("HOURS", "30000", "1234.567", "", "")))));

        assertThat(v.lines().get(0).problems()).containsExactly("Hours used '1234.567' is too large or too precise to store");
    }

    @Test
    void aStartDateOnANonCalendarLimitIsIgnoredAndFlagged() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l,
                List.of(new Limit("CYCLES", "30000", "15650", "14350", "2020-01-01")))));

        assertThat(v.lines().get(0).problems()).containsExactly("A start date was read for a cycles limit; ignored");
        assertThat(v.lines().get(0).limits().get(0).startDate()).isNull();
    }

    @Test
    void aCalendarLimitKeepsItsStartDate() {
        ValidatedSheet v = validate(withLine(esn001Current(), 1, l -> limits(l,
                List.of(new Limit("CALENDAR_DAYS", "7300", "", "", "2020-01-01")))));

        assertThat(v.lines().get(0).limits().get(0).startDate()).isEqualTo(LocalDate.of(2020, 1, 1));
        assertThat(v.lines().get(0).problems()).containsExactly("No calendar days used value");
    }

    @Test
    void aLineWithoutAPartNumberNeedsReview() {
        ValidatedSheet v = validate(withLine(esn001Current(), 5, l -> partNumber(l, "  ")));

        assertThat(v.lines().get(4).problems()).containsExactly("No part number");
        assertThat(v.lines().get(4).partNumber()).isNull();
    }

    @Test
    void theSamePartAndSerialTwiceFlagsBothLines() {
        ExtractedSheet s = esn001Current();
        ValidatedSheet v = validate(withLines(s, List.of(s.lines().get(0), s.lines().get(1), s.lines().get(0))));

        assertThat(v.lines()).extracting(ValidatedSheet.Line::valid).containsExactly(false, true, false);
        assertThat(v.lines().get(0).problems()).containsExactly("Part DEMO-FAN-D1 serial SN-DEMO-001-1 appears more than once");
    }

    @Test
    void aBadHeaderFigureFlagsEveryLine() {
        Header h = esn001Current().header();
        ValidatedSheet v = validate(withHeader(esn001Current(),
                new Header(h.engineSerialNumber(), h.engineModel(), h.asOfDate(), h.engineTsn(), "15,65O", h.thrustRating())));

        assertThat(v.usable()).isTrue();
        assertThat(v.engineCsn()).isNull();
        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems()).containsExactly("Engine CSN '15,65O' is not a number"));
    }

    @Test
    void aReadersNoteOnTheDocumentFlagsEveryLine() {
        ValidatedSheet v = validate(withNotes(esn001Current(), List.of("Page 2 appears to be missing")));

        assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems())
                .containsExactly("Reader's note on the document: Page 2 appears to be missing"));
    }
}
