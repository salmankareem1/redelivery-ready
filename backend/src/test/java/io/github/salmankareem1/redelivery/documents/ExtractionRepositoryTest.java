package io.github.salmankareem1.redelivery.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.AssetType;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

@RepositoryTest
class ExtractionRepositoryTest {

    @Autowired private ExtractionRepository extractions;
    @Autowired private AssetRepository assets;
    @Autowired private TestEntityManager em;

    @Test
    void keepsTheRawAiOutputExactlyAndTheUsage() {
        Document doc = document("a");
        Extraction extraction = extractions.save(new Extraction(doc, "test-model", "high", "llp-sheet-v1"));
        // Key order and spacing as the model wrote them: nothing may be reformatted
        String raw = "{\"lines\": [],   \"header\": {\"engineSerialNumber\": \"ESN-DEMO-001\"}}\n";
        extraction.succeeded(raw, "end_turn", 2100, 640);
        em.flush();
        em.clear();

        Extraction read = extractions.findByDocumentIdOrderByStartedAtDesc(doc.getId()).get(0);
        assertThat(read.getStatus()).isEqualTo(ExtractionStatus.SUCCEEDED);
        assertThat(read.getRawOutput()).isEqualTo(raw);
        assertThat(read.getInputTokens()).isEqualTo(2100);
        assertThat(read.getOutputTokens()).isEqualTo(640);
        assertThat(read.getStartedAt()).isNotNull();
        assertThat(read.getFinishedAt()).isNotNull();
    }

    @Test
    void aFailedExtractionKeepsTheReason() {
        Extraction extraction = extractions.save(new Extraction(document("b"), "test-model", null, "llp-sheet-v1"));
        extraction.failed("The model declined the request", null, "refusal", 1800, 0);
        em.flush();

        assertThat(extraction.getStatus()).isEqualTo(ExtractionStatus.FAILED);
        assertThat(extraction.getErrorMessage()).isEqualTo("The model declined the request");
    }

    @Test
    void outputThatIsNotJsonIsKeptToo() {
        Extraction extraction = extractions.save(new Extraction(document("d"), "test-model", null, "llp-sheet-v1"));
        extraction.succeeded("Sorry, the page is blank.", "end_turn", 900, 12);
        em.flush();
        em.clear();

        assertThat(extractions.findById(extraction.getId()).orElseThrow().getRawOutput())
                .isEqualTo("Sorry, the page is blank.");
    }

    @Test
    void anExtractionFinishesOnlyOnce() {
        Extraction extraction = new Extraction(document("c"), "test-model", null, "llp-sheet-v1");
        extraction.succeeded("{}", "end_turn", 1, 1);

        assertThatThrownBy(() -> extraction.failed("late", null, null, null, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> extraction.succeeded("{}", "end_turn", 1, 1))
                .isInstanceOf(IllegalStateException.class);
    }

    private Document document(String seed) {
        Asset asset = assets.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
        return em.persist(Document.llpStatusSheet(asset, SheetKind.CURRENT, "x.pdf", "application/pdf",
                seed.repeat(64), "xx/" + seed + ".pdf", 10));
    }
}
