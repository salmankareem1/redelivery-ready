package io.github.salmankareem1.redelivery.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.util.List;
import org.junit.jupiter.api.Test;

class LineMatcherTest {

    @Test
    void pairsSamePartNumberAndSerial() {
        Fixture f = new Fixture();
        LlpRecord a = f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        LlpRecord c = f.current("PN-1", "SN-1", "20000", "7650", "12350");

        assertThat(f.compare().pairs()).containsExactly(new LinePair(c, a));
    }

    @Test
    void pairsALoneSwapOfTheSamePartNumber() {
        Fixture f = new Fixture();
        LlpRecord a = f.accepted("PN-1", "SN-OLD", "20000", "6200", "13800");
        LlpRecord c = f.current("PN-1", "SN-NEW", "20000", "100", "19900");

        List<LinePair> pairs = f.compare().pairs();
        assertThat(pairs).containsExactly(new LinePair(c, a));
        assertThat(pairs.get(0).serialChanged()).isTrue();
    }

    @Test
    void doesNotGuessWhenTwoLinesShareAPartNumber() {
        // Two blades sets of the same part number, both serials changed: which replaced which is unknown.
        Fixture f = new Fixture();
        LlpRecord a1 = f.accepted("PN-1", "SN-A", "20000", "6200", "13800");
        LlpRecord a2 = f.accepted("PN-1", "SN-B", "20000", "6200", "13800");
        LlpRecord c1 = f.current("PN-1", "SN-C", "20000", "100", "19900");
        LlpRecord c2 = f.current("PN-1", "SN-D", "20000", "100", "19900");

        assertThat(f.compare().pairs()).containsExactly(
                new LinePair(c1, null), new LinePair(c2, null),
                new LinePair(null, a1), new LinePair(null, a2));
    }

    @Test
    void exactMatchesAreTakenFirstSoTheRestCanStillPair() {
        Fixture f = new Fixture();
        LlpRecord a1 = f.accepted("PN-1", "SN-A", "20000", "6200", "13800");
        LlpRecord a2 = f.accepted("PN-1", "SN-B", "20000", "6200", "13800");
        LlpRecord c1 = f.current("PN-1", "SN-A", "20000", "7650", "12350");
        LlpRecord c2 = f.current("PN-1", "SN-X", "20000", "100", "19900");

        assertThat(f.compare().pairs()).containsExactly(new LinePair(c1, a1), new LinePair(c2, a2));
    }

    @Test
    void neverPairsLinesWithoutAPartNumber() {
        Fixture f = new Fixture();
        LlpRecord a = f.accepted(null, "SN-1", "20000", "6200", "13800");
        LlpRecord c = f.current(null, "SN-1", "20000", "7650", "12350");

        assertThat(f.compare().pairs()).containsExactly(new LinePair(c, null), new LinePair(null, a));
    }

    @Test
    void withoutAnAcceptedSheetEveryCurrentLineIsUnpaired() {
        Fixture f = new Fixture().withoutAcceptedSheet();
        f.accepted("PN-1", "SN-1", "20000", "6200", "13800");
        LlpRecord c = f.current("PN-1", "SN-1", "20000", "7650", "12350");

        assertThat(f.compare().pairs()).containsExactly(new LinePair(c, null));
    }
}
