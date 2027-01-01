package io.github.salmankareem1.redelivery.documents.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.documents.evaluation.EvaluationReport.Run;
import io.github.salmankareem1.redelivery.documents.evaluation.ReadingScorer.DocumentScore;
import io.github.salmankareem1.redelivery.documents.reading.ExtractionValidator;
import io.github.salmankareem1.redelivery.documents.synthetic.HardDocuments;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocuments;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Scores a recorded set of readings (one {@code <document>.answer.json} per synthetic document, plus
 * {@code run.json}) against the answer files, and writes {@code docs/evaluation/<run>.md}.
 *
 * <p>Makes no API calls and costs nothing. Not part of the normal build: run it with
 * {@code mvn test -Pevaluation} (optionally {@code -Devaluation.run=<folder under src/test/resources/recorded>}).
 */
@Tag("evaluation")
@RepositoryTest
class ReadingEvaluationTest {

    static final Path RECORDED = Path.of("src/test/resources/recorded");

    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;

    @Test
    void scoresTheRecordedRun() throws Exception {
        String runName = System.getProperty("evaluation.run", "proxy-2026-12-30");
        Path dir = RECORDED.resolve(runName);
        ObjectMapper json = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        Run run = json.readValue(dir.resolve("run.json").toFile(), Run.class);

        // The app's own validator, with the confidence bar from application.yml
        ReadingScorer scorer = new ReadingScorer(new ExtractionValidator(new BigDecimal("0.90")));
        List<DocumentScore> scores = new ArrayList<>();
        List<String> notRead = new ArrayList<>();
        List<Generated> documents;
        List<ExpectedSheet> accepted;
        if (run.hard()) {
            HardDocuments.HardSet hard = HardDocuments.generate();
            documents = hard.documents();
            accepted = hard.history();
        } else {
            documents = SyntheticDocuments.fromSeed(sheetRepository, recordRepository, limitRepository);
            accepted = documents.stream().map(Generated::expected).toList();
        }
        for (Generated g : documents) {
            Path answer = dir.resolve(g.fileName() + ".answer.json");
            if (Files.exists(answer)) {
                scores.add(scorer.score(g.expected(), Files.readString(answer, StandardCharsets.UTF_8),
                        AcceptedSheets.forDocument(g.expected(), accepted)));
            } else {
                notRead.add(g.fileName());
            }
        }

        EvaluationReport report = new EvaluationReport(run, scores, notRead);
        Path out = Path.of("..", "docs", "evaluation", runName + ".md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report.markdown(), StandardCharsets.UTF_8);
        System.out.println("Evaluation report written to " + out.toAbsolutePath().normalize()
                + (report.passed() ? " (PASSED)" : " (NOT PASSED)"));

        // The report is the result; this test fails only if nothing could be scored
        assertThat(scores).isNotEmpty();
    }
}
