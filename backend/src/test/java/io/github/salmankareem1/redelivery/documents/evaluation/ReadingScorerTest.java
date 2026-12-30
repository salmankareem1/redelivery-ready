package io.github.salmankareem1.redelivery.documents.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.DocumentScore;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Field;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Outcome;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet;
import io.github.salmankareem1.redelivery.documents.reading.ExtractionValidator;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The scorer must never make a reading look better than it is. */
class ReadingScorerTest {

    private final ReadingScorer scorer = new ReadingScorer(new ExtractionValidator(new BigDecimal("0.9")));

    // ---- the answer: two lines, one of which a careful reader should flag ----

    private static final ExpectedSheet EXPECTED = new ExpectedSheet("doc.pdf", "CLEAN_PDF", "TABLE", List.of(),
            "CURRENT",
            new ExpectedSheet.Header("ESN-DEMO-001", "DEMO-ENG-A", "2026-11-30", new BigDecimal("29890.25"), 15650, "DEMO-27K"),
            List.of(
                    new ExpectedSheet.Line(1, 1, "DEMO-FAN-D1", "SN-DEMO-001-1", "Fan disk", "FAN/LPC",
                            List.of(limit("30000", "15650", "14350")), false),
                    new ExpectedSheet.Line(1, 2, "DEMO-HPC-S12", "SN-DEMO-001-2", "HPC spool", "HPC",
                            List.of(limit("20000", "7650", "12350")), true)));

    private static ExpectedSheet.Limit limit(String limit, String used, String remaining) {
        return new ExpectedSheet.Limit("CYCLES", new BigDecimal(limit), new BigDecimal(used), new BigDecimal(remaining), null);
    }

    // ---- readings ----

    private static ExtractedSheet.Line line(int row, String pn, String sn, String used, double confidence, String note) {
        String limit = row == 1 ? "30000" : "20000";
        String remaining = row == 1 ? "14350" : "12350";
        return new ExtractedSheet.Line(1, row, pn, sn, row == 1 ? "Fan disk" : "HPC spool", row == 1 ? "FAN/LPC" : "HPC",
                List.of(new ExtractedSheet.Limit("CYCLES", limit, used, remaining, "")), confidence, note);
    }

