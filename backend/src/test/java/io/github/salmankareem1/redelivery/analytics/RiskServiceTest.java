package io.github.salmankareem1.redelivery.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.rules.RulesEngine;
import io.github.salmankareem1.redelivery.rules.SheetCheck;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What counts, what is reported as missing, and the order. Each aircraft here has one engine with the same id. */
class RiskServiceTest {

    private final AircraftRepository aircraft = mock(AircraftRepository.class);
    private final AssetRepository assets = mock(AssetRepository.class);
    private final FindingRepository findings = mock(FindingRepository.class);
    private final RulesEngine engine = mock(RulesEngine.class);
    private final RiskService service = new RiskService(aircraft, assets, findings, engine, RiskScorerTest.POLICY,
            Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneOffset.UTC));
    private final List<Aircraft> all = new ArrayList<>();

    private void add(long id, String msn, String returnDate, SheetCheck check, Finding... saved) {
        Aircraft a = mock(Aircraft.class);
        when(a.getId()).thenReturn(id);
        when(a.getMsn()).thenReturn(msn);
        when(a.getScheduledRedeliveryDate()).thenReturn(LocalDate.parse(returnDate));
        all.add(a);
        when(aircraft.findAllByOrderByScheduledRedeliveryDateAsc()).thenReturn(all);
        when(findings.findByAircraftIdOrderByCreatedAtAsc(id)).thenReturn(List.of(saved));
        if (check == null) {
            when(assets.findByAircraftIdOrderByPositionAsc(id)).thenReturn(List.of());
            return;
        }
        Asset engineFitted = mock(Asset.class);
        when(engineFitted.getId()).thenReturn(id);
        when(engineFitted.getSerialNumber()).thenReturn("ESN-DEMO-" + id);
        when(assets.findByAircraftIdOrderByPositionAsc(id)).thenReturn(List.of(engineFitted));
        when(engine.check(id)).thenReturn(check);
    }

    private static Finding finding(Severity severity, String fingerprint) {
        return new Finding(null, null, null, null, "RULE", severity, "message", Map.of(), fingerprint);
    }

    private static SheetCheck both(String... fingerprints) {
        return new SheetCheck(true, true, Set.of(fingerprints));
    }

    @Test
    void findingsThatNoLongerApplyAreLeftOutAndCounted() {
        Finding dismissedOld = finding(Severity.CRITICAL, "old-2");
        dismissedOld.dismiss("test.reviewer", null, "Not real");
        add(1, "DEMO-1", "2029-01-01", both("now"), finding(Severity.WARNING, "now"),
                finding(Severity.CRITICAL, "old-1"), dismissedOld);

        AircraftRisk r = service.portfolio().get(0);

        assertThat(r.score()).isEqualByComparingTo("5");
        assertThat(r.outdatedFindings()).isEqualTo(1);   // the dismissed one is settled, so not mentioned
        assertThat(r.gaps()).isEmpty();
    }

    @Test
    void whatCouldNotBeAssessedIsReported() {
        add(1, "DEMO-1", "2027-02-01", new SheetCheck(false, false, Set.of()));
        add(2, "DEMO-2", "2027-02-02", new SheetCheck(true, false, Set.of()));
        add(3, "DEMO-3", "2027-02-03", both("a"));
        add(4, "DEMO-4", "2027-02-04", both("a", "b", "c"), finding(Severity.WARNING, "a"));
        add(5, "DEMO-5", "2027-02-05", null);
        add(6, "DEMO-6", "2027-02-06", both());

        assertThat(service.portfolio()).extracting(AircraftRisk::msn, AircraftRisk::gaps).containsExactly(
                org.assertj.core.groups.Tuple.tuple("DEMO-4",
                        List.of("ESN-DEMO-4: checks need running (2 discrepancies not raised yet)")),
                org.assertj.core.groups.Tuple.tuple("DEMO-1", List.of("ESN-DEMO-1: no accepted current sheet")),
                org.assertj.core.groups.Tuple.tuple("DEMO-2",
                        List.of("ESN-DEMO-2: no last accepted sheet to compare with")),
                org.assertj.core.groups.Tuple.tuple("DEMO-3",
                        List.of("ESN-DEMO-3: checks need running (1 discrepancy not raised yet)")),
                org.assertj.core.groups.Tuple.tuple("DEMO-5", List.of("No engines are recorded for this aircraft")),
                org.assertj.core.groups.Tuple.tuple("DEMO-6", List.of()));
    }

    @Test
    void theHighestScoreComesFirstThenUnassessedThenTheSoonestReturn() {
        add(1, "DEMO-1", "2029-01-01", both());
        add(2, "DEMO-2", "2029-06-01", new SheetCheck(false, false, Set.of()));
        add(3, "DEMO-3", "2030-01-01", both("a"), finding(Severity.WARNING, "a"));
        add(4, "DEMO-4", "2030-06-01", both("b"), finding(Severity.CRITICAL, "b"));
        add(5, "DEMO-5", "2028-06-01", both());

        assertThat(service.portfolio()).extracting(AircraftRisk::msn)
                .containsExactly("DEMO-4", "DEMO-3", "DEMO-2", "DEMO-5", "DEMO-1");
    }
}
