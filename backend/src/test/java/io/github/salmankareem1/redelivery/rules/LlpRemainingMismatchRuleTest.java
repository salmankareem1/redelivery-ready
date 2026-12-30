package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class LlpRemainingMismatchRuleTest {

    private final LlpRemainingMismatchRule rule = new LlpRemainingMismatchRule();

    @Test
    void overstatedRemainingIsCritical() {
        // Planted D2: stated 12,020, but 25,000 - 13,980 = 11,020.
        Fixture f = new Fixture();
        LlpRecord c = f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "12020");

        List<RuleHit> hits = rule.evaluate(f.compare());

        assertThat(hits).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.current()).isSameAs(c);
            assertThat(hit.accepted()).isNull();
            assertThat(hit.key()).isEqualTo("CYCLES");
            assertThat(hit.message()).contains("12020", "11020", "overstated");
            assertThat(hit.evidence())
                    .containsEntry("remainingStated", BigDecimal.valueOf(12020).toBigInteger())
                    .containsEntry("remainingCalculated", BigDecimal.valueOf(11020).toBigInteger())
                    .containsEntry("direction", "OVERSTATED");
        });
    }

    @Test
    void messageShowsNumbersAsPeopleWriteThem() {
        // The database returns NUMERIC(12,2), e.g. 12020.00; the message should say 12020.
        Fixture f = new Fixture();
        f.current("DEMO-LPT-D1", "SN-1", "25000.00", "13980.00", "12020.00");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> assertThat(hit.message())
                .contains("states 12020 cycles remaining", "limit 25000 minus used 13980 is 11020")
                .doesNotContain(".00"));
    }

    @Test
    void saysProRatingMayExplainItWithoutChangingTheSeverity() {
        Fixture f = new Fixture();   // same thrust rating on both sheets
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "12020");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.message()).contains("mixed thrust-rating history", "pro-rated")
                    .doesNotContain("changed between the sheets");
            assertThat(hit.evidence()).containsEntry("thrustRatingChanged", false)
                    .containsEntry("currentThrustRating", "DEMO-27K");
        });
    }

    @Test
    void saysExplicitlyWhenTheThrustRatingChangedBetweenTheSheets() {
        Fixture f = new Fixture(14200, 15650, "DEMO-27K", "DEMO-24K");
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "12020");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.message()).contains("thrust rating changed between the sheets (DEMO-27K to DEMO-24K)",
                    "engine shop manual");
            assertThat(hit.evidence()).containsEntry("thrustRatingChanged", true)
                    .containsEntry("acceptedThrustRating", "DEMO-27K")
                    .containsEntry("currentThrustRating", "DEMO-24K");
        });
    }

    @Test
    void doesNotClaimARatingChangeWhenARatingIsNotStated() {
        Fixture f = new Fixture(14200, 15650, null, "DEMO-24K");
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "12020");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.message()).doesNotContain("changed between the sheets");
            assertThat(hit.evidence()).containsEntry("thrustRatingChanged", false)
                    .doesNotContainKey("acceptedThrustRating");
        });
    }

    @Test
    void aRatingChangeAloneDoesNotFire() {
        // Pro-rating is only mentioned on a mismatch; a correct sheet with a rating change raises nothing.
        Fixture f = new Fixture(14200, 15650, "DEMO-27K", "DEMO-24K");
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "11020");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void understatedRemainingIsAWarning() {
        Fixture f = new Fixture();
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "10020");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.WARNING);
            assertThat(hit.message()).contains("understated");
        });
    }

    @Test
    void doesNotFireWhenTheArithmeticIsRight() {
        Fixture f = new Fixture();
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "11020");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenNoRemainingIsStated() {
        Fixture f = new Fixture();
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", null);

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenItCannotBeCalculated() {
        Fixture f = new Fixture();
        f.current("DEMO-LPT-D1", "SN-1", "25000", null, "11020");   // used not stated

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotCheckTheAcceptedSheet() {
        Fixture f = new Fixture();
        f.accepted("DEMO-LPT-D1", "SN-1", "25000", "12600", "99999");
        f.current("DEMO-LPT-D1", "SN-1", "25000", "13980", "11020");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void checksEachLimitOfALineSeparately() {
        Fixture f = new Fixture();
        LlpRecord c = f.current("PN-1", "SN-1", "25000", "13980", "11020");   // cycles right
        f.limit(c, LimitUnit.HOURS, "40000", "21000", "20000", null);            // hours overstated by 1,000

        assertThat(rule.evaluate(f.compare())).singleElement()
                .satisfies(hit -> assertThat(hit.key()).isEqualTo("HOURS"));
    }
}
