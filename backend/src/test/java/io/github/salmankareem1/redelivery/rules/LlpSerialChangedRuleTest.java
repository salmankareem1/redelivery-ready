package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.util.List;
import org.junit.jupiter.api.Test;

class LlpSerialChangedRuleTest {

    private final LlpSerialChangedRule rule = new LlpSerialChangedRule();

    @Test
    void firesWhenTheSamePartNumberHasADifferentSerial() {
        Fixture f = new Fixture();
        LlpRecord a = f.accepted("DEMO-HPT-D1", "SN-OLD", "20000", "6200", "13800");
        LlpRecord c = f.current("DEMO-HPT-D1", "SN-NEW", "20000", "7650", "12350");

        List<RuleHit> hits = rule.evaluate(f.compare());

        assertThat(hits).singleElement().satisfies(hit -> {
            assertThat(hit.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(hit.current()).isSameAs(c);
            assertThat(hit.accepted()).isSameAs(a);
            assertThat(hit.message()).contains("SN-NEW", "SN-OLD", "removal record for SN-OLD",
                    "installation record with release to service for SN-NEW", "8130-3", "EASA Form 1",
                    "proven from actual records", "Back-to-birth");
            assertThat(hit.evidence())
                    .containsEntry("currentSerialNumber", "SN-NEW")
                    .containsEntry("acceptedSerialNumber", "SN-OLD");
        });
    }

    @Test
    void doesNotFireWhenTheSerialIsUnchanged() {
        Fixture f = new Fixture();
        f.accepted("DEMO-HPT-D1", "SN-1", "20000", "6200", "13800");
        f.current("DEMO-HPT-D1", "SN-1", "20000", "7650", "12350");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenTheMatchIsAmbiguous() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-A", "20000", "6200", "13800");
        f.accepted("PN-1", "SN-B", "20000", "6200", "13800");
        f.current("PN-1", "SN-C", "20000", "100", "19900");
        f.current("PN-1", "SN-D", "20000", "100", "19900");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }

    @Test
    void doesNotFireWhenASerialIsNotStated() {
        Fixture f = new Fixture();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        f.current("PN-1", null, "20000", "7650", "12350");

        assertThat(rule.evaluate(f.compare())).isEmpty();
    }
}
