package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.findings.FindingStatus;
import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.AssetType;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import io.github.salmankareem1.redelivery.documents.Document;
import io.github.salmankareem1.redelivery.documents.Extraction;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

/**
 * Runs every rule over the six seed engines. Exactly the three planted discrepancies must be found,
 * and running again must find nothing new.
 */
@RepositoryTest
@Import(RulesEngineSeedDataTest.RulesBeans.class)
class RulesEngineSeedDataTest {

    /** Picks up the engine, loader and every rule, so a new rule is automatically part of this test. */
    @TestConfiguration
    @ComponentScan(basePackageClasses = RulesEngine.class)
    static class RulesBeans {
    }

    @Autowired private RulesEngine engine;
    @Autowired private AssetRepository assetRepository;
    @Autowired private FindingRepository findingRepository;
    @Autowired private TestEntityManager em;

    @Test
    void findsExactlyThePlantedDiscrepancies() {
        List<RunSummary> runs = runAll();
        em.flush();
        em.clear();

        assertThat(runs).allSatisfy(r -> assertThat(r.note()).isNull());
        assertThat(runs).extracting(RunSummary::created).containsOnly(0, 1).contains(1);

        List<Finding> found = findingRepository.findAll();
        assertThat(found)
                .extracting(f -> f.getAsset().getSerialNumber(), Finding::getRuleCode, Finding::getSeverity,
                        f -> partOf(f))
                .containsExactlyInAnyOrder(
                        tuple("ESN-DEMO-001", LlpSerialChangedRule.CODE, Severity.CRITICAL, "DEMO-HPT-D1"),
                        tuple("ESN-DEMO-004", LlpRemainingMismatchRule.CODE, Severity.CRITICAL, "DEMO-LPT-D1"),
                        tuple("ESN-DEMO-005", LlpCyclesGainMismatchRule.CODE, Severity.WARNING, "DEMO-HPC-S12"));
        assertThat(found).allSatisfy(f -> {
            assertThat(f.getStatus()).isEqualTo(FindingStatus.OPEN);
            assertThat(f.getFingerprint()).hasSize(64);
            assertThat(f.getAircraft()).isNotNull();
        });

        Finding d2 = found.stream().filter(f -> f.getRuleCode().equals(LlpRemainingMismatchRule.CODE)).findFirst().orElseThrow();
        assertThat(d2.getEvidence())
                .containsEntry("remainingStated", 12020)
                .containsEntry("remainingCalculated", 11020)
                .containsEntry("direction", "OVERSTATED");
        Finding d3 = found.stream().filter(f -> f.getRuleCode().equals(LlpCyclesGainMismatchRule.CODE)).findFirst().orElseThrow();
        assertThat(d3.getEvidence())
                .containsEntry("engineCyclesGained", 1250)
                .containsEntry("partCyclesGained", 950);
    }

    @Test
    void runningAgainFindsNothingNew() {
        runAll();
        em.flush();

        List<RunSummary> second = runAll();

        assertThat(second).extracting(RunSummary::created).containsOnly(0);
        assertThat(second.stream().mapToInt(RunSummary::alreadyKnown).sum()).isEqualTo(3);
        assertThat(findingRepository.count()).isEqualTo(3);
    }

    @Test
    void aDismissedFindingIsNotRaisedAgain() {
        runAll();
        Finding d1 = findingRepository.findAll().stream()
                .filter(f -> f.getRuleCode().equals(LlpSerialChangedRule.CODE)).findFirst().orElseThrow();
        d1.dismiss("test.reviewer", "TECHNICAL_REPRESENTATIVE", "Replacement documented");
        em.flush();

        runAll();

        assertThat(findingRepository.count()).isEqualTo(3);
        assertThat(findingRepository.findById(d1.getId()).orElseThrow().getStatus()).isEqualTo(FindingStatus.DISMISSED);
    }

    @Test
    void anAssetWithoutSheetsIsReportedNotSkippedSilently() {
        RunSummary summary = engine.run(-1L);

        assertThat(summary.created()).isZero();
        assertThat(summary.note()).contains("No accepted CURRENT status sheet");
    }

    @Test
    void aSheetAwaitingReviewIsNotUsedUntilAPersonAcceptsIt() {
        Asset engine = assetRepository.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
        Document doc = em.persist(Document.llpStatusSheet(engine, SheetKind.CURRENT, "newer.pdf", "application/pdf",
                "e".repeat(64), "ee/newer.pdf", 10));
        Extraction extraction = em.persist(new Extraction(doc, "test-model", null, "test"));
        // A newer CURRENT sheet with no lines: if it were used, all five accepted parts would be reported missing
        LlpStatusSheet newer = em.persist(LlpStatusSheet.fromExtraction(engine, doc.getId(), extraction.getId(),
                LocalDate.of(2026, 12, 20), SheetKind.CURRENT, null, null, null));
        em.flush();

        RunSummary awaiting = engine(engine.getId());
        assertThat(awaiting.created()).isEqualTo(1);   // only D1, from the accepted current sheet

        newer.accept("test.reviewer", null);
        em.flush();

        RunSummary accepted = engine(engine.getId());
        assertThat(accepted.created()).isEqualTo(5);
        assertThat(findingRepository.findAll()).filteredOn(f -> f.getRuleCode().equals(LlpPartMissingRule.CODE))
                .hasSize(5);
    }

    @Test
    void checkingFindsTheSameDiscrepanciesAsRunningButSavesNothing() {
        List<Long> ids = assetRepository.findAll().stream().map(Asset::getId).toList();
        List<String> checked = ids.stream().map(engine::check).peek(c -> {
            assertThat(c.hasCurrentSheet()).isTrue();
            assertThat(c.hasAcceptedSheet()).isTrue();
        }).flatMap(c -> c.fingerprints().stream()).toList();
        assertThat(findingRepository.count()).isZero();

        runAll();

        assertThat(checked).hasSize(3).containsExactlyInAnyOrderElementsOf(
                findingRepository.findAll().stream().map(Finding::getFingerprint).toList());
    }

    @Test
    void checkingSaysWhichSheetIsMissing() {
        Asset fitted = assetRepository.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
        Asset engineWithoutSheets = em.persist(new Asset(null, AssetType.ENGINE, null, "Demo Engines", "DEMO", null,
                "ESN-DEMO-900", null));
        assertThat(engine.check(engineWithoutSheets.getId()).hasCurrentSheet()).isFalse();

        em.persist(new LlpStatusSheet(engineWithoutSheets, null, LocalDate.of(2026, 12, 20), SheetKind.CURRENT,
                null, null, null));
        em.flush();

        SheetCheck check = engine.check(engineWithoutSheets.getId());
        assertThat(check.hasCurrentSheet()).isTrue();
        assertThat(check.hasAcceptedSheet()).isFalse();
        assertThat(engine.check(fitted.getId()).hasAcceptedSheet()).isTrue();
    }

    private RunSummary engine(Long assetId) {
        return engine.run(assetId);
    }

    private List<RunSummary> runAll() {
        return assetRepository.findAll().stream().map(Asset::getId).map(engine::run).toList();
    }

    private static String partOf(Finding f) {
        return f.getCurrentLlpRecord() != null ? f.getCurrentLlpRecord().getPartNumber()
                : f.getAcceptedLlpRecord().getPartNumber();
    }
}
