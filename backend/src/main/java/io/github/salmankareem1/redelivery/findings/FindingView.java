package io.github.salmankareem1.redelivery.findings;

import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

/**
 * A finding as the API returns it. Built from the entity inside a transaction, so the JSON never
 * depends on lazy loading, and the entity can change without changing the API.
 */
public record FindingView(
        Long id,
        String ruleCode,
        Severity severity,
        FindingStatus status,
        String message,
        String aircraftMsn,
        String assetSerialNumber,
        String assetPosition,
        LineView current,
        LineView accepted,
        Map<String, Object> evidence,
        Instant createdAt,
        String reviewedBy,
        String reviewerRole,
        Instant reviewedAt,
        String reviewNote) {

    /** The LLP line a finding points at, on one sheet. */
    public record LineView(Long id, String partNumber, String serialNumber, String module, LocalDate sheetDate) {

        static LineView of(LlpRecord line) {
            return line == null ? null : new LineView(line.getId(), line.getPartNumber(), line.getSerialNumber(),
                    line.getModule(), line.getStatusSheet().getAsOfDate());
        }
    }

    static FindingView of(Finding f) {
        Asset asset = f.getAsset();
        return new FindingView(f.getId(), f.getRuleCode(), f.getSeverity(), f.getStatus(), f.getMessage(),
                f.getAircraft().getMsn(),
                asset == null ? null : asset.getSerialNumber(),
                asset == null || asset.getPosition() == null ? null : asset.getPosition().name(),
                LineView.of(f.getCurrentLlpRecord()), LineView.of(f.getAcceptedLlpRecord()),
                f.getEvidence(), f.getCreatedAt(),
                f.getReviewedBy(), f.getReviewerRole(), f.getReviewedAt(), f.getReviewNote());
    }
}
