package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import org.junit.jupiter.api.Test;

class LlpPartMissingRuleTest {

    private final LlpPartMissingRule rule = new LlpPartMissingRule();

    @Test
    void firesWhenAnAcceptedPartIsNotOnTheCurrentSheet() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        LlpRecord gone = f.accepted("PN-2", "SN-2", "25000", "6200", "18800");
        f.current("PN-1", "SN-1", "20000", "7650", "12350");

        assertThat(rule.evaluate(f.compare())).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.WARNING);
            assertThat(hit.accepted()).isSameAs(gone);
            assertThat(hit.current()).isNull();
            assertThat(hit.message()).contains("PN-2", "SN-2");
        });
    }

    @Test
    void doesNotFireWhenEveryPartIsStillThere() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", "SN-1", "20000", "7650", "12350");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireForAPartWhoseSerialChanged() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-OLD", "20000", "6200", "13800");
        f.current("PN-1", "SN-NEW", "20000", "300", "19700");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireForANewPartOnTheCurrentSheet() {
        Fixture f = new Fixture();
        f.current("PN-9", "SN-9", "20000", "300", "19700");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWithoutAnAcceptedSheet() {
        Fixture f = new Fixture().withoutAcceptedSheet();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }
}
