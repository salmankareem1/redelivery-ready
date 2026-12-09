package io.github.salmankareem1.redelivery.parts;

import java.math.BigDecimal;

/**
 * Calculated status of one life limit.
 *
 * @param limit                  the limit as stated on the sheet
 * @param state                  OK, EXPIRED or CANNOT_CALCULATE
 * @param used                   life used, as calculated (from the start date for calendar limits); null if unknown
 * @param remaining              limit minus used; negative means overrun; null if it can't be calculated
 * @param fractionRemaining      remaining / limit (e.g. 0.25 = 25% left); null if it can't be calculated
 * @param statedRemainingMatches whether the sheet's stated remaining agrees with the calculation;
 *                               null when the sheet states none or nothing could be calculated
 * @param note                   why it can't be calculated, or other detail for a reviewer; null if none
 */
public record LimitResult(
        LlpLimit limit,
        LimitState state,
        BigDecimal used,
        BigDecimal remaining,
        BigDecimal fractionRemaining,
        Boolean statedRemainingMatches,
        String note) {
}
