package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import org.junit.jupiter.api.Test;

class LlpCyclesDecreasedRuleTest {

    private final LlpCyclesDecreasedRule rule = new LlpCyclesDecreasedRule();

    @Test
    void firesWhenAPartsCyclesUsedWentDown() {
        Fixture f = new Fixture();
        LlpRecord a = f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        LlpRecord c = f.current("PN-1", "SN-1", "20000", "6000", "14000");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.current()).isSameAs(c);
            assertThat(hit.accepted()).isSameAs(a);
            assertThat(hit.key()).isEqualTo("PART_CYCLES");
            assertThat(hit.message()).contains("6200", "6000");
        });
    }

    @Test
    void firesWhenTheEngineCsnWentDown() {
        Fixture f = new Fixture(14200, 14100);

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.key()).isEqualTo("ASSET_CSN");
            assertThat(hit.current()).isNull();
            assertThat(hit.accepted()).isNull();
            assertThat(hit.message()).contains("14200", "14100");
        });
    }

    @Test
    void doesNotFireWhenCyclesWentUp() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7650", "12350");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenCyclesStayedTheSame() {
        // E.g. an engine in storage between the two sheets.
        Fixture f = new Fixture(14200, 14200);
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "6200", "13800");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireForAReplacedPartWithFewerCycles() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-OLD", "20000", "6200", "13800");
        f.current("PN-1", "SN-NEW", "20000", "300", "19700");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenAFigureIsNotStated() {
        Fixture f = new Fixture(14200, null);
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", null, "14000");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWithoutAnAcceptedSheet() {
        Fixture f = new Fixture(14200, 100).withoutAcceptedSheet();
        f.current("PN-1", "SN-1", "20000", "100", "19900");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }
}
