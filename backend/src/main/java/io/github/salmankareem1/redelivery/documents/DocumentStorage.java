package io.github.salmankareem1.redelivery.documents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Keeps uploaded files on local disk, named by their SHA-256 ({@code ab/abcd...ef.pdf}). The uploader's file name
 * is never used in a path. The folder comes from {@code DOCUMENT_STORAGE_DIR} and is not part of the repository.
 */
@Component
public class DocumentStorage {

    /** File kinds the reader accepts, recognised by their first bytes rather than the name or the browser's claim. */
    public enum FileKind {
        PDF("application/pdf", "pdf"),
        JPEG("image/jpeg", "jpg"),
        PNG("image/png", "png");

        private final String contentType;
        private final String extension;

        FileKind(String contentType, String extension) {
            this.contentType = contentType;
            this.extension = extension;
        }

        public String contentType() { return contentType; }

        public static Optional<FileKind> ofContentType(String contentType) {
            for (FileKind kind : values()) {
                if (kind.contentType.equals(contentType)) {
                    return Optional.of(kind);
                }
            }
            return Optional.empty();
        }
        public String extension() { return extension; }
    }

    public record StoredFile(String sha256, String storagePath, FileKind kind, long sizeBytes) {
    }

    private final Path root;

    public DocumentStorage(@Value("${redelivery.documents.storage-dir}") Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public static Optional<FileKind> detect(byte[] bytes) {
        if (startsWith(bytes, '%', 'P', 'D', 'F', '-')) {
            return Optional.of(FileKind.PDF);
        }
        if (startsWith(bytes, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(FileKind.JPEG);
        }
        if (startsWith(bytes, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return Optional.of(FileKind.PNG);
        }
        return Optional.empty();
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in Java", e);
        }
    }

    /**
     * Writes the file if it isn't stored yet. Written to a temporary file first and then moved into place,
     * so a half-written file never appears under its final name.
     */
    public StoredFile store(byte[] bytes, FileKind kind) {
        String sha = sha256(bytes);
        String relative = sha.substring(0, 2) + "/" + sha + "." + kind.extension();
        Path target = resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            if (!Files.exists(target)) {
                Path temp = Files.createTempFile(target.getParent(), "upload-", ".part");
                try {
                    Files.write(temp, bytes);
                    move(temp, target);
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store the uploaded file", e);
        }
        return new StoredFile(sha, relative, kind, bytes.length);
    }

    public byte[] read(String storagePath) {
        try {
            return Files.readAllBytes(resolve(storagePath));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read stored file " + storagePath, e);
        }
    }

    /** The absolute path of a stored file; refuses anything that would point outside the storage folder. */
    public Path resolve(String storagePath) {
        Path path = root.resolve(storagePath).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Storage path points outside the storage folder: " + storagePath);
        }
        return path;
    }

    private static void move(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
