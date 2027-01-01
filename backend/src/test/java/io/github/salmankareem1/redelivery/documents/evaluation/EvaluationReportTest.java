package io.github.salmankareem1.redelivery.documents.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.documents.evaluation.EvaluationReport.Criterion;
import io.github.salmankareem1.redelivery.documents.evaluation.EvaluationReport.Run;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.DocumentScore;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Field;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Outcome;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluationReportTest {

    private static final Run RUN = new Run("test", "standard", "test reader", "2026-12-30", "v1", List.of("A caveat"));

    private static List<Field> fields(String doc, String format, int correct, Field... others) {
        List<Field> out = new ArrayList<>();
        for (int i = 0; i < correct; i++) {
            out.add(new Field(doc, format, 1, "description", "x", "x", Outcome.CORRECT));
        }
        out.addAll(List.of(others));
        return out;
    }

    private static DocumentScore doc(String name, String format, List<Field> fields, List<Integer> review,
                                     List<Integer> missed) {
        return new DocumentScore(name, format, null, fields, 5, review.size(), 0, review, missed);
    }

    private static List<DocumentScore> passingSet() {
        return new ArrayList<>(List.of(
                doc("clean.pdf", "CLEAN_PDF", fields("clean.pdf", "CLEAN_PDF", 100), List.of(2), List.of()),
                doc("scan.jpg", "SCAN_JPEG", fields("scan.jpg", "SCAN_JPEG", 50,
                        new Field("scan.jpg", "SCAN_JPEG", 3, "CYCLES.used", "7650", "7550", Outcome.CAUGHT)),
                        List.of(), List.of())));
    }

    private static boolean passed(EvaluationReport report, String criterionStart) {
        return report.criteria().stream().filter(c -> c.name().startsWith(criterionStart))
                .findFirst().map(Criterion::passed).orElseThrow();
    }

    @Test
    void aGoodRunPasses() {
        EvaluationReport report = new EvaluationReport(RUN, passingSet(), List.of());

        assertThat(report.passed()).isTrue();
        assertThat(report.markdown()).contains("## Pass bar: PASSED").contains("> A caveat")
                .contains("| scan.jpg | 3 | CYCLES.used | `7650` | `7550` | CAUGHT |");
    }

    @Test
    void oneSilentSerialFailsTheRun() {
        List<DocumentScore> set = passingSet();
        set.add(doc("blocks.pdf", "CLEAN_PDF", fields("blocks.pdf", "CLEAN_PDF", 1000,
                new Field("blocks.pdf", "CLEAN_PDF", 1, "serialNumber", "SN-1", "SN-I", Outcome.SILENT)), List.of(), List.of()));

        EvaluationReport report = new EvaluationReport(RUN, set, List.of());

        assertThat(passed(report, "0 silent errors on part and serial")).isFalse();
        assertThat(report.passed()).isFalse();
        assertThat(report.markdown()).contains("## Pass bar: NOT PASSED");
    }

    @Test
    void anInventedLineCountsAsASilentPartError() {
        List<DocumentScore> set = passingSet();
        set.add(doc("x.pdf", "CLEAN_PDF", fields("x.pdf", "CLEAN_PDF", 1000,
                new Field("x.pdf", "CLEAN_PDF", 6, "extraLine", "(no such line)", "P S", Outcome.SILENT)), List.of(), List.of()));

        assertThat(passed(new EvaluationReport(RUN, set, List.of()), "0 silent errors on part and serial")).isFalse();
    }

    @Test
    void cleanAccuracyJustBelowTheBarFails() {
        List<DocumentScore> set = List.of(doc("clean.pdf", "CLEAN_PDF", fields("clean.pdf", "CLEAN_PDF", 98,
                new Field("clean.pdf", "CLEAN_PDF", 1, "module", "HPC", "HPT", Outcome.CAUGHT),
                new Field("clean.pdf", "CLEAN_PDF", 1, "module", "HPC", "HPT", Outcome.CAUGHT)), List.of(2), List.of()));

        assertThat(passed(new EvaluationReport(RUN, set, List.of()), ">= 99%")).isFalse();   // 98 of 100
    }

    @Test
    void aCaughtErrorOnAScanIsFineButASilentOneIsNot() {
        List<DocumentScore> set = passingSet();
        assertThat(passed(new EvaluationReport(RUN, set, List.of()), "Every error on a scan")).isTrue();

        set.add(doc("s2.pdf", "SCAN_PDF", fields("s2.pdf", "SCAN_PDF", 50,
                new Field("s2.pdf", "SCAN_PDF", 1, "CYCLES.limit", "30000", "38000", Outcome.SILENT)), List.of(), List.of()));
        assertThat(passed(new EvaluationReport(RUN, set, List.of()), "Every error on a scan")).isFalse();
    }

    @Test
    void aMissedCorrectionOrAMissingReadingFailsTheRun() {
        List<DocumentScore> set = passingSet();
        set.set(0, doc("clean.pdf", "CLEAN_PDF", fields("clean.pdf", "CLEAN_PDF", 100), List.of(2), List.of(2)));
        assertThat(passed(new EvaluationReport(RUN, set, List.of()), "Lines only a person can settle")).isFalse();

        EvaluationReport incomplete = new EvaluationReport(RUN, passingSet(), List.of("other.pdf"));
        assertThat(passed(incomplete, "Every document has a reading")).isFalse();
        assertThat(incomplete.markdown()).contains("| other.pdf | | | | | | | No reading recorded |");
    }
}
