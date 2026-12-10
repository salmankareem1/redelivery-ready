package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Cycles went backwards between the last accepted and the current sheet. CRITICAL: cycles are only ever
 * added, so this means a record is wrong somewhere. Checked for:
 * <ul>
 *   <li>the engine's own CSN (cycles since new) in the sheet header, and</li>
 *   <li>each part whose serial is the same on both sheets (its CYCLES used).</li>
 * </ul>
 * Does not fire when cycles stayed the same or went up, when either figure isn't stated, or for a part
 * whose serial changed: a replacement part can legitimately have fewer cycles.
 */
@Component
public class LlpCyclesDecreasedRule implements Rule {

    public static final String CODE = "LLP_CYCLES_DECREASED";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<RuleHit> evaluate(Comparison comparison) {
        List<RuleHit> hits = new ArrayList<>();
        Optional<LlpStatusSheet> accepted = comparison.accepted();
        if (accepted.isEmpty()) {
            return hits;
        }
        LlpStatusSheet current = comparison.current();

        Integer acceptedCsn = accepted.get().getAssetCsn();
        Integer currentCsn = current.getAssetCsn();
        if (acceptedCsn != null && currentCsn != null && currentCsn < acceptedCsn) {
            hits.add(new RuleHit(
                    Severity.CRITICAL,
                    "Engine " + current.getAsset().getSerialNumber() + " CSN went down from " + acceptedCsn + " on "
                            + accepted.get().getAsOfDate() + " to " + currentCsn + " on " + current.getAsOfDate() + ".",
                    Evidence.create()
                            .put("acceptedSheetDate", accepted.get().getAsOfDate())
                            .put("currentSheetDate", current.getAsOfDate())
                            .put("acceptedAssetCsn", acceptedCsn)
                            .put("currentAssetCsn", currentCsn)
                            .toMap(),
                    null, null, "ASSET_CSN"));
        }

        for (LinePair pair : comparison.pairs()) {
            if (!pair.samePart()) {
                continue;
            }
            Optional<LlpLimit> a = comparison.limitOf(pair.accepted(), LimitUnit.CYCLES);
            Optional<LlpLimit> c = comparison.limitOf(pair.current(), LimitUnit.CYCLES);
            if (a.isEmpty() || c.isEmpty() || a.get().getUsedValue() == null || c.get().getUsedValue() == null) {
                continue;
            }
            if (c.get().getUsedValue().compareTo(a.get().getUsedValue()) < 0) {
                hits.add(new RuleHit(
                        Severity.CRITICAL,
                        "Part " + pair.current().getPartNumber() + " s/n " + pair.current().getSerialNumber()
                                + " cycles used went down from " + a.get().getUsedValue().toPlainString()
                                + " to " + c.get().getUsedValue().toPlainString() + ".",
                        Evidence.create()
                                .line("current", pair.current())
                                .line("accepted", pair.accepted())
                                .put("acceptedCyclesUsed", a.get().getUsedValue())
                                .put("currentCyclesUsed", c.get().getUsedValue())
                                .toMap(),
                        pair.current(), pair.accepted(), "PART_CYCLES"));
            }
        }
        return hits;
    }
}
