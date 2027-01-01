package io.github.salmankareem1.redelivery.analytics;

import io.github.salmankareem1.redelivery.findings.FindingStatus;
import io.github.salmankareem1.redelivery.findings.Severity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Priority score = points for outstanding findings x how close the return is. Plain arithmetic, no AI, and every
 * part of it is given back as a reason. It ranks aircraft; it is not a probability of delay.
 */
final class RiskScorer {

    /** What the score needs to know about one finding. */
    record Outstanding(Severity severity, FindingStatus status) {
    }

    record Score(BigDecimal score, RiskLevel level, long daysToReturn, List<String> reasons) {
    }

    private final RiskPolicy policy;

    RiskScorer(RiskPolicy policy) {
        this.policy = policy;
    }

    Score score(List<Outstanding> findings, LocalDate today, LocalDate returnDate) {
        long days = ChronoUnit.DAYS.between(today, returnDate);
        List<String> reasons = new ArrayList<>();
        // Confirmed first: a person has agreed the problem is real, and nothing marks it as resolved yet
        int points = add(findings, FindingStatus.CONFIRMED, Severity.CRITICAL, policy.confirmed().critical(), reasons)
                + add(findings, FindingStatus.OPEN, Severity.CRITICAL, policy.open().critical(), reasons)
                + add(findings, FindingStatus.CONFIRMED, Severity.WARNING, policy.confirmed().warning(), reasons)
                + add(findings, FindingStatus.OPEN, Severity.WARNING, policy.open().warning(), reasons);
        if (points == 0) {
            return new Score(BigDecimal.ZERO, RiskLevel.NONE, days, List.of());
        }
        BigDecimal multiplier = policy.multiplier(days);
        reasons.add(returnText(days) + ": \u00d7" + multiplier.stripTrailingZeros().toPlainString());
        BigDecimal score = multiplier.multiply(BigDecimal.valueOf(points));
        RiskLevel level = score.compareTo(policy.highFrom()) >= 0 ? RiskLevel.HIGH
                : score.compareTo(policy.mediumFrom()) >= 0 ? RiskLevel.MEDIUM : RiskLevel.LOW;
        return new Score(score, level, days, List.copyOf(reasons));
    }

    private static int add(List<Outstanding> findings, FindingStatus status, Severity severity, int each,
                           List<String> reasons) {
        int count = (int) findings.stream().filter(f -> f.status() == status && f.severity() == severity).count();
        if (count == 0) {
            return 0;
        }
        reasons.add(count + " " + status.name().toLowerCase() + " " + severity.name().toLowerCase()
                + (count == 1 ? " finding" : " findings") + ": " + count * each + " points");
        return count * each;
    }

    private static String returnText(long days) {
        if (days == 0) {
            return "Return is due today";
        }
        String length = Math.abs(days) == 1 ? "1 day" : Math.abs(days) + " days";
        return days < 0 ? "Return is overdue by " + length : "Return in " + length;
    }
}
