package io.github.salmankareem1.redelivery.analytics;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The weights behind the priority score, from {@code redelivery.risk} in application.yml. They are this project's
 * own judgement, not an industry standard. Refuses to start with settings that would make the score misleading.
 *
 * @param bands          multipliers by days to return, nearest first; a band includes its {@code maxDays}
 * @param laterMultiplier used beyond the last band
 * @param highFrom       lowest score that is HIGH
 * @param mediumFrom     lowest score that is MEDIUM
 */
@ConfigurationProperties("redelivery.risk")
public record RiskPolicy(Points open, Points confirmed, List<Band> bands, BigDecimal laterMultiplier,
                         BigDecimal highFrom, BigDecimal mediumFrom) {

    public record Points(int critical, int warning) {
    }

    public record Band(int maxDays, BigDecimal multiplier) {
    }

    public RiskPolicy {
        require(open != null && confirmed != null && bands != null && laterMultiplier != null && highFrom != null
                && mediumFrom != null, "every redelivery.risk setting is needed");
        bands = List.copyOf(bands);
        for (Points p : List.of(open, confirmed)) {
            require(p.warning() > 0 && p.critical() >= p.warning(),
                    "points must be above 0, and critical at least as high as warning");
        }
        require(laterMultiplier.signum() > 0, "multipliers must be above 0");
        for (int i = 0; i < bands.size(); i++) {
            BigDecimal next = i + 1 < bands.size() ? bands.get(i + 1).multiplier() : laterMultiplier;
            require(bands.get(i).multiplier().compareTo(next) >= 0, "a nearer return can't count for less");
            require(i == 0 || bands.get(i).maxDays() > bands.get(i - 1).maxDays(), "bands must run nearest first");
        }
        require(mediumFrom.signum() > 0 && highFrom.compareTo(mediumFrom) > 0, "high-from must be above medium-from");
    }

    BigDecimal multiplier(long daysToReturn) {
        return bands.stream().filter(b -> daysToReturn <= b.maxDays()).findFirst().map(Band::multiplier)
                .orElse(laterMultiplier);
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException("redelivery.risk: " + message);
        }
    }
}
