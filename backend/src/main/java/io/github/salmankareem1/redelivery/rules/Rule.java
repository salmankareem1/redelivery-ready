package io.github.salmankareem1.redelivery.rules;

import java.util.List;

/**
 * One check over a {@link Comparison}. A rule only reports what it sees; it never changes data,
 * never saves anything and never decides a finding is resolved. That is for a human reviewer.
 */
public interface Rule {

    /** Stable code stored on the finding, e.g. LLP_SERIAL_CHANGED. Never rename once findings exist. */
    String code();

    List<RuleHit> evaluate(Comparison comparison);
}
