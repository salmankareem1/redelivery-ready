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
 * A part that kept its serial gained a different number of raw cycles than its engine between the two sheets.
 * LLP life is counted in whole engine flight cycles, so a part fitted throughout gains exactly what the
 * engine gains, with zero tolerance (docs/questions.md Q17, pending the owner's IATA check).
 * <ul>
 *   <li>Part gained <b>more</b> than the engine: CRITICAL. Only a certified records correction explains it.</li>
 *   <li>Part gained <b>fewer</b>: WARNING. It can be legitimate: time off-wing, a removal and refit, a records
 *       correction, or sheets cut off at different times.</li>
 * </ul>
 * Compares raw cycles used, never remaining life (remaining can be pro-rated for thrust rating).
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
            boolean gainedMore = partGain.compareTo(engineGain) > 0;
            String start = "Part " + pair.current().getPartNumber() + " s/n " + pair.current().getSerialNumber()
                    + " gained " + Evidence.num(partGain) + " cycles between the sheets, but the engine gained "
                    + Evidence.num(engineGain) + ". ";
            hits.add(new RuleHit(
                    gainedMore ? Severity.CRITICAL : Severity.WARNING,
                    start + (gainedMore
                            ? "A part can't gain more cycles than the engine it is fitted to; this needs a certified"
                                    + " records correction."
                            : "This can be legitimate (time off-wing, a removal and refit, a records correction, or"
                                    + " sheets cut off at different times); check the part's movement history."),
                    Evidence.create()
                            .line("current", pair.current())
                            .line("accepted", pair.accepted())
                            .put("acceptedAssetCsn", accepted.get().getAssetCsn())
                            .put("currentAssetCsn", current.getAssetCsn())
                            .put("engineCyclesGained", engineGain)
                            .put("acceptedCyclesUsed", a.get().getUsedValue())
                            .put("currentCyclesUsed", c.get().getUsedValue())
                            .put("partCyclesGained", partGain)
                            .put("direction", gainedMore ? "PART_GAINED_MORE" : "PART_GAINED_FEWER")
                            .toMap(),
                    pair.current(), pair.accepted(), ""));
        }
        return hits;
    }
}
