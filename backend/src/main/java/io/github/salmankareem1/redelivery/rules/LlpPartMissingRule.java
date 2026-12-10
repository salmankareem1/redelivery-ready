package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A line on the last accepted sheet has no partner on the current sheet: the part was removed,
 * left off the sheet, or its part number changed. WARNING until someone explains which.
 *
 * <p>Does not fire for a part that is still there, including one whose serial changed (that is
 * {@link LlpSerialChangedRule}), or when there is no last accepted sheet to compare with.
 */
@Component
public class LlpPartMissingRule implements Rule {

    public static final String CODE = "LLP_PART_MISSING";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<RuleHit> evaluate(Comparison comparison) {
        return comparison.pairs().stream()
                .filter(pair -> pair.current() == null && pair.accepted() != null)
                .map(pair -> new RuleHit(
                        Severity.WARNING,
                        "Part " + pair.accepted().getPartNumber() + " s/n " + pair.accepted().getSerialNumber()
                                + " is on the last accepted sheet but could not be matched to any line on the"
                                + " current sheet. It may have been removed, left off the sheet, or renumbered.",
                        Evidence.create().line("accepted", pair.accepted()).toMap(),
                        null, pair.accepted(), ""))
                .toList();
    }
}
