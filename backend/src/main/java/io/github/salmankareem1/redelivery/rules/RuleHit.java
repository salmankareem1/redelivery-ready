package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.findings.Severity;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.util.Map;

/**
 * Something a rule found, before it is saved as a finding.
 *
 * @param current  the CURRENT line it is about, or null
 * @param accepted the LAST_ACCEPTED line it is about, or null
 * @param key      tells apart several hits of one rule on the same lines (e.g. the limit unit); "" if not needed
 */
public record RuleHit(Severity severity, String message, Map<String, Object> evidence,
                      LlpRecord current, LlpRecord accepted, String key) {
}
