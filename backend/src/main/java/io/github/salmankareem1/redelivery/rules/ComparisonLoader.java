package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import io.github.salmankareem1.redelivery.parts.SheetReviewStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Loads an asset's latest CURRENT and LAST_ACCEPTED sheets, their lines and limits, into a {@link Comparison}. */
@Component
public class ComparisonLoader {

    private final LlpStatusSheetRepository sheets;
    private final LlpRecordRepository records;
    private final LlpLimitRepository limits;

    public ComparisonLoader(LlpStatusSheetRepository sheets, LlpRecordRepository records, LlpLimitRepository limits) {
        this.sheets = sheets;
        this.records = records;
        this.limits = limits;
    }

    /**
     * Empty when the asset has no accepted CURRENT sheet, so there is nothing to check.
     * Sheets awaiting review or rejected are never used: AI-read data must be accepted by a person first.
     */
    public Optional<Comparison> load(Long assetId) {
        Optional<LlpStatusSheet> current = accepted(assetId, SheetKind.CURRENT);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        LlpStatusSheet accepted = accepted(assetId, SheetKind.LAST_ACCEPTED).orElse(null);

        List<LlpRecord> currentLines = records.findByStatusSheetIdOrderByIdAsc(current.get().getId());
        List<LlpRecord> acceptedLines = accepted == null ? List.of() : records.findByStatusSheetIdOrderByIdAsc(accepted.getId());

        // One query for all limits, then grouped by line id (not by object, which may be a lazy proxy).
        Map<Long, LlpRecord> linesById = Stream.concat(currentLines.stream(), acceptedLines.stream())
                .collect(Collectors.toMap(LlpRecord::getId, Function.identity()));
        Map<Long, List<LlpLimit>> limitsById = new HashMap<>();
        for (LlpLimit limit : limits.findByLlpRecordIdIn(linesById.keySet())) {
            limitsById.computeIfAbsent(limit.getLlpRecord().getId(), id -> new ArrayList<>()).add(limit);
        }
        Map<LlpRecord, List<LlpLimit>> limitsByLine = new IdentityHashMap<>();
        linesById.forEach((id, line) -> limitsByLine.put(line, limitsById.getOrDefault(id, List.of())));

        return Optional.of(Comparison.of(current.get(), currentLines, accepted, acceptedLines, limitsByLine));
    }

    private Optional<LlpStatusSheet> accepted(Long assetId, SheetKind kind) {
        return sheets.findFirstByAssetIdAndSheetKindAndReviewStatusOrderByAsOfDateDescIdDesc(
                assetId, kind, SheetReviewStatus.ACCEPTED);
    }
}
