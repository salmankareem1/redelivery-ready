package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The same part number has a different serial number on the current sheet: a different physical part
 * is fitted. That can be a legitimate replacement, but it must be supported by the regulatory minimum
 * (docs/questions.md Q20, pending the owner's IATA check): a removal record for the outgoing part, an
 * installation record with release to service, a release certificate for the incoming part, and the
 * incoming part's cycles proven from actual records.
 *
 * <p>CRITICAL: the tool can't link those documents yet, so none of them can be shown. Once documents can be
 * linked, a fully supported change can be downgraded. Does not fire when the match is ambiguous
 * (see {@link LineMatcher}) or when either serial is not stated.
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
                        Severity.CRITICAL,
                        "Part " + pair.current().getPartNumber() + " has serial " + pair.current().getSerialNumber()
                                + " on the current sheet but " + pair.accepted().getSerialNumber()
                                + " on the last accepted sheet. A replacement needs: a removal record for "
                                + pair.accepted().getSerialNumber() + "; an installation record with release to"
                                + " service for " + pair.current().getSerialNumber() + ", dated between the two"
                                + " sheets; a release certificate (FAA 8130-3 or EASA Form 1) for it; and its"
                                + " cycles since new proven from actual records. Back-to-birth history is also"
                                + " normally expected by the lessor.",
                        Evidence.create()
                                .line("current", pair.current())
                                .line("accepted", pair.accepted())
                                .toMap(),
                        pair.current(), pair.accepted(), ""))
                .toList();
    }
}
