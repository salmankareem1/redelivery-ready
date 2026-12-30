package io.github.salmankareem1.redelivery.documents.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.documents.evaluation.MisreadInjection.Kind;
import io.github.salmankareem1.redelivery.documents.evaluation.MisreadInjection.Misread;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.DocumentScore;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.Outcome;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet;
import io.github.salmankareem1.redelivery.documents.reading.ExtractionValidator;
import io.github.salmankareem1.redelivery.documents.reading.PriorSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocuments;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Measures, at no cost, how many confident misreads the validator turns into a line a person must review. Every
 * distinct seed sheet gets a perfect reading, then one planted misread at a time ({@link MisreadInjection}).
 *
 * <p>Runs in the normal build as a regression guard. {@code mvn test -Pevaluation} also writes the report to
 * {@code docs/evaluation/misread-injection.md}.
 */
@RepositoryTest
class MisreadInjectionTest {

    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;

    private final ReadingScorer scorer = new ReadingScorer(new ExtractionValidator(new BigDecimal("0.90")));
    private final ObjectMapper json = new ObjectMapper();

    private List<ExpectedSheet> sheets;
    private List<ExpectedSheet> all;

    record Tally(int injected, int caught, int silent, List<String> silentExamples) {
    }

    record Result(Map<Kind, Tally> alone, Map<Kind, Tally> compared, int sheetsAlone, int sheetsCompared,
                  int alreadyFlaggedLines, List<String> baselineFlags) {
    }

    @BeforeEach
    void loadSheets() throws Exception {
        all = SyntheticDocuments.fromSeed(sheetRepository, recordRepository, limitRepository).stream()
                .map(Generated::expected).toList();
        // One document per distinct sheet: the plain clean table (the other formats hold the same values)
        sheets = all.stream().filter(e -> e.format().equals("CLEAN_PDF") && e.layout().equals("TABLE")
                && e.traps().isEmpty()).toList();
    }

    @Test
    void theValidatorCatchesConfidentMisreads() {
        Result r = measure();

        assertThat(r.sheetsAlone()).isEqualTo(12);
        assertThat(r.sheetsCompared()).isEqualTo(6);
        // A perfect reading raises nothing except the planted sheet errors D2 (figures don't add up) and D3 (part
        // gained fewer cycles than its engine): those are shown to a person, rightly
        assertThat(r.baselineFlags()).hasSize(2);
        assertThat(r.baselineFlags().get(0)).contains("ESN-DEMO-004").contains("don't add up");
        assertThat(r.baselineFlags().get(1)).contains("ESN-DEMO-005").contains("gained 950 cycles but the engine 1250");
        // Every misread that breaks limit - used = remaining is caught, with or without an accepted sheet
        for (Kind k : List.of(Kind.USED_DIGIT, Kind.REMAINING_DIGIT, Kind.LIMIT_DIGIT, Kind.USED_TRANSPOSED)) {
            assertThat(r.alone().get(k).silent()).as(k.name()).isZero();
            assertThat(r.compared().get(k).silent()).as(k.name()).isZero();
        }
        // With an accepted sheet, look-alikes, swapped rows and missed lines are caught too
        for (Kind k : List.of(Kind.SERIAL_LOOKALIKE, Kind.PART_LOOKALIKE, Kind.SERIALS_SWAPPED, Kind.LINE_DROPPED,
                Kind.ENGINE_CSN_DIGIT)) {
            assertThat(r.compared().get(k).injected()).as(k.name()).isPositive();
            assertThat(r.compared().get(k).silent()).as(k.name()).isZero();
        }
    }