    private static List<ExtractedSheet.Line> perfectLines() {
        return new ArrayList<>(List.of(
                line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "15,650", 0.98, ""),
                line(2, "DEMO-HPC-S12", "SN-DEMO-001-2", "7650", 0.70, "Remaining corrected by hand")));
    }

    private static String reading(List<ExtractedSheet.Line> lines) {
        return reading(lines, "15,650", List.of());
    }

    private static String reading(List<ExtractedSheet.Line> lines, String csn, List<String> notes) {
        try {
            return new ObjectMapper().writeValueAsString(new ExtractedSheet(
                    new ExtractedSheet.Header("ESN-DEMO-001", "DEMO-ENG-A", "2026-11-30", "29890.25", csn, "DEMO-27K"),
                    lines, notes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private DocumentScore score(String raw) {
        return scorer.score(EXPECTED, raw);
    }

    private static Field field(DocumentScore s, int row, String name) {
        return s.fields().stream().filter(f -> f.row() == row && f.field().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aPerfectReadingIsAllCorrect() {
        DocumentScore s = score(reading(perfectLines()));

        assertThat(s.count(Outcome.CORRECT)).isEqualTo(s.fields().size());
        assertThat(s.fields()).hasSize(5 + 2 * 9);   // header + 2 lines of 6 fields and 3 limit values
        assertThat(s.missedReview()).isEmpty();
        assertThat(s.falseAlarms()).isZero();
        assertThat(s.flaggedLines()).isEqualTo(1);   // the corrected line, as expected
    }

    @Test
    void aWrongSerialOnAnUnflaggedLineIsSilent() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.set(0, line(1, "DEMO-FAN-D1", "SN-DEMO-00I-1", "15650", 0.98, ""));

        Field serial = field(score(reading(lines)), 1, "serialNumber");

        assertThat(serial.outcome()).isEqualTo(Outcome.SILENT);
        assertThat(serial.partOrSerial()).isTrue();
        assertThat(serial.actual()).isEqualTo("SN-DEMO-00I-1");
    }

    @Test
    void aWrongValueOnAFlaggedLineIsCaught() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.set(0, line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "15560", 0.60, ""));

        assertThat(field(score(reading(lines)), 1, "CYCLES.used").outcome()).isEqualTo(Outcome.CAUGHT);
    }

    @Test
    void numbersMatchWhateverTheirFormatButNotWhenTheyDiffer() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.set(0, line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "15650.00", 0.98, ""));
        assertThat(field(score(reading(lines)), 1, "CYCLES.used").outcome()).isEqualTo(Outcome.CORRECT);

        // 15651 with remaining 14349 still adds up, so nothing flags it: a silent error
        lines.set(0, new ExtractedSheet.Line(1, 1, "DEMO-FAN-D1", "SN-DEMO-001-1", "Fan disk", "FAN/LPC",
                List.of(new ExtractedSheet.Limit("CYCLES", "30000", "15651", "14349", "")), 0.98, ""));
        assertThat(field(score(reading(lines)), 1, "CYCLES.used").outcome()).isEqualTo(Outcome.SILENT);

        // 15651 with remaining 14350 doesn't add up: the validator flags the line, so it's caught
        lines.set(0, line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "15651", 0.98, ""));
        assertThat(field(score(reading(lines)), 1, "CYCLES.used").outcome()).isEqualTo(Outcome.CAUGHT);
    }

    @Test
    void aValueLeftOutIsNeverCorrect() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.set(0, line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "", 0.98, ""));   // validator flags the line

        Field used = field(score(reading(lines)), 1, "CYCLES.used");

        assertThat(used.outcome()).isEqualTo(Outcome.CAUGHT);
        assertThat(used.actual()).isNull();
    }

    @Test
    void aDescriptionLeftOutIsSilent() {
        List<ExtractedSheet.Line> lines = perfectLines();
        ExtractedSheet.Line l = lines.get(0);
        lines.set(0, new ExtractedSheet.Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), "", l.module(),
                l.limits(), l.confidence(), l.note()));

        assertThat(field(score(reading(lines)), 1, "description").outcome()).isEqualTo(Outcome.SILENT);
    }

    @Test
    void aMissingLineIsSilentAndAMissedReviewIsReported() {
        DocumentScore s = score(reading(List.of(perfectLines().get(0))));

        assertThat(s.fields()).filteredOn(f -> f.row() == 2).isNotEmpty()
                .allSatisfy(f -> assertThat(f.outcome()).isEqualTo(Outcome.SILENT));
        assertThat(field(s, 2, "serialNumber").actual()).isEqualTo("(line not read)");
        assertThat(s.missedReview()).containsExactly(2);
    }

    @Test
    void anUnflaggedCorrectionIsAMissedReview() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.set(1, line(2, "DEMO-HPC-S12", "SN-DEMO-001-2", "7650", 0.99, ""));

        DocumentScore s = score(reading(lines));

        assertThat(s.missedReview()).containsExactly(2);
        assertThat(s.count(Outcome.SILENT)).isZero();   // every value right, but the review was still missed
    }

    @Test
    void anInventedLineIsAnError() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.add(new ExtractedSheet.Line(1, 3, "DEMO-XYZ", "SN-NOWHERE", "Invented", "HPT",
                List.of(new ExtractedSheet.Limit("CYCLES", "20000", "1", "19999", "")), 0.99, ""));

        Field extra = score(reading(lines)).fields().stream().filter(f -> f.field().equals("extraLine")).findFirst().orElseThrow();

        assertThat(extra.outcome()).isEqualTo(Outcome.SILENT);
        assertThat(extra.actual()).isEqualTo("DEMO-XYZ SN-NOWHERE");
    }

    @Test
    void aLineFlaggedForNoReasonIsAFalseAlarm() {
        List<ExtractedSheet.Line> lines = perfectLines();
        lines.set(0, line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "15650", 0.50, ""));

        DocumentScore s = score(reading(lines));

        assertThat(s.falseAlarms()).isEqualTo(1);
        assertThat(s.count(Outcome.CORRECT)).isEqualTo(s.fields().size());
    }

    @Test
    void linesAreMatchedByPartAndSerialEvenIfRowsAreNumberedDifferently() {
        List<ExtractedSheet.Line> lines = new ArrayList<>(perfectLines().reversed());   // read in the other order

        DocumentScore s = score(reading(lines));

        assertThat(field(s, 1, "serialNumber").outcome()).isEqualTo(Outcome.CORRECT);
        assertThat(field(s, 1, "row").outcome()).isEqualTo(Outcome.CORRECT);   // each line kept its own row number
    }

    @Test
    void aWrongHeaderValueIsSilentUnlessEveryLineIsFlagged() {
        String wrongCsn = reading(perfectLines(), "15,560", List.of());
        assertThat(field(score(wrongCsn), 0, "engineCsn").outcome()).isEqualTo(Outcome.SILENT);

        String flaggedEverywhere = reading(perfectLines(), "15,560", List.of("Header partly illegible"));
        assertThat(field(score(flaggedEverywhere), 0, "engineCsn").outcome()).isEqualTo(Outcome.CAUGHT);
    }

    @Test
    void aFailedDocumentHasNothingCorrectButEverythingCaught() {
        DocumentScore s = score("not json");

        assertThat(s.documentProblem()).isEqualTo("The AI output could not be read as a status sheet");
        assertThat(s.count(Outcome.CORRECT)).isZero();
        assertThat(s.count(Outcome.CAUGHT)).isEqualTo(s.fields().size()).isEqualTo(5 + 2 * 9);
    }
}
