package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * A part fitted throughout gained a different number of cycles than its engine between the two sheets.
 * WARNING. The message says it may be legitimate: the "part gains what the engine gains" check is
 * unverified, and partial-cycle counting can make them differ (docs/data-model-research.md).
 *
 * <p>Does not fire when the gains are equal; when either sheet doesn't state the engine CSN or a CYCLES
 * used value; for a part whose serial changed; or when the part's cycles went down (that is CRITICAL,
 * {@link LlpCyclesDecreasedRule}, and isn't repeated here).
 */
@Component
public class LlpCyclesGainMismatchRule implements Rule {

    public static final String CODE = "LLP_CYCLES_GAIN_MISMATCH";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<RuleHit> evaluate(Comparison comparison) {
        List<RuleHit> hits = new ArrayList<>();
        Optional<LlpStatusSheet> accepted = comparison.accepted();
        LlpStatusSheet current = comparison.current();
        if (accepted.isEmpty() || accepted.get().getAssetCsn() == null || current.getAssetCsn() == null) {
            return hits;
        }
        BigDecimal engineGain = BigDecimal.valueOf((long) current.getAssetCsn() - accepted.get().getAssetCsn());

        for (LinePair pair : comparison.pairs()) {
            if (!pair.samePart()) {
                continue;
            }
            Optional<LlpLimit> a = comparison.limitOf(pair.accepted(), LimitUnit.CYCLES);
            Optional<LlpLimit> c = comparison.limitOf(pair.current(), LimitUnit.CYCLES);
            if (a.isEmpty() || c.isEmpty() || a.get().getUsedValue() == null || c.get().getUsedValue() == null) {
                continue;
            }
            BigDecimal partGain = c.get().getUsedValue().subtract(a.get().getUsedValue());
            if (partGain.signum() < 0 || partGain.compareTo(engineGain) == 0) {
                continue;
            }
            hits.add(new RuleHit(
                    Severity.WARNING,
                    "Part " + pair.current().getPartNumber() + " s/n " + pair.current().getSerialNumber()
                            + " gained " + partGain.toPlainString() + " cycles between the sheets, but the engine gained "
                            + engineGain.toPlainString() + ". This may be legitimate (e.g. partial-cycle counting);"
                            + " check the engine's cycle records.",
                    Evidence.create()
                            .line("current", pair.current())
                            .line("accepted", pair.accepted())
                            .put("acceptedAssetCsn", accepted.get().getAssetCsn())
                            .put("currentAssetCsn", current.getAssetCsn())
                            .put("engineCyclesGained", engineGain)
                            .put("acceptedCyclesUsed", a.get().getUsedValue())
                            .put("currentCyclesUsed", c.get().getUsedValue())
                            .put("partCyclesGained", partGain)
                            .toMap(),
                    pair.current(), pair.accepted(), ""));
        }
        return hits;
    }
}
