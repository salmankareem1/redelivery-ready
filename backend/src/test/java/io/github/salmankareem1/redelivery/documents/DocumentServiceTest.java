package io.github.salmankareem1.redelivery.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DocumentServiceTest {

    @Test
    void keepsOnlyTheLastPartOfAFileName() {
        assertThat(DocumentService.cleanFileName("C:\\fakepath\\sheet.pdf")).isEqualTo("sheet.pdf");
        assertThat(DocumentService.cleanFileName("../../etc/sheet.pdf")).isEqualTo("sheet.pdf");
        assertThat(DocumentService.cleanFileName("ESN-DEMO-001 current.pdf")).isEqualTo("ESN-DEMO-001 current.pdf");
    }

    @Test
    void removesControlCharactersAndLimitsTheLength() {
        assertThat(DocumentService.cleanFileName("she\u0000et\n.pdf")).isEqualTo("sheet.pdf");
        assertThat(DocumentService.cleanFileName("a".repeat(300) + ".pdf")).hasSize(DocumentService.MAX_FILE_NAME);
    }

    @Test
    void namesAFileWithoutANameUpload() {
        assertThat(DocumentService.cleanFileName(null)).isEqualTo("upload");
        assertThat(DocumentService.cleanFileName("  ")).isEqualTo("upload");
        assertThat(DocumentService.cleanFileName("folder/")).isEqualTo("upload");
    }
}
