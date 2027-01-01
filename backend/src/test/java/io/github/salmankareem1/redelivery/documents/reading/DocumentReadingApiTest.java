package io.github.salmankareem1.redelivery.documents.reading;

import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.confidence;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.esn001Current;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.json;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.note;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withHeader;
import static io.github.salmankareem1.redelivery.documents.reading.Fixtures.withLine;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.salmankareem1.redelivery.TestcontainersConfiguration;
import io.github.salmankareem1.redelivery.documents.Document;
import io.github.salmankareem1.redelivery.documents.DocumentRepository;
import io.github.salmankareem1.redelivery.documents.ExtractionRepository;
import io.github.salmankareem1.redelivery.documents.ExtractionStatus;
import io.github.salmankareem1.redelivery.documents.ReadingStatus;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Header;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Line;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import io.github.salmankareem1.redelivery.parts.SheetReviewStatus;
import io.github.salmankareem1.redelivery.parts.ValidationStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reading a document end to end through the real application and database, with a fake reader instead of the API
 * and reading run inline instead of in the background.
 */
@SpringBootTest(properties = "redelivery.reading.enabled=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, DocumentReadingApiTest.FakeReading.class})
class DocumentReadingApiTest {

    @TestConfiguration
    static class FakeReading {
        @Bean
        @Primary
        FakeSheetReader fakeSheetReader() {
            return new FakeSheetReader();
        }

        @Bean
        @Primary
        ReadingExecutor inlineReadingExecutor() {
            return new ReadingExecutor(Runnable::run);
        }
    }

    @TempDir static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("redelivery.documents.storage-dir", storageDir::toString);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private FakeSheetReader reader;
    @Autowired private DocumentReadingService readingService;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private ExtractionRepository extractionRepository;
    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;
    @Autowired private FindingRepository findingRepository;
    @Autowired private TransactionTemplate tx;

    private int uploads;

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            List<LlpStatusSheet> read = sheetRepository.findAll().stream().filter(sh -> sh.getExtractionId() != null).toList();
            for (LlpStatusSheet sheet : read) {
                List<LlpRecord> lines = recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId());
                lines.forEach(r -> limitRepository.deleteAll(limitRepository.findByLlpRecordId(r.getId())));
                recordRepository.deleteAll(lines);
                sheetRepository.delete(sheet);
            }
        });
        findingRepository.deleteAll();
        extractionRepository.deleteAll();
        documentRepository.deleteAll();
    }

    @Test
    void aCleanReadingBecomesASheetAwaitingReview() throws Exception {
        long id = upload();
        reader.answer(json(esn001Current()));

        mockMvc.perform(post("/api/documents/{id}/read", id))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.readingStatus").value("READING"));

        mockMvc.perform(get("/api/documents/{id}", id))
                .andExpect(jsonPath("$.readingStatus").value("READ"))
                .andExpect(jsonPath("$.errorMessage").doesNotExist());
        mockMvc.perform(get("/api/documents/{id}/extractions", id))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$[0].model").value("fake-model"))
                .andExpect(jsonPath("$[0].effort").value("high"))
                .andExpect(jsonPath("$[0].promptVersion").value("llp-status-sheet-v2"))
                .andExpect(jsonPath("$[0].inputTokens").value(2400))
                .andExpect(jsonPath("$[0].outputTokens").value(700))
                .andExpect(jsonPath("$[0].rawOutput").isNotEmpty());

        LlpStatusSheet sheet = readSheet();
        assertThat(sheet.getReviewStatus()).isEqualTo(SheetReviewStatus.AWAITING_REVIEW);
        assertThat(sheet.getSheetKind()).isEqualTo(SheetKind.CURRENT);   // from the uploader, not the AI
        assertThat(sheet.getDocumentId()).isEqualTo(id);
        assertThat(sheet.getAssetCsn()).isEqualTo(15650);
        assertThat(sheet.getAssetTsn()).isEqualByComparingTo("29890.25");
        List<LlpRecord> lines = recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId());
        assertThat(lines).extracting(LlpRecord::getPartNumber, LlpRecord::getSerialNumber,
                        LlpRecord::getValidationStatus, LlpRecord::getSourcePage, LlpRecord::getSourceLine)
                .containsExactly(
                        tuple("DEMO-FAN-D1", "SN-DEMO-001-1", ValidationStatus.VALID, 1, 1),
                        tuple("DEMO-HPC-S12", "SN-DEMO-001-2", ValidationStatus.VALID, 1, 2),
                        tuple("DEMO-HPT-D1", "SN-DEMO-777-3", ValidationStatus.VALID, 1, 3),
                        tuple("DEMO-LPT-D1", "SN-DEMO-001-4", ValidationStatus.VALID, 1, 4),
                        tuple("DEMO-LPT-SH", "SN-DEMO-001-5", ValidationStatus.VALID, 1, 5));
        assertThat(lines.get(0).getAiConfidence()).isEqualByComparingTo("0.98");
        assertThat(limitRepository.findByLlpRecordId(lines.get(0).getId())).singleElement()
                .satisfies(l -> assertThat(l.getRemainingStated()).isEqualByComparingTo("14350"));
    }

    @Test
    void theRulesIgnoreASheetUntilAPersonAcceptsIt() throws Exception {
        long id = upload();
        // A reading in which the replaced serial is back to the old one: if it were used, D1 would not fire
        reader.answer(json(withLine(esn001Current(), 3, l -> new ExtractedSheet.Line(l.page(), l.row(),
                l.partNumber(), "SN-DEMO-001-3", l.description(), l.module(), l.limits(), l.confidence(), l.note()))));
        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());

        mockMvc.perform(post("/api/aircraft/DEMO-9001/rules/run"))
                .andExpect(jsonPath("$.created").value(1));
        String flaggedSerial = tx.execute(s -> findingRepository.findAll().get(0).getCurrentLlpRecord().getSerialNumber());
        assertThat(findingRepository.count()).isEqualTo(1);
        assertThat(flaggedSerial).isEqualTo("SN-DEMO-777-3");   // from the accepted seed sheet, not the read one
    }

    @Test
    void uncertainLinesAreStoredButNeedReview() throws Exception {
        long id = upload();
        ExtractedSheet answer = withLine(withLine(esn001Current(), 2,
                        l -> note(l, "Remaining 14620 struck through, 12350 written by hand")),
                4, l -> confidence(l, 0.55));
        reader.answer(json(answer));

        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());

        List<LlpRecord> lines = recordRepository.findByStatusSheetIdOrderByIdAsc(readSheet().getId());
        assertThat(lines).extracting(LlpRecord::getValidationStatus).containsExactly(ValidationStatus.VALID,
                ValidationStatus.NEEDS_REVIEW, ValidationStatus.VALID, ValidationStatus.NEEDS_REVIEW, ValidationStatus.VALID);
        assertThat(lines.get(1).getValidationNote()).isEqualTo("Reader's note: Remaining 14620 struck through, 12350 written by hand");
        assertThat(lines.get(3).getValidationNote()).isEqualTo("Reader's confidence 0.55 is below 0.90");
    }

    @Test
    void aConfidentMisreadIsCaughtAgainstTheAcceptedSeedSheet() throws Exception {
        // The reader is sure (0.98) but read O for 0. Only the comparison with the accepted sheet catches it.
        long id = upload();
        reader.answer(json(withLine(esn001Current(), 1, l -> new Line(l.page(), l.row(), l.partNumber(),
                "SN-DEMO-0O1-1", l.description(), l.module(), l.limits(), l.confidence(), l.note()))));

        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());

        List<LlpRecord> lines = recordRepository.findByStatusSheetIdOrderByIdAsc(readSheet().getId());
        assertThat(lines).extracting(LlpRecord::getValidationStatus).containsExactly(ValidationStatus.NEEDS_REVIEW,
                ValidationStatus.VALID, ValidationStatus.VALID, ValidationStatus.VALID, ValidationStatus.VALID);
        // Two independent checks catch it: the accepted sheet, and the other serials on the same sheet
        assertThat(lines.get(0).getValidationNote()).isEqualTo("Serial SN-DEMO-0O1-1 differs from SN-DEMO-001-1 on "
                + "the accepted sheet of 2025-06-30 only by look-alike characters (O/0): likely misread; Serial "
                + "SN-DEMO-0O1-1 has a letter 'O' at position 10 where the other lines have a digit: possible "
                + "look-alike misread");
        assertThat(lines.get(0).getSerialNumber()).isEqualTo("SN-DEMO-0O1-1");   // stored as read, never corrected
    }

    @Test
    void aDocumentForAnotherEngineFailsAndCreatesNoSheet() throws Exception {
        long id = upload();
        Header h = esn001Current().header();
        reader.answer(json(withHeader(esn001Current(), new Header("ESN-DEMO-002", h.engineModel(), h.asOfDate(),
                h.engineTsn(), h.engineCsn(), h.thrustRating()))));

        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());

        mockMvc.perform(get("/api/documents/{id}", id))
                .andExpect(jsonPath("$.readingStatus").value("FAILED"))
                .andExpect(jsonPath("$.errorMessage").value(
                        "The document is for engine ESN-DEMO-002, not ESN-DEMO-001 (wrong file, or the serial was misread)"));
        // The AI call itself worked, so its output is kept for the record
        mockMvc.perform(get("/api/documents/{id}/extractions", id))
                .andExpect(jsonPath("$[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$[0].rawOutput").isNotEmpty());
        assertThat(sheetRepository.findAll()).noneMatch(s -> s.getExtractionId() != null);
    }

    @Test
    void aFailedCallIsRecordedAndTheDocumentCanBeReadAgain() throws Exception {
        long id = upload();
        reader.fail(new SheetReadingException("The model declined to read this document",
                new SheetReader.Result(null, "refusal", 1800, 0), null));

        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());

        mockMvc.perform(get("/api/documents/{id}", id))
                .andExpect(jsonPath("$.readingStatus").value("FAILED"))
                .andExpect(jsonPath("$.errorMessage").value("The model declined to read this document"));
        mockMvc.perform(get("/api/documents/{id}/extractions", id))
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].stopReason").value("refusal"))
                .andExpect(jsonPath("$[0].inputTokens").value(1800));

        reader.answer(json(esn001Current()));
        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());
        mockMvc.perform(get("/api/documents/{id}", id)).andExpect(jsonPath("$.readingStatus").value("READ"));
        mockMvc.perform(get("/api/documents/{id}/extractions", id)).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void outputThatIsNotJsonFailsTheDocumentButIsKeptExactly() throws Exception {
        long id = upload();
        reader.answer("{\"header\": ");

        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());

        mockMvc.perform(get("/api/documents/{id}", id))
                .andExpect(jsonPath("$.readingStatus").value("FAILED"))
                .andExpect(jsonPath("$.errorMessage").value("The AI output could not be read as a status sheet"));
        // The call itself worked: its broken answer is kept byte for byte for the audit
        mockMvc.perform(get("/api/documents/{id}/extractions", id))
                .andExpect(jsonPath("$[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$[0].rawOutput").value("{\"header\": "))
                .andExpect(jsonPath("$[0].outputTokens").value(700));
    }

    @Test
    void aDocumentIsReadOnlyOnce() throws Exception {
        long id = upload();
        reader.answer(json(esn001Current()));
        mockMvc.perform(post("/api/documents/{id}/read", id)).andExpect(status().isAccepted());
        int callsAfterFirstRead = reader.calls;

        mockMvc.perform(post("/api/documents/{id}/read", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Document " + id + " has already been read; its sheet is waiting for review"));
        assertThat(reader.calls).isEqualTo(callsAfterFirstRead);
        mockMvc.perform(post("/api/documents/999999/read")).andExpect(status().isNotFound());
    }

    @Test
    void aReadingInterruptedByARestartIsMarkedFailed() throws Exception {
        long id = upload();
        tx.executeWithoutResult(s -> documentRepository.findById(id).orElseThrow().markReading());

        readingService.failInterruptedReadings();

        Document doc = documentRepository.findById(id).orElseThrow();
        assertThat(doc.getReadingStatus()).isEqualTo(ReadingStatus.FAILED);
        assertThat(doc.getErrorMessage()).isEqualTo("Reading was interrupted by a restart; start it again");
        assertThat(extractionRepository.findByStatus(ExtractionStatus.RUNNING)).isEmpty();
    }

    // ---- helpers ----

    /** Uploads a distinct small "PDF" for ESN-DEMO-001 as its CURRENT sheet. The fake reader ignores the bytes. */
    private long upload() throws Exception {
        String assets = mockMvc.perform(get("/api/aircraft/DEMO-9001/assets")).andReturn().getResponse().getContentAsString();
        int engine = JsonPath.read(assets, "$[0].id");
        byte[] pdf = ("%PDF-1.4 synthetic " + (++uploads) + " " + System.nanoTime()).getBytes(StandardCharsets.US_ASCII);
        String body = mockMvc.perform(multipart("/api/assets/{id}/documents", engine)
                        .file(new MockMultipartFile("file", "ESN-DEMO-001-current.pdf", "application/pdf", pdf))
                        .param("sheetKind", "CURRENT"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private LlpStatusSheet readSheet() {
        return sheetRepository.findAll().stream().filter(s -> s.getExtractionId() != null)
                .reduce((a, b) -> { throw new AssertionError("More than one read sheet"); })
                .orElseThrow(() -> new AssertionError("No sheet was created"));
    }
}
