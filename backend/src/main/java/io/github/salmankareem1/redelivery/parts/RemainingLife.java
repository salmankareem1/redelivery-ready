package io.github.salmankareem1.redelivery.parts;

import java.util.List;
import java.util.Optional;

/**
 * Remaining life of one LLP line across all its limits.
 *
 * @param limits      one result per limit
 * @param limiting    the limit with the least life left; empty if none could be calculated
 * @param approximate true when limits in different units were compared by percentage remaining.
 *                    The precise answer needs utilisation rates to project each limit to a date.
 * @param complete    false when any limit couldn't be calculated, or the line has no limits at all,
 *                    so the limiting limit may not be the real one
 */
public record RemainingLife(
        List<LimitResult> limits,
        Optional<LimitResult> limiting,
        boolean approximate,
        boolean complete) {
}
