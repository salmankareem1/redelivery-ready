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
 * <p>Pro-rating: on engines with thrust-dependent limits (LEAP-1A, PW1100G-JM, some CFM56-5B part numbers),
 * a part with a mixed thrust-rating history has its remaining life pro-rated, so a correct sheet can differ
 * from limit minus used (docs/questions.md Q17). The severity stays, because a dismissable false alarm is
 * safer than a missed overstatement, but the message says pro-rating may explain it, and says so explicitly
 * when the thrust rating differs between the two sheets.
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
        String currentRating = comparison.current().getThrustRating();
        String acceptedRating = comparison.accepted().map(s -> s.getThrustRating()).orElse(null);
        boolean ratingChanged = currentRating != null && acceptedRating != null && !currentRating.equals(acceptedRating);
        String proRating = ratingChanged
                ? " The thrust rating changed between the sheets (" + acceptedRating + " to " + currentRating
                        + "), so the sheet's figure may be pro-rated: check it against the engine shop manual's"
                        + " pro-rating before deciding."
                : " If this part has a mixed thrust-rating history, the sheet's figure may be pro-rated: check"
                        + " that before deciding.";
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
                                + Evidence.num(r.limit().getRemainingStated()) + " " + unit + " remaining, but limit "
                                + Evidence.num(r.limit().getLimitValue()) + " minus used " + Evidence.num(r.used())
                                + " is " + Evidence.num(r.remaining()) + ". Remaining life is "
                                + (overstated ? "overstated." : "understated.") + proRating,
                        Evidence.create()
                                .line("current", line)
                                .put("limitUnit", r.limit().getLimitUnit())
                                .put("limit", r.limit().getLimitValue())
                                .put("used", r.used())
                                .put("remainingStated", r.limit().getRemainingStated())
                                .put("remainingCalculated", r.remaining())
                                .put("direction", overstated ? "OVERSTATED" : "UNDERSTATED")
                                .put("acceptedThrustRating", acceptedRating)
                                .put("currentThrustRating", currentRating)
                                .put("thrustRatingChanged", ratingChanged)
                                .toMap(),
                        line, null, r.limit().getLimitUnit().name()));
            }
        }
        return hits;
    }
}
