package io.github.salmankareem1.redelivery.analytics;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.findings.FindingStatus;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetReviewStatus;
import io.github.salmankareem1.redelivery.rules.RulesEngine;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a person should review first, across all aircraft: sheets waiting for review and open findings that still
 * apply to the latest accepted sheets. It only orders the work; it never decides anything and saves nothing.
 */
@Service
public class ReviewQueueService {

    private static final Comparator<ReviewItem> MOST_URGENT_FIRST = Comparator.comparing(ReviewItem::urgency).reversed()
            .thenComparing(ReviewItem::kind)
            .thenComparing(ReviewItem::scheduledRedeliveryDate)
            .thenComparing(ReviewItem::msn)
            .thenComparing(ReviewItem::id);

    private final AircraftRepository aircraft;
    private final AssetRepository assets;
    private final FindingRepository findings;
    private final LlpStatusSheetRepository sheets;
    private final RulesEngine engine;
    private final RiskPolicy policy;
    private final Clock clock;

    public ReviewQueueService(AircraftRepository aircraft, AssetRepository assets, FindingRepository findings,
                              LlpStatusSheetRepository sheets, RulesEngine engine, RiskPolicy policy, Clock clock) {
        this.aircraft = aircraft;
        this.assets = assets;
        this.findings = findings;
        this.sheets = sheets;
        this.engine = engine;
        this.policy = policy;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ReviewItem> queue() {
        LocalDate today = LocalDate.now(clock);
        List<ReviewItem> items = new ArrayList<>();
        for (LlpStatusSheet s : sheets.findByReviewStatusOrderByIdAsc(SheetReviewStatus.AWAITING_REVIEW)) {
            if (s.getAsset().getAircraft() != null) {   // an engine on no aircraft has no return date to rank by
                items.add(sheet(s, today));
            }
        }
        for (Aircraft a : aircraft.findAllByOrderByScheduledRedeliveryDateAsc()) {
            List<Finding> open = findings.findByAircraftIdAndStatusOrderByCreatedAtAsc(a.getId(), FindingStatus.OPEN);
            if (open.isEmpty()) {
                continue;
            }
            Set<String> stillApply = assets.findByAircraftIdOrderByPositionAsc(a.getId()).stream()
                    .flatMap(asset -> engine.check(asset.getId()).fingerprints().stream())
                    .collect(Collectors.toSet());
            open.stream().filter(f -> stillApply.contains(f.getFingerprint()))
                    .forEach(f -> items.add(finding(f, a, today)));
        }
        return items.stream().sorted(MOST_URGENT_FIRST).toList();
    }

    private ReviewItem sheet(LlpStatusSheet s, LocalDate today) {
        Aircraft a = s.getAsset().getAircraft();
        long days = days(a, today);
        return new ReviewItem(ReviewItem.Kind.SHEET, s.getId(), a.getMsn(), s.getAsset().getSerialNumber(),
                a.getScheduledRedeliveryDate(), days, urgency(policy.sheetWaiting(), days),
                null, null, null, s.getSheetKind(), s.getAsOfDate(), s.getDocumentId());
    }

    private ReviewItem finding(Finding f, Aircraft a, LocalDate today) {
        long days = days(a, today);
        LlpRecord line = f.getCurrentLlpRecord() != null ? f.getCurrentLlpRecord() : f.getAcceptedLlpRecord();
        return new ReviewItem(ReviewItem.Kind.FINDING, f.getId(), a.getMsn(),
                f.getAsset() == null ? null : f.getAsset().getSerialNumber(),
                a.getScheduledRedeliveryDate(), days, urgency(policy.openPoints(f.getSeverity()), days),
                f.getSeverity(), f.getRuleCode(), line == null ? null : line.getPartNumber(), null, null, null);
    }

    private static long days(Aircraft a, LocalDate today) {
        return ChronoUnit.DAYS.between(today, a.getScheduledRedeliveryDate());
    }

    private BigDecimal urgency(int points, long days) {
        return policy.multiplier(days).multiply(BigDecimal.valueOf(points));
    }
}
