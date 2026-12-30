package io.github.salmankareem1.redelivery.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.salmankareem1.redelivery.TestcontainersConfiguration;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Uploading status sheets through the real application, database and a temporary storage folder. */
@SpringBootTest(properties = "redelivery.documents.max-bytes=4096")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DocumentUploadApiTest {

    @TempDir static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("redelivery.documents.storage-dir", storageDir::toString);
    }

    private static final byte[] PDF = "%PDF-1.4\nSYNTHETIC TEST DOCUMENT\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F'};

    @Autowired private MockMvc mockMvc;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private LlpStatusSheetRepository sheetRepository;

    private int engine1;

    @BeforeEach
    void findEngine() throws Exception {
        String assets = mockMvc.perform(get("/api/aircraft/DEMO-9001/assets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].position").value("ENG1"))
                .andExpect(jsonPath("$[0].serialNumber").value("ESN-DEMO-001"))
                .andExpect(jsonPath("$[0].assetType").value("ENGINE"))
                .andReturn().getResponse().getContentAsString();
        engine1 = JsonPath.read(assets, "$[0].id");
    }

    @AfterEach
    void deleteDocuments() {
        documentRepository.deleteAll();
    }

    @Test
    void uploadsAStatusSheetAndStoresTheFile() throws Exception {
        long sheetsBefore = sheetRepository.count();

        String body = upload(engine1, "CURRENT", file("ESN-DEMO-001-current.pdf", "application/pdf", PDF))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/documents/")))
                .andExpect(jsonPath("$.assetSerialNumber").value("ESN-DEMO-001"))
                .andExpect(jsonPath("$.documentType").value("LLP_STATUS_SHEET"))
                .andExpect(jsonPath("$.sheetKind").value("CURRENT"))
                .andExpect(jsonPath("$.fileName").value("ESN-DEMO-001-current.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.sizeBytes").value(PDF.length))
                .andExpect(jsonPath("$.sha256").value(DocumentStorage.sha256(PDF)))
                .andExpect(jsonPath("$.readingStatus").value("UPLOADED"))
                .andExpect(jsonPath("$.storagePath").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");

        Document saved = documentRepository.findById((long) id).orElseThrow();
        assertThat(Files.readAllBytes(storageDir.resolve(saved.getStoragePath()))).isEqualTo(PDF);

        mockMvc.perform(get("/api/assets/{id}/documents", engine1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id));
        mockMvc.perform(get("/api/documents/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("ESN-DEMO-001-current.pdf"));

        // Uploading only stores the file: nothing is read, and no sheet is created yet
        assertThat(sheetRepository.count()).isEqualTo(sheetsBefore);
    }

    @Test
    void theSameFileCannotBeUploadedTwice() throws Exception {
        String body = upload(engine1, "CURRENT", file("a.pdf", "application/pdf", PDF))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");

        upload(engine1, "LAST_ACCEPTED", file("renamed.pdf", "application/pdf", PDF))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This file was already uploaded as document " + id
                        + " for ESN-DEMO-001"));
        assertThat(documentRepository.count()).isEqualTo(1);
    }

    @Test
    void theFileTypeComesFromItsContentNotItsNameOrHeader() throws Exception {
        upload(engine1, "CURRENT", file("C:\\fakepath\\looks-like.pdf", "application/pdf", JPEG))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.fileName").value("looks-like.pdf"));
    }

    @Test
    void refusesFilesThatCannotBeRead() throws Exception {
        upload(engine1, "CURRENT", file("sheet.csv", "text/csv", "Part,Serial".getBytes(StandardCharsets.US_ASCII)))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("Only PDF, JPEG and PNG files can be read"));
        upload(engine1, "CURRENT", file("empty.pdf", "application/pdf", new byte[0]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The file is empty"));
        byte[] big = new byte[5000];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        upload(engine1, "CURRENT", file("big.pdf", "application/pdf", big))
                .andExpect(status().isPayloadTooLarge());
        assertThat(documentRepository.count()).isZero();
    }

    @Test
    void refusesUploadsWithoutAKnownAssetOrSheetKind() throws Exception {
        upload(999_999, "CURRENT", file("a.pdf", "application/pdf", PDF))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No asset with id 999999"));
        mockMvc.perform(multipart("/api/assets/{id}/documents", engine1).file(file("a.pdf", "application/pdf", PDF)))
                .andExpect(status().isBadRequest());
        upload(engine1, "LATEST", file("a.pdf", "application/pdf", PDF))
                .andExpect(status().isBadRequest());
        assertThat(documentRepository.count()).isZero();
    }

    @Test
    void unknownAircraftAssetsOrDocumentsAreNotFound() throws Exception {
        mockMvc.perform(get("/api/aircraft/0000/assets")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/assets/999999/documents")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/documents/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No document with id 999999"));
    }

    @Test
    void readingIsTurnedOffUnlessEnabled() throws Exception {
        String body = upload(engine1, "CURRENT", file("a.pdf", "application/pdf", PDF))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");

        mockMvc.perform(post("/api/documents/{id}/read", id))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(containsString("REDELIVERY_AI_ENABLED=true")));
        mockMvc.perform(get("/api/documents/{id}", id)).andExpect(jsonPath("$.readingStatus").value("UPLOADED"));
    }

    private ResultActions upload(int assetId, String sheetKind, MockMultipartFile file) throws Exception {
        return mockMvc.perform(multipart("/api/assets/{id}/documents", assetId).file(file).param("sheetKind", sheetKind));
    }

    private static MockMultipartFile file(String name, String contentType, byte[] bytes) {
        return new MockMultipartFile("file", name, contentType, bytes);
    }
}
