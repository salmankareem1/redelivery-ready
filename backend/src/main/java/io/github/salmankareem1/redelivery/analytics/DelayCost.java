package io.github.salmankareem1.redelivery.analytics;

import java.math.BigDecimal;

/**
 * What a late return would cost, from figures the user enters: days of delay x (daily rent + other daily costs).
 * It predicts nothing: the days and the amounts are the user's own assumptions. Nothing is stored.
 */
public record DelayCost(BigDecimal costPerDay, Case low, Case expected, Case high) {

    private static final BigDecimal MAX_DAYS = BigDecimal.valueOf(3_650);
    private static final BigDecimal MAX_AMOUNT = BigDecimal.valueOf(1_000_000_000);

    public record Case(int days, BigDecimal cost) {
    }

    /** Days are decimals here only so that 1.5 is refused instead of being cut to 1. */
    public record Request(BigDecimal dailyRent, BigDecimal otherDailyCosts,
                          BigDecimal lowDays, BigDecimal expectedDays, BigDecimal highDays) {
    }

    /** @throws IllegalArgumentException with a message for the user when a figure is missing or makes no sense */
    static DelayCost of(Request r) {
        BigDecimal perDay = amount(r.dailyRent(), "the daily rent")
                .add(amount(r.otherDailyCosts(), "the other daily costs (0 if there are none)"));
        int low = days(r.lowDays(), "low");
        int expected = days(r.expectedDays(), "expected");
        int high = days(r.highDays(), "high");
        require(perDay.signum() > 0, "The rent and the other costs can't both be 0");
        require(low <= expected && expected <= high, "The days must go up from low to expected to high");
        return new DelayCost(perDay, at(low, perDay), at(expected, perDay), at(high, perDay));
    }

    private static Case at(int days, BigDecimal perDay) {
        return new Case(days, perDay.multiply(BigDecimal.valueOf(days)));
    }

    private static BigDecimal amount(BigDecimal value, String name) {
        require(value != null, "Enter " + name);
        require(value.signum() >= 0 && value.compareTo(MAX_AMOUNT) <= 0,
                "Amounts must be between 0 and " + MAX_AMOUNT.toPlainString());
        require(value.stripTrailingZeros().scale() <= 2, "Amounts can have at most 2 decimals");
        return value.setScale(2);
    }

    private static int days(BigDecimal value, String name) {
        require(value != null, "Enter the " + name + " number of days");
        require(value.signum() >= 0 && value.compareTo(MAX_DAYS) <= 0 && value.stripTrailingZeros().scale() <= 0,
                "Days must be whole numbers between 0 and " + MAX_DAYS);
        return value.intValueExact();
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
}
