package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LimitResult;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.RemainingLifeCalculator;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A current-sheet limit states a remaining life that doesn't equal limit minus used.
 * Overstated (sheet claims more life than there is) is CRITICAL: it overvalues the part and could let it
 * fly past its limit. Understated is WARNING: an arithmetic error, but on the safe side.
 *
 * <p>Does not fire when the figures agree (within the calculator's tolerance), when the sheet states no
 * remaining life, or when the remaining life can't be calculated.
 */
@Component
public class LlpRemainingMismatchRule implements Rule {

    public static final String CODE = "LLP_REMAINING_MISMATCH";

    private final RemainingLifeCalculator calculator = new RemainingLifeCalculator();

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<RuleHit> evaluate(Comparison comparison) {
        List<RuleHit> hits = new ArrayList<>();
        for (LlpRecord line : comparison.currentLines()) {
            for (LimitResult r : calculator.calculate(comparison.limitsOf(line), comparison.current().getAsOfDate()).limits()) {
                if (!Boolean.FALSE.equals(r.statedRemainingMatches())) {
                    continue;
                }
                boolean overstated = r.limit().getRemainingStated().compareTo(r.remaining()) > 0;
                String unit = r.limit().getLimitUnit().name().toLowerCase().replace('_', ' ');
                hits.add(new RuleHit(
                        overstated ? Severity.CRITICAL : Severity.WARNING,
                        "Part " + line.getPartNumber() + " s/n " + line.getSerialNumber() + ": the sheet states "
                                + r.limit().getRemainingStated().toPlainString() + " " + unit + " remaining, but limit "
                                + r.limit().getLimitValue().toPlainString() + " minus used " + r.used().toPlainString()
                                + " is " + r.remaining().toPlainString() + ". Remaining life is "
                                + (overstated ? "overstated." : "understated."),
                        Evidence.create()
                                .line("current", line)
                                .put("limitUnit", r.limit().getLimitUnit())
                                .put("limit", r.limit().getLimitValue())
                                .put("used", r.used())
                                .put("remainingStated", r.limit().getRemainingStated())
                                .put("remainingCalculated", r.remaining())
                                .put("direction", overstated ? "OVERSTATED" : "UNDERSTATED")
                                .toMap(),
                        line, null, r.limit().getLimitUnit().name()));
            }
        }
        return hits;
    }
}