    @Test
    @Tag("evaluation")
    void writesTheReport() throws Exception {
        Result r = measure();
        Path out = Path.of("..", "docs", "evaluation", "misread-injection.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, markdown(r), StandardCharsets.UTF_8);
        System.out.println("Misread injection report written to " + out.toAbsolutePath().normalize());
    }

    private Result measure() {
        Map<Kind, Tally> alone = new EnumMap<>(Kind.class);
        Map<Kind, Tally> compared = new EnumMap<>(Kind.class);
        int sheetsCompared = 0;
        int alreadyFlagged = 0;
        List<String> baselineFlags = new ArrayList<>();
        for (ExpectedSheet sheet : sheets) {
            List<PriorSheet> accepted = AcceptedSheets.forDocument(sheet, all);
            boolean hasEarlier = accepted.stream().anyMatch(p ->
                    p.asOfDate().isBefore(java.time.LocalDate.parse(sheet.header().asOfDate())));
            if (hasEarlier) {
                sheetsCompared++;
            }
            // Lines a perfect reading already flags would make any misread on them "caught" for free: skip them
            DocumentScore baseline = scorer.score(sheet, json(MisreadInjection.perfectReading(sheet)), accepted);
            Set<Integer> flaggedRows = new HashSet<>();
            for (ReadingScorer.Field f : baseline.fields()) {
                assertThat(f.outcome()).as("perfect reading of " + sheet.document()).isEqualTo(Outcome.CORRECT);
            }
            ExtractionValidator v = new ExtractionValidator(new BigDecimal("0.90"));
            var validated = v.validate(json(MisreadInjection.perfectReading(sheet)),
                    sheet.header().engineSerialNumber(), accepted);
            for (var line : validated.lines()) {
                if (!line.valid()) {
                    flaggedRows.add(line.row());
                    baselineFlags.add(sheet.document() + " row " + line.row() + ": " + line.problemNote());
                }
            }
            alreadyFlagged += flaggedRows.size();

            for (Misread m : MisreadInjection.all(sheet)) {
                if (m.rows().stream().anyMatch(flaggedRows::contains)
                        || (m.rows().isEmpty() && flaggedRows.size() == sheet.lines().size())) {
                    continue;
                }
                String raw = json(m.reading());
                add(alone, m, sheet, scorer.score(sheet, raw, List.of()));
                if (hasEarlier) {
                    add(compared, m, sheet, scorer.score(sheet, raw, accepted));
                }
            }
        }
        return new Result(alone, compared, sheets.size(), sheetsCompared, alreadyFlagged, baselineFlags);
    }

    private static void add(Map<Kind, Tally> tallies, Misread m, ExpectedSheet sheet, DocumentScore score) {
        boolean silent = score.fields().stream().anyMatch(f -> f.outcome() == Outcome.SILENT);
        boolean caught = score.fields().stream().anyMatch(f -> f.outcome() == Outcome.CAUGHT);
        assertThat(silent || caught).as("misread changed nothing: " + m.what()).isTrue();
        Tally t = tallies.getOrDefault(m.kind(), new Tally(0, 0, 0, new ArrayList<>()));
        List<String> examples = new ArrayList<>(t.silentExamples());
        if (silent && examples.size() < 3) {
            examples.add(sheet.header().engineSerialNumber() + " " + sheet.sheetKind() + ": " + m.what());
        }
        tallies.put(m.kind(), new Tally(t.injected() + 1, t.caught() + (silent ? 0 : 1), t.silent() + (silent ? 1 : 0),
                examples));
    }

    private String json(ExtractedSheet s) {
        try {
            return json.writeValueAsString(s);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- report

    private static String markdown(Result r) {
        StringBuilder md = new StringBuilder();
        md.append("# Misread injection: what the validator catches\n\n")
                .append("Generated by `MisreadInjectionTest` (`mvn test -Pevaluation`). No API calls, no cost.\n\n")
                .append("**Method.** Each distinct seed sheet gets a perfect reading. Then one realistic misread at a ")
                .append("time is planted, always at confidence 0.98, so the AI's own confidence would not reveal it. ")
                .append("Each misread goes through the app's real `ExtractionValidator`. **Caught** means the wrong ")
                .append("value lands on a line marked NEEDS_REVIEW (or the document fails), so a person sees it. ")
                .append("**Silent** means it would be stored as if it were right.\n\n")
                .append("**Limits.** The misreads are planted by code, not made by a real model reading real ")
                .append("documents, and the sheets are synthetic. This measures the safety net, not the reader. ")
                .append("Descriptions, modules and dates were not mutated. ")
                .append(r.alreadyFlaggedLines()).append(" line(s) that a perfect reading already flags were skipped, ")
                .append("so no misread counts as caught for free:\n\n");
        r.baselineFlags().forEach(f -> md.append("- ").append(f).append("\n"));
        md.append("\n## With an accepted sheet to compare with (").append(r.sheetsCompared())
                .append(" CURRENT sheets)\n\n").append("The normal case: the engine's last accepted sheet exists.\n\n");
        table(md, r.compared());
        md.append("\n## Without one (all ").append(r.sheetsAlone()).append(" sheets)\n\n")
                .append("An engine's first sheet: only the checks within the sheet can help.\n\n");
        table(md, r.alone());
        md.append("\n## Before these checks\n\nThe validator up to commit `530263f` checked only format and the ")
                .append("reader's confidence. Measured once on 2026-12-30 by running this same injection against it: ")
                .append("**0 of 793** misreads caught with an accepted sheet, **0 of 1568** without. (A few more ")
                .append("were planted then, because that validator flagged no line on a perfect reading, so none ")
                .append("were skipped.)\n");
        return md.toString();
    }

    private static void table(StringBuilder md, Map<Kind, Tally> tallies) {
        md.append("| Misread | Planted | Caught | Silent | Example of a silent one |\n|---|---:|---:|---:|---|\n");
        int injected = 0;
        int caught = 0;
        for (Kind k : Kind.values()) {
            Tally t = tallies.get(k);
            if (t == null) {
                continue;
            }
            injected += t.injected();
            caught += t.caught();
            md.append("| ").append(k.label).append(" | ").append(t.injected()).append(" | ").append(t.caught())
                    .append(" | ").append(t.silent()).append(" | ")
                    .append(t.silentExamples().isEmpty() ? "" : t.silentExamples().get(0)).append(" |\n");
        }
        md.append("| **Total** | **").append(injected).append("** | **").append(caught).append("** | **")
                .append(injected - caught).append("** | |\n");
    }
}
