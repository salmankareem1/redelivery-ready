package io.github.salmankareem1.redelivery.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.salmankareem1.redelivery.TestcontainersConfiguration;
import io.github.salmankareem1.redelivery.documents.Document;
import io.github.salmankareem1.redelivery.documents.DocumentRepository;
import io.github.salmankareem1.redelivery.documents.Extraction;
import io.github.salmankareem1.redelivery.documents.ExtractionRepository;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.AssetType;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** The whole path on the seed data, with "today" fixed at 2027-01-01. Commits for real, so it cleans up after. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RiskApiTest.FixedToday.class})
class RiskApiTest {

    @TestConfiguration
    static class FixedToday {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private RiskPolicy policy;
    @Autowired private FindingRepository findings;
    @Autowired private AssetRepository assets;
    @Autowired private LlpStatusSheetRepository sheets;
    @Autowired private DocumentRepository documents;
    @Autowired private ExtractionRepository extractions;
    private Long addedSheet;
    private Document addedDocument;
    private Extraction addedExtraction;

    @AfterEach
    void cleanUp() {
        findings.deleteAll();
        if (addedSheet != null) {
            sheets.deleteById(addedSheet);
        }
        if (addedExtraction != null) {
            extractions.delete(addedExtraction);
        }
        if (addedDocument != null) {
            documents.delete(addedDocument);
        }
    }

    private void runChecks() throws Exception {
        for (String msn : new String[] {"DEMO-9001", "DEMO-9002", "DEMO-9003"}) {
            mockMvc.perform(post("/api/aircraft/{msn}/rules/run", msn)).andExpect(status().isOk());
        }
    }

    private void review(String msn, String decision) throws Exception {
        Finding f = findings.findAll().stream().filter(x -> x.getMessage().contains(msn)).findFirst().orElseThrow();
        mockMvc.perform(post("/api/findings/{id}/" + decision, f.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reviewedBy\": \"test.reviewer\", \"note\": \"Checked\"}")).andExpect(status().isOk());
    }

    @Test
    void theSettingsFileHasTheApprovedWeights() {
        assertThat(policy).isEqualTo(RiskScorerTest.POLICY);
    }

    @Test
    void beforeTheChecksRunNothingLooksSafe() throws Exception {
        mockMvc.perform(get("/api/portfolio/risk")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].level", contains("NONE", "NONE", "NONE")))
                .andExpect(jsonPath("$[0].gaps", contains(
                        "ESN-DEMO-001: checks need running (1 discrepancy not raised yet)")))
                .andExpect(jsonPath("$[1].gaps.length()").value(1))
                .andExpect(jsonPath("$[2].gaps.length()").value(1));
        assertThat(findings.count()).isZero();   // looking at the portfolio raises nothing
    }

    @Test
    void theAircraftAreRankedByTheirFindings() throws Exception {
        runChecks();

        mockMvc.perform(get("/api/portfolio/risk"))
                .andExpect(jsonPath("$[*].msn", contains("DEMO-9001", "DEMO-9002", "DEMO-9003")))
                .andExpect(jsonPath("$[*].score", contains(40, 30.0, 5)))
                .andExpect(jsonPath("$[*].level", contains("HIGH", "MEDIUM", "LOW")))
                .andExpect(jsonPath("$[*].daysToReturn", contains(180, 257, 395)))
                .andExpect(jsonPath("$[0].reasons", contains("1 open critical finding: 20 points",
                        "Return in 180 days: \u00d72")))
                .andExpect(jsonPath("$[0].gaps").isEmpty())
                .andExpect(jsonPath("$[0].lessee").value("Atlantic Example Air"));
    }

    @Test
    void aDecisionChangesTheScore() throws Exception {
        runChecks();
        review("DEMO-HPT-D1", "dismiss");       // D1 on DEMO-9001
        review("DEMO-LPT-D1", "confirm");       // D2 on DEMO-9002

        mockMvc.perform(get("/api/portfolio/risk"))
                .andExpect(jsonPath("$[*].msn", contains("DEMO-9002", "DEMO-9003", "DEMO-9001")))
                .andExpect(jsonPath("$[*].score", contains(45.0, 5, 0)))
                .andExpect(jsonPath("$[2].level").value("NONE"))
                .andExpect(jsonPath("$[2].gaps").isEmpty());
    }

    @Test
    void theReviewListHasWaitingSheetsAndUndecidedFindings() throws Exception {
        mockMvc.perform(get("/api/portfolio/reviews")).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        runChecks();
        review("DEMO-LPT-D1", "confirm");       // decided, so no longer on the list
        Asset engine = assets.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
        addedDocument = documents.save(Document.llpStatusSheet(engine, SheetKind.CURRENT, "newer.pdf",
                "application/pdf", "f".repeat(64), "ff/newer.pdf", 10));
        addedExtraction = extractions.save(new Extraction(addedDocument, "test-model", null, "test"));
        addedSheet = sheets.save(LlpStatusSheet.fromExtraction(engine, addedDocument.getId(), addedExtraction.getId(),
                LocalDate.of(2026, 12, 20), SheetKind.CURRENT, null, null, null)).getId();

        mockMvc.perform(get("/api/portfolio/reviews"))
                .andExpect(jsonPath("$[*].kind", contains("SHEET", "FINDING", "FINDING")))
                .andExpect(jsonPath("$[*].msn", contains("DEMO-9001", "DEMO-9001", "DEMO-9003")))
                .andExpect(jsonPath("$[*].urgency", contains(40, 40, 5)))
                .andExpect(jsonPath("$[0].documentId").value(addedDocument.getId()))
                .andExpect(jsonPath("$[0].sheetKind").value("CURRENT"))
                .andExpect(jsonPath("$[0].sheetDate").value("2026-12-20"))
                .andExpect(jsonPath("$[0].assetSerialNumber").value("ESN-DEMO-001"))
                .andExpect(jsonPath("$[1].severity").value("CRITICAL"))
                .andExpect(jsonPath("$[1].ruleCode").value("LLP_SERIAL_CHANGED"))
                .andExpect(jsonPath("$[1].partNumber").value("DEMO-HPT-D1"))
                .andExpect(jsonPath("$[1].daysToReturn").value(180));
    }

    @Test
    void aNewerAcceptedSheetRetiresTheOldFinding() throws Exception {
        runChecks();
        Asset engine = assets.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
        addedSheet = sheets.save(new LlpStatusSheet(engine, null, LocalDate.of(2026, 12, 15), SheetKind.CURRENT,
                null, null, null)).getId();   // no lines: every part is now missing, which nobody has raised

        mockMvc.perform(get("/api/portfolio/risk"))
                .andExpect(jsonPath("$[?(@.msn == 'DEMO-9001')].score", contains(0)))
                .andExpect(jsonPath("$[?(@.msn == 'DEMO-9001')].outdatedFindings", contains(1)))
                .andExpect(jsonPath("$[?(@.msn == 'DEMO-9001')].gaps[0]",
                        contains("ESN-DEMO-001: checks need running (5 discrepancies not raised yet)")));
    }
}
