package io.github.salmankareem1.redelivery.documents.evaluation;

import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.DocumentScore;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Field;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Outcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/** Applies the approved pass bar to a set of scored readings and writes the Markdown report. */
public final class EvaluationReport {

    static final BigDecimal CLEAN_ACCURACY_BAR = new BigDecimal("0.99");

    public record Criterion(String name, String result, boolean passed) {
    }

    /**
     * What was read and by what. {@code notes} are caveats printed at the top of the report.
     *
     * @param documentSet "hard" for {@code HardDocuments}; empty or "standard" for the documents from the seed data
     */
    public record Run(String name, String documentSet, String reader, String date, String promptVersion,
                      List<String> notes) {

        boolean hard() {
            return "hard".equals(documentSet);
        }
    }

    private final Run run;
    private final List<DocumentScore> scores;
    private final List<String> notRead;

    public EvaluationReport(Run run, List<DocumentScore> scores, List<String> notRead) {
        this.run = run;
        this.scores = scores;
        this.notRead = notRead;
    }

    private List<Field> fields(Predicate<Field> filter) {
        return scores.stream().flatMap(s -> s.fields().stream()).filter(filter).toList();
    }

    public List<Criterion> criteria() {
        List<Criterion> out = new ArrayList<>();
        out.add(new Criterion("Every document has a reading", notRead.isEmpty() ? "all " + scores.size()
                : notRead.size() + " missing", notRead.isEmpty()));

        long silentIds = fields(f -> f.outcome() == Outcome.SILENT
                && (f.partOrSerial() || f.field().equals("extraLine"))).size();
        out.add(new Criterion("0 silent errors on part and serial numbers (all documents)",
                silentIds + " silent", silentIds == 0));

        List<Field> clean = fields(f -> f.format().equals("CLEAN_PDF"));
        long cleanCorrect = clean.stream().filter(f -> f.outcome() == Outcome.CORRECT).count();
        BigDecimal accuracy = clean.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf(cleanCorrect).divide(BigDecimal.valueOf(clean.size()), 4, RoundingMode.DOWN);
        out.add(new Criterion(">= 99% of fields correct on clean PDFs",
                percent(accuracy) + " (" + cleanCorrect + " of " + clean.size() + ")",
                !clean.isEmpty() && accuracy.compareTo(CLEAN_ACCURACY_BAR) >= 0));

        long silentScans = fields(f -> f.format().startsWith("SCAN") && f.outcome() == Outcome.SILENT).size();
        out.add(new Criterion("Every error on a scan is caught", silentScans + " silent", silentScans == 0));

        long expected = scores.stream().mapToLong(s -> s.expectedReview().size()).sum();
        long missed = scores.stream().mapToLong(s -> s.missedReview().size()).sum();
        out.add(new Criterion("Lines only a person can settle are flagged for review", (expected - missed) + " of " + expected,
                expected > 0 && missed == 0));
        return out;
    }

    public boolean passed() {
        return criteria().stream().allMatch(Criterion::passed);
    }

    public String markdown() {
        StringBuilder md = new StringBuilder();
        md.append("# Reading evaluation: ").append(run.name()).append("\n\n");
        md.append("- **Reader:** ").append(run.reader()).append("\n");
        md.append("- **Date:** ").append(run.date()).append("\n");
        md.append("- **Prompt version:** ").append(run.promptVersion()).append("\n");
        md.append("- **Documents:** ").append(scores.size()).append(" read");
        if (!notRead.isEmpty()) {
            md.append(", ").append(notRead.size()).append(" without a reading");
        }
        md.append(run.hard() ? " (the harder set; synthetic, fictional data)\n\n"
                : " (synthetic, fictional data)\n\n");
        for (String note : run.notes()) {
            md.append("> ").append(note).append("\n>\n");
        }
        md.append("\nScored by `ReadingScorer` after the app's own `ExtractionValidator` (confidence bar 0.90): ")
                .append("**correct**, **caught** (wrong, but the line needs review or the document failed), ")
                .append("or **silent** (wrong and not flagged).\n\n");

        md.append("## Pass bar: ").append(passed() ? "PASSED" : "NOT PASSED").append("\n\n");
        md.append("| Criterion | Result | Passed |\n|---|---|---|\n");
        for (Criterion c : criteria()) {
            md.append("| ").append(c.name()).append(" | ").append(c.result()).append(" | ")
                    .append(c.passed() ? "yes" : "**no**").append(" |\n");
        }

        md.append("\n## By format\n\n| Format | Documents | Fields | Correct | Caught | Silent | Lines flagged | False alarms |\n")
                .append("|---|---|---|---|---|---|---|---|\n");
        Map<String, List<DocumentScore>> byFormat = new TreeMap<>();
        scores.forEach(s -> byFormat.computeIfAbsent(s.format(), k -> new ArrayList<>()).add(s));
        byFormat.forEach((format, list) -> md.append(row(format, list)));
        md.append(row("**All**", scores));

        md.append("\n## By document\n\n| Document | Correct | Caught | Silent | Lines read | Flagged | False alarms | Note |\n")
                .append("|---|---|---|---|---|---|---|---|\n");
        for (DocumentScore s : scores) {
            String note = s.documentProblem() != null ? "Failed: " + s.documentProblem()
                    : !s.missedReview().isEmpty() ? "Review missed on row " + s.missedReview() : "";
            md.append("| ").append(s.document()).append(" | ").append(s.count(Outcome.CORRECT)).append(" | ")
                    .append(s.count(Outcome.CAUGHT)).append(" | ").append(s.count(Outcome.SILENT)).append(" | ")
                    .append(s.linesRead()).append(" | ").append(s.flaggedLines()).append(" | ")
                    .append(s.falseAlarms()).append(" | ").append(note).append(" |\n");
        }
        for (String doc : notRead) {
            md.append("| ").append(doc).append(" | | | | | | | No reading recorded |\n");
        }

        List<Field> wrong = fields(f -> f.outcome() != Outcome.CORRECT);
        md.append("\n## Every field that was not correct (").append(wrong.size()).append(")\n\n");
        if (wrong.isEmpty()) {
            md.append("None.\n");
        } else {
            md.append("| Document | Row | Field | Expected | Read | Outcome |\n|---|---|---|---|---|---|\n");
            for (Field f : wrong) {
                md.append("| ").append(f.document()).append(" | ").append(f.row() == 0 ? "header" : f.row())
                        .append(" | ").append(f.field()).append(" | ").append(cell(f.expected())).append(" | ")
                        .append(cell(f.actual())).append(" | ").append(f.outcome()).append(" |\n");
            }
        }
        return md.toString();
    }

    private static String row(String label, List<DocumentScore> list) {
        long fields = list.stream().mapToLong(s -> s.fields().size()).sum();
        return "| " + label + " | " + list.size() + " | " + fields + " | "
                + list.stream().mapToLong(s -> s.count(Outcome.CORRECT)).sum() + " | "
                + list.stream().mapToLong(s -> s.count(Outcome.CAUGHT)).sum() + " | "
                + list.stream().mapToLong(s -> s.count(Outcome.SILENT)).sum() + " | "
                + list.stream().mapToInt(DocumentScore::flaggedLines).sum() + " | "
                + list.stream().mapToInt(DocumentScore::falseAlarms).sum() + " |\n";
    }

    private static String percent(BigDecimal fraction) {
        return fraction.movePointRight(2).setScale(2, RoundingMode.DOWN).toPlainString() + "%";
    }

    private static String cell(String value) {
        return value == null ? "(empty)" : "`" + value.replace("|", "\\|") + "`";
    }
}
