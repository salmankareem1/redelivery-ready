package io.github.salmankareem1.redelivery.documents;

import java.time.Instant;

/**
 * A document as the API shows it. The storage path stays internal.
 *
 * @param sheetReviewStatus AWAITING_REVIEW, ACCEPTED or REJECTED for the latest sheet read from it; null if none
 */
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
        Instant uploadedAt,
        String sheetReviewStatus) {

    /** For a document no sheet has been read from, or whose latest sheet doesn't matter to the caller. */
    public static DocumentView of(Document d) {
        return of(d, null);
    }

    public static DocumentView of(Document d, String sheetReviewStatus) {
        return new DocumentView(d.getId(), d.getAsset().getId(), d.getAsset().getSerialNumber(),
                d.getDocumentType().name(), d.getSheetKind() == null ? null : d.getSheetKind().name(),
                d.getFileName(), d.getContentType(), d.getSizeBytes(), d.getSha256(), d.getReadingStatus().name(),
                d.getErrorMessage(), d.getUploadedAt(), sheetReviewStatus);
    }
}
