package io.github.salmankareem1.redelivery.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.salmankareem1.redelivery.analytics.RiskPolicy.Band;
import io.github.salmankareem1.redelivery.analytics.RiskPolicy.Points;
import io.github.salmankareem1.redelivery.analytics.RiskScorer.Outstanding;
import io.github.salmankareem1.redelivery.analytics.RiskScorer.Score;
import io.github.salmankareem1.redelivery.findings.FindingStatus;
import io.github.salmankareem1.redelivery.findings.Severity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RiskScorerTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);

    /** The approved weights; RiskApiTest checks that application.yml has the same ones. */
    static final RiskPolicy POLICY = policy(20, 5);

    private static RiskPolicy policy(int critical, int warning) {
        return new RiskPolicy(new Points(critical, warning), new Points(30, 10), 20,
                List.of(band(90, "3"), band(180, "2"), band(365, "1.5")), BigDecimal.ONE,
                new BigDecimal("40"), new BigDecimal("15"));
    }

    private static Band band(int maxDays, String multiplier) {
        return new Band(maxDays, new BigDecimal(multiplier));
    }

    private static Score score(long days, Outstanding... findings) {
        return new RiskScorer(POLICY).score(List.of(findings), TODAY, TODAY.plusDays(days));
    }

    private static Outstanding f(Severity severity, FindingStatus status) {
        return new Outstanding(severity, status);
    }

    @ParameterizedTest
    @CsvSource({"CRITICAL,OPEN,20", "WARNING,OPEN,5", "CRITICAL,CONFIRMED,30", "WARNING,CONFIRMED,10",
            "CRITICAL,DISMISSED,0", "WARNING,DISMISSED,0", "INFO,OPEN,0", "INFO,CONFIRMED,0"})
    void eachKindOfFindingHasItsPoints(Severity severity, FindingStatus status, String points) {
        assertThat(score(1000, f(severity, status)).score()).isEqualByComparingTo(points);
    }

    @ParameterizedTest
    @CsvSource({"-400,60", "-1,60", "0,60", "90,60", "91,40", "180,40", "181,30", "365,30", "366,20", "3000,20"})
    void aNearerReturnCountsForMore(long days, String expected) {
        assertThat(score(days, f(Severity.CRITICAL, FindingStatus.OPEN)).score()).isEqualByComparingTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"8,366,HIGH", "7,366,MEDIUM", "3,366,MEDIUM", "2,366,LOW", "1,366,LOW", "0,10,NONE"})
    void theLevelStartsAtItsLowestScore(int openWarnings, long days, RiskLevel expected) {
        Outstanding[] findings = new Outstanding[openWarnings];
        java.util.Arrays.fill(findings, f(Severity.WARNING, FindingStatus.OPEN));
        assertThat(score(days, findings).level()).isEqualTo(expected);
    }

    @Test
    void theReasonsExplainTheWholeScore() {
        Score s = score(257, f(Severity.WARNING, FindingStatus.OPEN), f(Severity.CRITICAL, FindingStatus.OPEN),
                f(Severity.WARNING, FindingStatus.OPEN), f(Severity.CRITICAL, FindingStatus.CONFIRMED),
                f(Severity.CRITICAL, FindingStatus.DISMISSED));

        assertThat(s.score()).isEqualByComparingTo("90");   // (30 + 20 + 10) x 1.5
        assertThat(s.reasons()).containsExactly("1 confirmed critical finding: 30 points",
                "1 open critical finding: 20 points", "2 open warning findings: 10 points",
                "Return in 257 days: \u00d71.5");
    }

    @ParameterizedTest
    @CsvSource({"-2,Return is overdue by 2 days", "-1,Return is overdue by 1 day", "0,Return is due today",
            "1,Return in 1 day"})
    void theReturnIsDescribedInWords(long days, String text) {
        assertThat(score(days, f(Severity.WARNING, FindingStatus.OPEN)).reasons()).last().asString().startsWith(text + ":");
    }

    @Test
    void nothingOutstandingScoresZeroHoweverCloseTheReturn() {
        Score s = score(-10, f(Severity.CRITICAL, FindingStatus.DISMISSED));

        assertThat(s.score()).isZero();
        assertThat(s.level()).isEqualTo(RiskLevel.NONE);
        assertThat(s.reasons()).isEmpty();
    }

    @Test
    void settingsThatWouldMisleadAreRefused() {
        assertThatThrownBy(() -> policy(5, 20)).hasMessageContaining("critical at least as high as warning");
        assertThatThrownBy(() -> policy(20, 0)).hasMessageContaining("above 0");
        assertThatThrownBy(() -> with(List.of(band(90, "1"), band(180, "2")), "40"))
                .hasMessageContaining("nearer return");
        assertThatThrownBy(() -> with(List.of(band(180, "3"), band(90, "2")), "40"))
                .hasMessageContaining("nearest first");
        assertThatThrownBy(() -> with(List.of(band(90, "3")), "15")).hasMessageContaining("high-from");
        assertThatThrownBy(() -> new RiskPolicy(null, null, 20, null, null, null, null))
                .hasMessageContaining("every redelivery.risk setting");
    }

    private static RiskPolicy with(List<Band> bands, String highFrom) {
        return new RiskPolicy(POLICY.open(), POLICY.confirmed(), 20, bands, BigDecimal.ONE, new BigDecimal(highFrom),
                POLICY.mediumFrom());
    }
}
