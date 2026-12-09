package io.github.salmankareem1.redelivery.documents;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.AssetType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

@RepositoryTest
class DocumentRepositoryTest {

    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

    @Autowired private TestEntityManager em;
    @Autowired private AssetRepository assetRepository;
    @Autowired private DocumentRepository documentRepository;

    private Asset engine;

    @BeforeEach
    void setUp() {
        engine = assetRepository.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
    }

    @Test
    void newDocumentStartsUploadedWithAnUploadTime() {
        Document doc = documentRepository.saveAndFlush(statusSheet("sheet.pdf", HASH_A));
        em.clear();

        Document reloaded = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(reloaded.getReadingStatus()).isEqualTo(ReadingStatus.UPLOADED);
        assertThat(reloaded.getUploadedAt()).isNotNull();
        assertThat(reloaded.getErrorMessage()).isNull();
    }

    @Test
    void failedReadingKeepsTheErrorMessage() {
        Document doc = documentRepository.saveAndFlush(statusSheet("scan.pdf", HASH_A));
        doc.markReading();
        doc.markFailed("Page 2 is unreadable");
        documentRepository.saveAndFlush(doc);
        em.clear();

        Document reloaded = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(reloaded.getReadingStatus()).isEqualTo(ReadingStatus.FAILED);
        assertThat(reloaded.getErrorMessage()).isEqualTo("Page 2 is unreadable");
        assertThat(documentRepository.findByReadingStatus(ReadingStatus.FAILED))
                .extracting(Document::getId).containsExactly(doc.getId());
    }

    @Test
    void successfulReadingClearsAnEarlierError() {
        Document doc = documentRepository.saveAndFlush(statusSheet("scan.pdf", HASH_A));
        doc.markFailed("Timeout");
        doc.markRead();

        assertThat(doc.getReadingStatus()).isEqualTo(ReadingStatus.READ);
        assertThat(doc.getErrorMessage()).isNull();
    }

    @Test
    void sameFileUploadedTwiceIsStoredAndFoundByHash() {
        documentRepository.save(statusSheet("sheet.pdf", HASH_A));
        documentRepository.save(statusSheet("sheet-copy.pdf", HASH_A));
        documentRepository.saveAndFlush(statusSheet("other.pdf", HASH_B));

        assertThat(documentRepository.findBySha256(HASH_A))
                .extracting(Document::getFileName)
                .containsExactlyInAnyOrder("sheet.pdf", "sheet-copy.pdf");
    }

    @Test
    void findsNoDocumentForAnUnknownHash() {
        documentRepository.saveAndFlush(statusSheet("sheet.pdf", HASH_A));

        assertThat(documentRepository.findBySha256(HASH_B)).isEmpty();
    }

    @Test
    void listsAnAssetsDocuments() {
        documentRepository.saveAndFlush(statusSheet("sheet.pdf", HASH_A));

        assertThat(documentRepository.findByAssetIdOrderByUploadedAtDesc(engine.getId()))
                .extracting(Document::getFileName).containsExactly("sheet.pdf");
    }

    private Document statusSheet(String fileName, String sha256) {
        return new Document(engine, DocumentType.LLP_STATUS_SHEET, fileName, "application/pdf",
                sha256, "uploads/" + fileName);
    }
}
