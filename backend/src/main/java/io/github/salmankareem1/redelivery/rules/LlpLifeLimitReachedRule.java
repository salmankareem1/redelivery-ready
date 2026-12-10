package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LimitResult;
import io.github.salmankareem1.redelivery.parts.LimitState;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.RemainingLifeCalculator;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A part on the current sheet has used all of a life limit (calculated remaining is zero or less).
 * CRITICAL: an LLP must be removed before it reaches its limit.
 *
 * <p>Uses the calculated remaining life, never the sheet's stated figure. Does not fire while life
 * remains, or when the limit can't be calculated (that needs a human, not an expiry finding).
 */
@Component
public class LlpLifeLimitReachedRule implements Rule {

    public static final String CODE = "LLP_LIFE_LIMIT_REACHED";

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
                if (r.state() != LimitState.EXPIRED) {
                    continue;
                }
                String unit = r.limit().getLimitUnit().name().toLowerCase().replace('_', ' ');
                hits.add(new RuleHit(
                        Severity.CRITICAL,
                        "Part " + line.getPartNumber() + " s/n " + line.getSerialNumber() + " has reached its "
                                + unit + " limit: used " + r.used().toPlainString() + " of "
                                + r.limit().getLimitValue().toPlainString() + " (remaining "
                                + r.remaining().toPlainString() + ").",
                        Evidence.create()
                                .line("current", line)
                                .put("limitUnit", r.limit().getLimitUnit())
                                .put("limit", r.limit().getLimitValue())
                                .put("used", r.used())
                                .put("remainingCalculated", r.remaining())
                                .toMap(),
                        line, null, r.limit().getLimitUnit().name()));
            }
        }
        return hits;
    }
}
