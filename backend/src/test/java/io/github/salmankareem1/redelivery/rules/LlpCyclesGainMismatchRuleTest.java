package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.findings.Severity;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Engine CSN in the fixture: 14,200 then 15,650, so the engine gained 1,450 cycles. */
class LlpCyclesGainMismatchRuleTest {

    private final LlpCyclesGainMismatchRule rule = new LlpCyclesGainMismatchRule();

    @Test
    void partGainedFewerCyclesThanTheEngineIsAWarning() {
        // Like planted D3: the part gained 1,150 while the engine gained 1,450.
        Fixture f = new Fixture();
        f.accepted("DEMO-HPC-S12", "SN-1", "20000", "6200", "13800");
        f.current("DEMO-HPC-S12", "SN-1", "20000", "7350", "12650");

        List<RuleHit> hits = rule.evaluate(f.compare());

        assertThat(hits).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.WARNING);
            assertThat(hit.message()).contains("gained 1150", "engine gained 1450", "can be legitimate");
            assertThat(hit.evidence()).containsKeys("engineCyclesGained", "partCyclesGained")
                    .containsEntry("direction", "PART_GAINED_FEWER");
        });
    }

    @Test
    void partGainedMoreCyclesThanTheEngineIsCritical() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7700", "12300");   // +1,500 vs engine +1,450

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.message()).contains("gained 1500", "engine gained 1450", "certified records correction");
            assertThat(hit.evidence()).containsEntry("direction", "PART_GAINED_MORE");
        });
    }

    @Test
    void oneCycleTooManyIsAlreadyCritical() {
        // Zero tolerance on raw cycles (Q17).
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7651", "12349");

        assertThat(rule.evaluate(f.compare())).singleElement()
                .satisfies(hit -> assertThat(hit.severity()).isEqualTo(Severity.CRITICAL));
    }

    @Test
    void oneCycleTooFewIsAWarning() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7649", "12351");

        assertThat(rule.evaluate(f.compare())).singleElement()
                .satisfies(hit -> assertThat(hit.severity()).isEqualTo(Severity.WARNING));
    }

    @Test
    void doesNotFireWhenTheGainsAreEqual() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7650", "12350");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenTheEngineCsnIsNotStated() {
        Fixture f = new Fixture(14200, null);
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7350", "12650");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenThePartsCyclesUsedIsNotStated() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", null, "12650");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireForAReplacedPart() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-OLD", "20000", "6200", "13800");
        f.current("PN-1", "SN-NEW", "20000", "300", "19700");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void leavesDecreasedCyclesToTheCriticalRule() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "6000", "14000");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWithoutAnAcceptedSheet() {
        Fixture f = new Fixture().withoutAcceptedSheet();
        f.current("PN-1", "SN-1", "20000", "7350", "12650");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }
}
