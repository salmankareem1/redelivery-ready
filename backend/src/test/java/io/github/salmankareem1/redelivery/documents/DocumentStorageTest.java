package io.github.salmankareem1.redelivery.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;
import io.github.salmankareem1.redelivery.documents.DocumentStorage.StoredFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DocumentStorageTest {

    @TempDir Path root;

    @Test
    void recognisesFilesByTheirFirstBytes() {
        assertThat(DocumentStorage.detect("%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII))).contains(FileKind.PDF);
        assertThat(DocumentStorage.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00})).contains(FileKind.JPEG);
        assertThat(DocumentStorage.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0}))
                .contains(FileKind.PNG);
    }

    @Test
    void doesNotRecogniseOtherFilesOrTooShortOnes() {
        assertThat(DocumentStorage.detect("Part,Serial\nDEMO-1,SN-1".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(DocumentStorage.detect("PK\u0003\u0004".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
        assertThat(DocumentStorage.detect("%PDF".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(DocumentStorage.detect(new byte[0])).isEmpty();
    }

    @Test
    void storesTheFileUnderItsHash() throws Exception {
        byte[] bytes = "%PDF-1.4 synthetic".getBytes(StandardCharsets.US_ASCII);
        DocumentStorage storage = new DocumentStorage(root);

        StoredFile stored = storage.store(bytes, FileKind.PDF);

        String sha = DocumentStorage.sha256(bytes);
        assertThat(stored.sha256()).isEqualTo(sha).hasSize(64);
        assertThat(stored.storagePath()).isEqualTo(sha.substring(0, 2) + "/" + sha + ".pdf");
        assertThat(stored.sizeBytes()).isEqualTo(bytes.length);
        assertThat(Files.readAllBytes(root.resolve(stored.storagePath()))).isEqualTo(bytes);
        assertThat(storage.read(stored.storagePath())).isEqualTo(bytes);
        // No temporary files left behind
        try (var files = Files.list(root.resolve(sha.substring(0, 2)))) {
            assertThat(files).hasSize(1);
        }
    }

    @Test
    void storingTheSameFileTwiceKeepsOneCopy() throws Exception {
        byte[] bytes = "%PDF-1.4 same".getBytes(StandardCharsets.US_ASCII);
        DocumentStorage storage = new DocumentStorage(root);

        StoredFile first = storage.store(bytes, FileKind.PDF);
        StoredFile second = storage.store(bytes, FileKind.PDF);

        assertThat(second).isEqualTo(first);
        try (var files = Files.list(root.resolve(first.sha256().substring(0, 2)))) {
            assertThat(files).hasSize(1);
        }
    }

    @Test
    void refusesPathsOutsideTheStorageFolder() {
        DocumentStorage storage = new DocumentStorage(root);

        assertThatThrownBy(() -> storage.resolve("../outside.pdf")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.resolve("ab/../../outside.pdf")).isInstanceOf(IllegalArgumentException.class);
        assertThat(storage.resolve("ab/file.pdf")).startsWithRaw(root.toAbsolutePath().normalize());
    }
}
