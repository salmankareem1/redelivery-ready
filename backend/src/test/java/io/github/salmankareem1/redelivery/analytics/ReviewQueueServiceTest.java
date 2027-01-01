package io.github.salmankareem1.redelivery.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.findings.FindingStatus;
import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetReviewStatus;
import io.github.salmankareem1.redelivery.rules.RulesEngine;
import io.github.salmankareem1.redelivery.rules.SheetCheck;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The order of the list and what belongs on it. Each aircraft has one engine with the same id. */
class ReviewQueueServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);

    private final AircraftRepository aircraft = mock(AircraftRepository.class);
    private final AssetRepository assets = mock(AssetRepository.class);
    private final FindingRepository findings = mock(FindingRepository.class);
    private final LlpStatusSheetRepository sheets = mock(LlpStatusSheetRepository.class);
    private final RulesEngine engine = mock(RulesEngine.class);
    private final ReviewQueueService service = new ReviewQueueService(aircraft, assets, findings, sheets, engine,
            RiskScorerTest.POLICY, Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneOffset.UTC));
    private final List<Aircraft> all = new ArrayList<>();
    private final List<LlpStatusSheet> waiting = new ArrayList<>();

    private Asset add(long id, long daysToReturn, Finding... open) {
        Aircraft a = mock(Aircraft.class);
        when(a.getId()).thenReturn(id);
        when(a.getMsn()).thenReturn("DEMO-" + id);
        when(a.getScheduledRedeliveryDate()).thenReturn(TODAY.plusDays(daysToReturn));
        all.add(a);
        when(aircraft.findAllByOrderByScheduledRedeliveryDateAsc()).thenReturn(all);
        Asset fitted = mock(Asset.class);
        when(fitted.getId()).thenReturn(id);
        when(fitted.getAircraft()).thenReturn(a);
        when(assets.findByAircraftIdOrderByPositionAsc(id)).thenReturn(List.of(fitted));
        when(findings.findByAircraftIdAndStatusOrderByCreatedAtAsc(id, FindingStatus.OPEN)).thenReturn(List.of(open));
        Set<String> applying = Set.copyOf(Arrays.stream(open).map(Finding::getFingerprint)
                .filter(f -> !f.startsWith("old")).toList());
        when(engine.check(id)).thenReturn(new SheetCheck(true, true, applying));
        return fitted;
    }

    private static Finding finding(long id, Severity severity, String fingerprint) {
        Finding f = mock(Finding.class);
        when(f.getId()).thenReturn(id);
        when(f.getSeverity()).thenReturn(severity);
        when(f.getFingerprint()).thenReturn(fingerprint);
        return f;
    }

    private void waitingSheet(long id, Asset asset) {
        LlpStatusSheet s = mock(LlpStatusSheet.class);
        when(s.getId()).thenReturn(id);
        when(s.getAsset()).thenReturn(asset);
        waiting.add(s);
        when(sheets.findByReviewStatusOrderByIdAsc(SheetReviewStatus.AWAITING_REVIEW)).thenReturn(waiting);
    }

    private List<String> order() {
        return service.queue().stream().map(i -> i.kind() + " " + i.id()).toList();
    }

    @Test
    void theMostUrgentComesFirstWhateverTheAircraftOrKind() {
        // 20x1=20, 5x1=5 | 5x3=15 | 20x2=40 (sheet) | 20x1.5=30
        add(1, 1000, finding(11, Severity.WARNING, "a"), finding(12, Severity.CRITICAL, "b"));
        add(2, 30, finding(21, Severity.WARNING, "c"));
        waitingSheet(31, add(3, 180));
        add(4, 300, finding(41, Severity.CRITICAL, "d"));

        assertThat(order()).containsExactly("SHEET 31", "FINDING 41", "FINDING 12", "FINDING 21", "FINDING 11");
        assertThat(service.queue()).extracting(i -> i.urgency().intValue()).containsExactly(40, 30, 20, 15, 5);
    }

    @Test
    void amongEqualsASheetComesFirstThenTheSoonestReturn() {
        add(1, 170, finding(11, Severity.CRITICAL, "a"));
        add(2, 160, finding(22, Severity.CRITICAL, "b"), finding(21, Severity.CRITICAL, "c"));
        waitingSheet(31, add(3, 180));

        assertThat(order()).containsExactly("SHEET 31", "FINDING 21", "FINDING 22", "FINDING 11");
    }

    @Test
    void aFindingFromAnOlderSheetNeedsNoDecision() {
        add(1, 30, finding(11, Severity.CRITICAL, "old"), finding(12, Severity.INFO, "a"));

        assertThat(order()).containsExactly("FINDING 12");   // INFO scores 0 but is still to be decided
    }

    @Test
    void aSheetForAnEngineOnNoAircraftIsLeftOut() {
        waitingSheet(1, mock(Asset.class));

        assertThat(service.queue()).isEmpty();
    }
}
