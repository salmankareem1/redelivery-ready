package io.github.salmankareem1.redelivery.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One aircraft on the portfolio page.
 *
 * @param reasons          how the score was reached, in order
 * @param gaps             what is missing from the assessment; if not empty, the real priority may be higher
 * @param outdatedFindings open or confirmed findings left out because they don't apply to the latest sheets
 */
public record AircraftRisk(String msn, String model, String lessee, LocalDate scheduledRedeliveryDate,
                           long daysToReturn, BigDecimal score, RiskLevel level, List<String> reasons,
                           List<String> gaps, int outdatedFindings) {
}
