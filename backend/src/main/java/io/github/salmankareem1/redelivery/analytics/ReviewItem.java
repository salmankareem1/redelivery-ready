package io.github.salmankareem1.redelivery.analytics;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One thing waiting for a person's decision.
 *
 * @param id         the finding's or the sheet's id, depending on {@code kind}
 * @param urgency    points x how close the return is, the same scale as the aircraft's priority score
 * @param severity   findings only, like ruleCode and partNumber
 * @param sheetKind  sheets only, like sheetDate and documentId
 */
public record ReviewItem(Kind kind, Long id, String msn, String assetSerialNumber, LocalDate scheduledRedeliveryDate,
                         long daysToReturn, BigDecimal urgency,
                         Severity severity, String ruleCode, String partNumber,
                         SheetKind sheetKind, LocalDate sheetDate, Long documentId) {

    /** SHEET comes first on purpose: accepting a sheet can replace the findings from the older one. */
    public enum Kind {
        SHEET, FINDING
    }
}
