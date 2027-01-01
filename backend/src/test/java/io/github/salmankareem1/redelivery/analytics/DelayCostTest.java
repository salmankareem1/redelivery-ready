package io.github.salmankareem1.redelivery.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The amounts are made-up round numbers, not real lease figures. */
class DelayCostTest {

    private static DelayCost of(String rent, String other, String low, String expected, String high) {
        return DelayCost.of(new DelayCost.Request(number(rent), number(other), number(low), number(expected),
                number(high)));
    }

    private static BigDecimal number(String s) {
        return s == null ? null : new BigDecimal(s);
    }

    @Test
    void multipliesEachCaseByRentPlusOtherCosts() {
        DelayCost c = of("1000.10", "200.20", "10", "30", "90");

        assertThat(c.costPerDay()).isEqualByComparingTo("1200.30");
        assertThat(c.low().days()).isEqualTo(10);
        assertThat(c.low().cost()).isEqualByComparingTo("12003.00");
        assertThat(c.expected().cost()).isEqualByComparingTo("36009.00");
        assertThat(c.high().cost()).isEqualByComparingTo("108027.00");
    }

    @Test
    void theLimitsThemselvesAreAllowed() {
        assertThat(of("0", "5", "0", "0", "0").high().cost()).isZero();
        assertThat(of("1000000000", "0", "7", "7", "3650").high().cost()).isEqualByComparingTo("3650000000000");
        assertThat(of("100.500", "0", "1", "2.0", "1e1").high().days()).isEqualTo(10);
    }

    @ParameterizedTest
    @CsvSource(value = {
            ",5,1,2,3,Enter the daily rent",
            "5,,1,2,3,Enter the other daily costs",
            "5,5,,2,3,Enter the low number of days",
            "5,5,1,,3,Enter the expected number of days",
            "5,5,1,2,,Enter the high number of days",
            "-1,5,1,2,3,between 0 and 1000000000",
            "5,-1,1,2,3,between 0 and 1000000000",
            "1000000000.01,0,1,2,3,between 0 and 1000000000",
            "5.001,0,1,2,3,at most 2 decimals",
            "0,0,1,2,3,can't both be 0",
            "5,5,-1,2,3,whole numbers",
            "5,5,1,2.5,3,whole numbers",
            "5,5,1,2,3651,whole numbers",
            "5,5,3,2,4,must go up",
            "5,5,1,4,3,must go up"}, quoteCharacter = '"')
    void figuresThatMakeNoSenseAreRefusedWithAReason(String rent, String other, String low, String expected,
                                                     String high, String message) {
        assertThatThrownBy(() -> of(rent, other, low, expected, high))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(message);
    }
}
