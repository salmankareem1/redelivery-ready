package io.github.salmankareem1.redelivery.documents;

import java.time.Instant;

/** A document as the API shows it. The storage path stays internal. */
public record DocumentView(
        Long id,
        Long assetId,
        String assetSerialNumber,
        String documentType,
        String sheetKind,
        String fileName,
        String contentType,
        Long sizeBytes,
        String sha256,
        String readingStatus,
        String errorMessage,
        Instant uploadedAt) {

    public static DocumentView of(Document d) {
        return new DocumentView(d.getId(), d.getAsset().getId(), d.getAsset().getSerialNumber(),
                d.getDocumentType().name(), d.getSheetKind() == null ? null : d.getSheetKind().name(),
                d.getFileName(), d.getContentType(), d.getSizeBytes(), d.getSha256(), d.getReadingStatus().name(),
                d.getErrorMessage(), d.getUploadedAt());
    }
}
