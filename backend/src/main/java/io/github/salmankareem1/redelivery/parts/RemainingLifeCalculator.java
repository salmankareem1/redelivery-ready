package io.github.salmankareem1.redelivery.parts;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Calculates the remaining life of an LLP line from its limits, as of the status sheet's date.
 *
 * <p>Code decides, never the document: the sheet's own "remaining" figure is only compared with
 * the calculation, never used in its place. Nothing is guessed: missing or invalid values give
 * {@link LimitState#CANNOT_CALCULATE} for a human to review.
 *
 * <p>Stateless and free of database access, so it can be unit-tested directly.
 */
public class RemainingLifeCalculator {

    /** Fraction precision, e.g. 0.123457. */
    private static final int FRACTION_SCALE = 6;

    /**
     * Allowed difference between stated and calculated remaining life, per unit.
     * Zero for cycles, hours and landings: the stated values come from the same sheet, so any
     * difference is an arithmetic error. One day for calendar limits, because day-counting conventions
     * differ (whether the start day counts). This is an assumption, see docs/data-model-research.md.
     */
    private static BigDecimal tolerance(LimitUnit unit) {
        return unit == LimitUnit.CALENDAR_DAYS ? BigDecimal.ONE : BigDecimal.ZERO;
    }

    public RemainingLife calculate(List<LlpLimit> limits, LocalDate asOfDate) {
        List<LimitResult> results = limits.stream()
                .sorted(Comparator.comparing(LlpLimit::getLimitUnit))   // stable, predictable order
                .map(limit -> calculate(limit, asOfDate))
                .toList();

        List<LimitResult> calculated = results.stream()
                .filter(r -> r.state() != LimitState.CANNOT_CALCULATE)
                .toList();

        // At most one limit per unit (database rule), so more than one calculated limit means mixed units.
        Optional<LimitResult> limiting = calculated.stream()
                .min(Comparator.comparing(LimitResult::fractionRemaining));
        boolean approximate = calculated.size() > 1;
        boolean complete = !results.isEmpty() && calculated.size() == results.size();

        return new RemainingLife(results, limiting, approximate, complete);
    }

    LimitResult calculate(LlpLimit limit, LocalDate asOfDate) {
        BigDecimal limitValue = limit.getLimitValue();
        if (limitValue == null || limitValue.signum() <= 0) {
            return cannotCalculate(limit, "Life limit is missing, zero or negative");
        }

        BigDecimal used;
        if (limit.getLimitUnit() == LimitUnit.CALENDAR_DAYS && limit.getStartDate() != null) {
            if (asOfDate == null) {
                return cannotCalculate(limit, "Sheet has no as-of date to count calendar days to");
            }
            if (asOfDate.isBefore(limit.getStartDate())) {
                return cannotCalculate(limit, "Sheet date " + asOfDate + " is before the limit's start date "
                        + limit.getStartDate());
            }
            used = BigDecimal.valueOf(ChronoUnit.DAYS.between(limit.getStartDate(), asOfDate));
        } else {
            used = limit.getUsedValue();
            if (used == null) {
                return cannotCalculate(limit, "Life used is not stated");
            }
            if (used.signum() < 0) {
                return cannotCalculate(limit, "Life used is negative: " + used.toPlainString());
            }
        }

        BigDecimal remaining = limitValue.subtract(used);
        BigDecimal fraction = remaining.divide(limitValue, FRACTION_SCALE, RoundingMode.HALF_UP);
        LimitState state = remaining.signum() > 0 ? LimitState.OK : LimitState.EXPIRED;
        Boolean matches = limit.getRemainingStated() == null
                ? null
                : limit.getRemainingStated().subtract(remaining).abs().compareTo(tolerance(limit.getLimitUnit())) <= 0;

        return new LimitResult(limit, state, used, remaining, fraction, matches, null);
    }

    private static LimitResult cannotCalculate(LlpLimit limit, String note) {
        return new LimitResult(limit, LimitState.CANNOT_CALCULATE, null, null, null, null, note);
    }
}
