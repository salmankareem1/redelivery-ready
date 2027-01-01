package io.github.salmankareem1.redelivery.documents.reading;

import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.confidence;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.esn001Current;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.json;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withLine;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.salmankareem1.redelivery.TestcontainersConfiguration;
import io.github.salmankareem1.redelivery.documents.DocumentRepository;
import io.github.salmankareem1.redelivery.documents.ExtractionRepository;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** The person's gate: a sheet read by AI is accepted or rejected through the real application and database. */
@SpringBootTest(properties = "redelivery.reading.enabled=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, DocumentReadingApiTest.FakeReading.class})
class SheetReviewApiTest {

    @TempDir static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("redelivery.documents.storage-dir", storageDir::toString);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private FakeSheetReader reader;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private ExtractionRepository extractionRepository;
    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;
    @Autowired private FindingRepository findingRepository;
    @Autowired private TransactionTemplate tx;

    private byte[] pdf;
    private long documentId;
    private long sheetId;
    private int flaggedLineId;

    /** A reading with one flagged line: row 4, which the reader was unsure of. */
    @BeforeEach
    void readASheetWithOneFlaggedLine() throws Exception {
        String assets = body(mockMvc.perform(get("/api/aircraft/DEMO-9001/assets")));
        pdf = ("%PDF-1.4 synthetic " + System.nanoTime()).getBytes(StandardCharsets.US_ASCII);
        String uploaded = body(mockMvc.perform(multipart("/api/assets/{id}/documents",
                (int) JsonPath.read(assets, "$[0].id"))
                .file(new MockMultipartFile("file", "sheet.pdf", "application/pdf", pdf)).param("sheetKind", "CURRENT"))
                .andExpect(status().isCreated()));
        documentId = ((Number) JsonPath.read(uploaded, "$.id")).longValue();
        read();
        String sheet = body(mockMvc.perform(get("/api/documents/{id}/sheet", documentId)).andExpect(status().isOk()));
        sheetId = ((Number) JsonPath.read(sheet, "$.id")).longValue();
        flaggedLineId = JsonPath.read(sheet, "$.lines[3].id");
    }

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            findingRepository.deleteAll();
            for (LlpStatusSheet sheet : sheetRepository.findAll().stream().filter(x -> x.getExtractionId() != null).toList()) {
                List<LlpRecord> lines = recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId());
                lines.forEach(r -> limitRepository.deleteAll(limitRepository.findByLlpRecordId(r.getId())));
                recordRepository.deleteAll(lines);
                sheetRepository.delete(sheet);
            }
        });
        extractionRepository.deleteAll();
        documentRepository.deleteAll();
    }

    @Test
    void showsTheSheetAsReadWithTheReasonALineIsFlagged() throws Exception {
        mockMvc.perform(get("/api/documents/{id}/sheet", documentId))
                .andExpect(jsonPath("$.assetSerialNumber").value("ESN-DEMO-001"))
                .andExpect(jsonPath("$.reviewStatus").value("AWAITING_REVIEW"))
                .andExpect(jsonPath("$.assetCsn").value(15650))
                .andExpect(jsonPath("$.lines.length()").value(5))
                .andExpect(jsonPath("$.lines[0].validationStatus").value("VALID"))
                .andExpect(jsonPath("$.lines[0].note").isEmpty())
                .andExpect(jsonPath("$.lines[0].limits[0].used").value(15650.0))
                .andExpect(jsonPath("$.lines[3].page").value(1))
                .andExpect(jsonPath("$.lines[3].row").value(4))
                .andExpect(jsonPath("$.lines[3].validationStatus").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.lines[3].note").value("Reader's confidence 0.55 is below 0.90"));
        mockMvc.perform(get("/api/documents/{id}", documentId))
                .andExpect(jsonPath("$.sheetReviewStatus").value("AWAITING_REVIEW"));
    }

    @Test
    void servesTheOriginalFileInlineWithItsDetectedType() throws Exception {
        mockMvc.perform(get("/api/documents/{id}/file", documentId))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(content().bytes(pdf));
        mockMvc.perform(get("/api/documents/999999/file")).andExpect(status().isNotFound());
    }

    @Test
    void aSheetCannotBeAcceptedUntilEveryFlaggedLineWasChecked() throws Exception {
        decide("accept", "{\"reviewedBy\": \"test.reviewer\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(
                        "1 flagged line(s) have not been checked against the document: row 4"));
        // Ticking some other line doesn't count
        decide("accept", "{\"reviewedBy\": \"test.reviewer\", \"checkedLineIds\": [" + (flaggedLineId - 1) + "]}")
                .andExpect(status().isBadRequest());

        assertSheetStatus("AWAITING_REVIEW");
    }

    @Test
    void theRulesUseTheSheetOnlyOnceItIsAccepted() throws Exception {
        assertThat(currentSheetOfTheD1Finding()).isNotEqualTo(sheetId);
        findingRepository.deleteAll();

        decide("accept", acceptBody())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.reviewedBy").value("test.reviewer"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());

        assertThat(currentSheetOfTheD1Finding()).isEqualTo(sheetId);
    }

    @Test
    void aDecisionIsFinal() throws Exception {
        decide("accept", acceptBody()).andExpect(status().isOk());

        decide("reject", "{\"reviewedBy\": \"someone.else\", \"note\": \"Changed my mind\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Sheet " + sheetId + " was already reviewed: ACCEPTED"));
        mockMvc.perform(post("/api/documents/{id}/read", documentId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("its sheet is accepted")));
        assertSheetStatus("ACCEPTED");
    }

    @Test
    void rejectingNeedsANote() throws Exception {
        decide("reject", "{\"reviewedBy\": \"test.reviewer\", \"note\": \"  \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A note is required to reject a sheet"));
        assertSheetStatus("AWAITING_REVIEW");
    }

    @Test
    void everyDecisionNeedsAReviewer() throws Exception {
        decide("accept", "{\"reviewedBy\": \" \", \"checkedLineIds\": [" + flaggedLineId + "]}")
                .andExpect(status().isBadRequest());
        decide("reject", "{\"note\": \"Misread\"}").andExpect(status().isBadRequest());
        assertSheetStatus("AWAITING_REVIEW");
    }

    @Test
    void aRejectedDocumentCanBeReadAgainAndTheRejectedSheetIsKept() throws Exception {
        decide("reject", "{\"reviewedBy\": \"test.reviewer\", \"note\": \"Row 4 misread\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REJECTED"));

        read();

        String latest = body(mockMvc.perform(get("/api/documents/{id}/sheet", documentId))
                .andExpect(jsonPath("$.reviewStatus").value("AWAITING_REVIEW")));
        assertThat(((Number) JsonPath.read(latest, "$.id")).longValue()).isNotEqualTo(sheetId);
        assertThat(sheetRepository.findById(sheetId).orElseThrow().getReviewNote()).isEqualTo("Row 4 misread");
    }

    @Test
    void unknownSheetsAndDocumentsAreNotFoundAndValuesCannotBeEdited() throws Exception {
        mockMvc.perform(get("/api/documents/999999/sheet")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/sheets/999999/reject").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reviewedBy\": \"a\", \"note\": \"b\"}")).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/sheets/{id}", sheetId)).andExpect(status().is4xxClientError());
        mockMvc.perform(delete("/api/sheets/{id}", sheetId)).andExpect(status().is4xxClientError());
    }

    private void read() throws Exception {
        reader.answer(json(withLine(esn001Current(), 4, l -> confidence(l, 0.55))));
        mockMvc.perform(post("/api/documents/{id}/read", documentId)).andExpect(status().isAccepted());
    }

    private Long currentSheetOfTheD1Finding() throws Exception {
        mockMvc.perform(post("/api/aircraft/DEMO-9001/rules/run")).andExpect(jsonPath("$.created").value(1));
        return tx.execute(s -> findingRepository.findAll().get(0).getCurrentLlpRecord().getStatusSheet().getId());
    }

    private String acceptBody() {
        return "{\"reviewedBy\": \"test.reviewer\", \"checkedLineIds\": [" + flaggedLineId + "]}";
    }

    private ResultActions decide(String decision, String body) throws Exception {
        return mockMvc.perform(post("/api/sheets/{id}/" + decision, sheetId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void assertSheetStatus(String expected) {
        assertThat(sheetRepository.findById(sheetId).orElseThrow().getReviewStatus().name()).isEqualTo(expected);
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }
}
