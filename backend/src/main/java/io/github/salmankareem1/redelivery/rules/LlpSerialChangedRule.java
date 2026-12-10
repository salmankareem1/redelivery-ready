package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The same part number has a different serial number on the current sheet: a different physical part
 * is fitted. That can be a legitimate replacement, but it breaks traceability until the supporting
 * documents (removal and installation records, the new part's back-to-birth history) are linked.
 *
 * <p>WARNING for now; once documents can be linked, an unsupported change may warrant CRITICAL.
 * Does not fire when the match is ambiguous (see {@link LineMatcher}) or when either serial is not stated.
 */
@Component
public class LlpSerialChangedRule implements Rule {

    public static final String CODE = "LLP_SERIAL_CHANGED";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<RuleHit> evaluate(Comparison comparison) {
        return comparison.pairs().stream()
                .filter(LinePair::serialChanged)
                .map(pair -> new RuleHit(
                        Severity.WARNING,
                        "Part " + pair.current().getPartNumber() + " has serial " + pair.current().getSerialNumber()
                                + " on the current sheet but " + pair.accepted().getSerialNumber()
                                + " on the last accepted sheet. Link the removal and installation records"
                                + " and the new part's back-to-birth history.",
                        Evidence.create()
                                .line("current", pair.current())
                                .line("accepted", pair.accepted())
                                .toMap(),
                        pair.current(), pair.accepted(), ""))
                .toList();
    }
}
