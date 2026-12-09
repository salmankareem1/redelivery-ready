package io.github.salmankareem1.redelivery.parts;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Unit tests: no database, no Spring. Each behaviour has a case where it should NOT happen. */
class RemainingLifeCalculatorTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 11, 30);

    private final RemainingLifeCalculator calculator = new RemainingLifeCalculator();

    @Nested
    class OneLimit {

        @Test
        void remainingIsLimitMinusUsed() {
            LimitResult r = one(cycles("20000", "7650", "12350"));

            assertThat(r.state()).isEqualTo(LimitState.OK);
            assertThat(r.used()).isEqualByComparingTo("7650");
            assertThat(r.remaining()).isEqualByComparingTo("12350");
            assertThat(r.fractionRemaining()).isEqualByComparingTo("0.6175");
            assertThat(r.note()).isNull();
        }

        @Test
        void hoursKeepTheirDecimals() {
            LimitResult r = one(limit(LimitUnit.HOURS, "30000", "12345.75", "17654.25", null));

            assertThat(r.remaining()).isEqualByComparingTo("17654.25");
            assertThat(r.statedRemainingMatches()).isTrue();
        }
    }

    @Nested
    class StatedRemaining {

        @Test
        void matchesWhenTheSheetsArithmeticIsRight() {
            assertThat(one(cycles("25000", "13980", "11020")).statedRemainingMatches()).isTrue();
        }

        @Test
        void doesNotMatchWhenTheSheetsArithmeticIsWrong() {
            // The planted discrepancy D2: stated 12,020, calculated 11,020.
            LimitResult r = one(cycles("25000", "13980", "12020"));

            assertThat(r.statedRemainingMatches()).isFalse();
            assertThat(r.remaining()).isEqualByComparingTo("11020");   // the calculation wins, not the sheet
        }

        @Test
        void hasNoCycleTolerance() {
            assertThat(one(cycles("25000", "13980", "11021")).statedRemainingMatches()).isFalse();
        }

        @Test
        void isUnknownWhenTheSheetStatesNone() {
            // null = "not stated", which is different from "stated and wrong"
            assertThat(one(cycles("25000", "13980", null)).statedRemainingMatches()).isNull();
        }
    }

    @Nested
    class Expiry {

        @Test
        void expiredWhenUsedExceedsTheLimit() {
            LimitResult r = one(cycles("20000", "20150", null));

            assertThat(r.state()).isEqualTo(LimitState.EXPIRED);
            assertThat(r.remaining()).isEqualByComparingTo("-150");
        }

        @Test
        void expiredWhenExactlyAtTheLimit() {
            assertThat(one(cycles("20000", "20000", null)).state()).isEqualTo(LimitState.EXPIRED);
        }

        @Test
        void notExpiredWithOneCycleLeft() {
            assertThat(one(cycles("20000", "19999", null)).state()).isEqualTo(LimitState.OK);
        }
    }

    @Nested
    class CannotCalculate {

        @Test
        void whenUsedIsNotStated() {
            LimitResult r = one(cycles("20000", null, "5000"));

            assertThat(r.state()).isEqualTo(LimitState.CANNOT_CALCULATE);
            assertThat(r.remaining()).isNull();
            assertThat(r.statedRemainingMatches()).isNull();   // nothing to compare against; never trust the sheet
            assertThat(r.note()).contains("not stated");
        }

        @Test
        void whenUsedIsNegative() {
            LimitResult r = one(cycles("20000", "-5", null));

            assertThat(r.state()).isEqualTo(LimitState.CANNOT_CALCULATE);
            assertThat(r.note()).contains("negative");
        }

        @Test
        void whenTheLimitIsZero() {
            assertThat(one(cycles("0", "100", null)).state()).isEqualTo(LimitState.CANNOT_CALCULATE);
        }

        @Test
        void notWhenUsedIsZero() {
            // A brand-new part (0 used) is valid, not "missing".
            LimitResult r = one(cycles("20000", "0", "20000"));

            assertThat(r.state()).isEqualTo(LimitState.OK);
            assertThat(r.fractionRemaining()).isEqualByComparingTo("1");
        }
    }

    @Nested
    class CalendarLimits {

        @Test
        void daysUsedAreCountedFromTheStartDateToTheSheetDate() {
            // 2024-11-30 -> 2026-11-30 is 730 days (2025 and 2026 are not leap years).
            LimitResult r = one(calendar("3650", LocalDate.of(2024, 11, 30), null, null));

            assertThat(r.used()).isEqualByComparingTo("730");
            assertThat(r.remaining()).isEqualByComparingTo("2920");
        }

        @Test
        void leapDayIsCounted() {
            // 2024-02-28 -> 2024-03-01 crosses 29 February: 2 days.
            LimitResult r = calculator.calculate(calendar("100", LocalDate.of(2024, 2, 28), null, null),
                    LocalDate.of(2024, 3, 1));

            assertThat(r.used()).isEqualByComparingTo("2");
        }

        @Test
        void statedRemainingOneDayOffStillMatches() {
            assertThat(one(calendar("3650", LocalDate.of(2024, 11, 30), null, "2921")).statedRemainingMatches()).isTrue();
        }

        @Test
        void statedRemainingTwoDaysOffDoesNotMatch() {
            assertThat(one(calendar("3650", LocalDate.of(2024, 11, 30), null, "2922")).statedRemainingMatches()).isFalse();
        }

        @Test
        void withoutAStartDateTheStatedDaysUsedAreUsed() {
            LimitResult r = one(calendar("3650", null, "1000", null));

            assertThat(r.used()).isEqualByComparingTo("1000");
            assertThat(r.remaining()).isEqualByComparingTo("2650");
        }

        @Test
        void cannotCalculateWhenTheSheetIsDatedBeforeTheStartDate() {
            LimitResult r = one(calendar("3650", LocalDate.of(2027, 1, 1), null, null));

            assertThat(r.state()).isEqualTo(LimitState.CANNOT_CALCULATE);
            assertThat(r.note()).contains("before the limit's start date");
        }
    }

    @Nested
    class LimitingLimit {

        @Test
        void aSingleLimitIsTheLimitingOneAndExact() {
            RemainingLife life = calculator.calculate(List.of(cycles("20000", "5000", null)), AS_OF);

            assertThat(life.limiting()).map(r -> r.limit().getLimitUnit()).contains(LimitUnit.CYCLES);
            assertThat(life.approximate()).isFalse();
            assertThat(life.complete()).isTrue();
        }

        @Test
        void withMixedUnitsTheLowestPercentageLeftWins() {
            // Cycles: 50% left (10,000 cycles). Calendar: 10% left (365 days). Calendar is limiting.
            RemainingLife life = calculator.calculate(List.of(
                    cycles("20000", "10000", null),
                    calendar("3650", null, "3285", null)), AS_OF);

            assertThat(life.limiting()).map(r -> r.limit().getLimitUnit()).contains(LimitUnit.CALENDAR_DAYS);
            assertThat(life.approximate()).isTrue();
        }

        @Test
        void withMixedUnitsASmallerNumberIsNotAutomaticallyLimiting() {
            // Calendar has fewer units left (1,825 days vs 2,000 cycles) but more life by percentage (50% vs 10%).
            RemainingLife life = calculator.calculate(List.of(
                    cycles("20000", "18000", null),
                    calendar("3650", null, "1825", null)), AS_OF);

            assertThat(life.limiting()).map(r -> r.limit().getLimitUnit()).contains(LimitUnit.CYCLES);
        }

        @Test
        void anExpiredLimitIsAlwaysLimiting() {
            RemainingLife life = calculator.calculate(List.of(
                    cycles("20000", "1000", null),
                    calendar("3650", null, "3700", null)), AS_OF);

            assertThat(life.limiting()).map(LimitResult::state).contains(LimitState.EXPIRED);
        }

        @Test
        void isIncompleteWhenOneLimitCannotBeCalculated() {
            RemainingLife life = calculator.calculate(List.of(
                    cycles("20000", "5000", null),
                    calendar("3650", null, null, null)), AS_OF);

            assertThat(life.limiting()).map(r -> r.limit().getLimitUnit()).contains(LimitUnit.CYCLES);
            assertThat(life.complete()).isFalse();
            assertThat(life.approximate()).isFalse();   // only one limit could be compared
        }

        @Test
        void hasNoLimitingLimitWhenNothingCanBeCalculated() {
            RemainingLife life = calculator.calculate(List.of(cycles("20000", null, null)), AS_OF);

            assertThat(life.limiting()).isEmpty();
            assertThat(life.complete()).isFalse();
        }

        @Test
        void aLineWithNoLimitsIsIncomplete() {
            RemainingLife life = calculator.calculate(List.of(), AS_OF);

            assertThat(life.limiting()).isEmpty();
            assertThat(life.complete()).isFalse();
        }
    }

    // ---------------------------------------------------------------- helpers

    private LimitResult one(LlpLimit limit) {
        return calculator.calculate(limit, AS_OF);
    }

    private static LlpLimit cycles(String limit, String used, String stated) {
        return limit(LimitUnit.CYCLES, limit, used, stated, null);
    }

    private static LlpLimit calendar(String limitDays, LocalDate start, String usedDays, String stated) {
        return limit(LimitUnit.CALENDAR_DAYS, limitDays, usedDays, stated, start);
    }

    private static LlpLimit limit(LimitUnit unit, String limit, String used, String stated, LocalDate start) {
        return new LlpLimit(null, unit, dec(limit), dec(used), dec(stated), start);
    }

    private static BigDecimal dec(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
