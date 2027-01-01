package io.github.salmankareem1.redelivery.documents.review;

import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** A sheet read from a document, as the reviewer sees it: every value as read, with the checks' notes per line. */
public record SheetView(Long id, Long documentId, String assetSerialNumber, String sheetKind, LocalDate asOfDate,
                        BigDecimal assetTsn, Integer assetCsn, String thrustRating, String reviewStatus,
                        String reviewedBy, Instant reviewedAt, String reviewNote, List<LineView> lines) {

    /** {@code note} says why the line needs checking; null when {@code validationStatus} is VALID. */
    public record LineView(Long id, String partNumber, String serialNumber, String description, String module,
                           Integer page, Integer row, BigDecimal confidence, String validationStatus, String note,
                           List<LimitView> limits) {
    }

    public record LimitView(String unit, BigDecimal limit, BigDecimal used, BigDecimal remaining,
                            LocalDate startDate) {
    }

    static SheetView of(LlpStatusSheet s, List<LlpRecord> lines, Map<Long, List<LlpLimit>> limitsByLine) {
        return new SheetView(s.getId(), s.getDocumentId(), s.getAsset().getSerialNumber(), s.getSheetKind().name(),
                s.getAsOfDate(), s.getAssetTsn(), s.getAssetCsn(), s.getThrustRating(), s.getReviewStatus().name(),
                s.getReviewedBy(), s.getReviewedAt(), s.getReviewNote(),
                lines.stream().map(l -> new LineView(l.getId(), l.getPartNumber(), l.getSerialNumber(),
                        l.getDescription(), l.getModule(), l.getSourcePage(), l.getSourceLine(), l.getAiConfidence(),
                        l.getValidationStatus().name(), l.getValidationNote(),
                        limitsByLine.getOrDefault(l.getId(), List.of()).stream().map(x -> new LimitView(
                                x.getLimitUnit().name(), x.getLimitValue(), x.getUsedValue(),
                                x.getRemainingStated(), x.getStartDate())).toList())).toList());
    }
}
