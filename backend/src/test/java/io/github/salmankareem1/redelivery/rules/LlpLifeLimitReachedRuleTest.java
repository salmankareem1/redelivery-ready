package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import org.junit.jupiter.api.Test;

class LlpLifeLimitReachedRuleTest {

    private final LlpLifeLimitReachedRule rule = new LlpLifeLimitReachedRule();

    @Test
    void firesWhenUsedExceedsTheLimit() {
        Fixture f = new Fixture();
        LlpRecord c = f.current("PN-1", "SN-1", "20000", "20150", "-150");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.current()).isSameAs(c);
            assertThat(hit.key()).isEqualTo("CYCLES");
            assertThat(hit.message()).contains("20150", "20000");
        });
    }

    @Test
    void firesWhenUsedExactlyEqualsTheLimit() {
        Fixture f = new Fixture();
        f.current("PN-1", "SN-1", "20000", "20000", "0");

        assertThat(rule.evaluate(f.compare())).hasSize(1);
    }

    @Test
    void usesTheCalculationNotTheSheetsStatedRemaining() {
        // The sheet claims 500 left, but used = limit.
        Fixture f = new Fixture();
        f.current("PN-1", "SN-1", "20000", "20000", "500");

        assertThat(rule.evaluate(f.compare())).hasSize(1);
    }

    @Test
    void firesForAnExpiredCalendarLimit() {
        Fixture f = new Fixture();
        LlpRecord c = f.current("PN-1", "SN-1", "20000", "7650", "12350");
        f.limit(c, LimitUnit.CALENDAR_DAYS, "3650", null, null, Fixture.CURRENT_DATE.minusYears(11));

        assertThat(rule.evaluate(f.compare())).singleElement()
                .satisfies(hit -> assertThat(hit.key()).isEqualTo("CALENDAR_DAYS"));
    }

    @Test
    void doesNotFireWhileOneCycleRemains() {
        Fixture f = new Fixture();
        f.current("PN-1", "SN-1", "20000", "19999", "1");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenTheLimitCannotBeCalculated() {
        Fixture f = new Fixture();
        f.current("PN-1", "SN-1", "20000", null, "0");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotCheckTheAcceptedSheet() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-OLD", "20000", "20000", "0");   // was expired, then replaced
        f.current("PN-1", "SN-NEW", "20000", "0", "20000");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }
}
