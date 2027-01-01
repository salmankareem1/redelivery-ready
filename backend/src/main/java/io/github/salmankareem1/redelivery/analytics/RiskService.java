package io.github.salmankareem1.redelivery.analytics;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.analytics.RiskScorer.Outstanding;
import io.github.salmankareem1.redelivery.analytics.RiskScorer.Score;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.findings.FindingStatus;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.rules.RulesEngine;
import io.github.salmankareem1.redelivery.rules.SheetCheck;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scores every aircraft from its saved findings. Only findings that still apply to the latest accepted sheets
 * count, and anything that couldn't be assessed is reported as a gap, so "unknown" never looks like "safe".
 * Calculated on request; nothing is saved.
 */
@Service
public class RiskService {

    private final AircraftRepository aircraft;
    private final AssetRepository assets;
    private final FindingRepository findings;
    private final RulesEngine engine;
    private final RiskScorer scorer;
    private final Clock clock;

    public RiskService(AircraftRepository aircraft, AssetRepository assets, FindingRepository findings,
                       RulesEngine engine, RiskPolicy policy, Clock clock) {
        this.aircraft = aircraft;
        this.assets = assets;
        this.findings = findings;
        this.engine = engine;
        this.scorer = new RiskScorer(policy);
        this.clock = clock;
    }

    /** Highest score first; among equals, those not fully assessed first, then the soonest return. */
    @Transactional(readOnly = true)
    public List<AircraftRisk> portfolio() {
        LocalDate today = LocalDate.now(clock);
        return aircraft.findAllByOrderByScheduledRedeliveryDateAsc().stream()
                .map(a -> assess(a, today))
                .sorted(Comparator.comparing(AircraftRisk::score).reversed()
                        .thenComparing(r -> r.gaps().isEmpty())
                        .thenComparing(AircraftRisk::scheduledRedeliveryDate)
                        .thenComparing(AircraftRisk::msn))
                .toList();
    }

    private AircraftRisk assess(Aircraft a, LocalDate today) {
        List<Finding> saved = findings.findByAircraftIdOrderByCreatedAtAsc(a.getId());
        Set<String> savedFingerprints = saved.stream().map(Finding::getFingerprint).collect(Collectors.toSet());
        Set<String> stillApply = new HashSet<>();
        List<String> gaps = new ArrayList<>();

        List<Asset> fitted = assets.findByAircraftIdOrderByPositionAsc(a.getId());
        if (fitted.isEmpty()) {
            gaps.add("No engines are recorded for this aircraft");
        }
        for (Asset asset : fitted) {
            SheetCheck check = engine.check(asset.getId());
            stillApply.addAll(check.fingerprints());
            if (!check.hasCurrentSheet()) {
                gaps.add(asset.getSerialNumber() + ": no accepted current sheet");
            } else if (!check.hasAcceptedSheet()) {
                gaps.add(asset.getSerialNumber() + ": no last accepted sheet to compare with");
            }
            long notRaised = check.fingerprints().stream().filter(f -> !savedFingerprints.contains(f)).count();
            if (notRaised > 0) {
                gaps.add(asset.getSerialNumber() + ": checks need running ("
                        + (notRaised == 1 ? "1 discrepancy" : notRaised + " discrepancies") + " not raised yet)");
            }
        }

        List<Finding> undismissed = saved.stream().filter(f -> f.getStatus() != FindingStatus.DISMISSED).toList();
        List<Outstanding> counted = undismissed.stream().filter(f -> stillApply.contains(f.getFingerprint()))
                .map(f -> new Outstanding(f.getSeverity(), f.getStatus())).toList();
        Score s = scorer.score(counted, today, a.getScheduledRedeliveryDate());
        return new AircraftRisk(a.getMsn(), a.getModel(), a.getLessee(), a.getScheduledRedeliveryDate(),
                s.daysToReturn(), s.score(), s.level(), s.reasons(), List.copyOf(gaps),
                undismissed.size() - counted.size());
    }
}
