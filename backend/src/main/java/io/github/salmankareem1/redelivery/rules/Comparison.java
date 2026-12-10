package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Everything the rules look at for one asset: its CURRENT sheet, its LAST_ACCEPTED sheet (may be absent),
 * the lines paired up, and each line's limits. Built once, read by every rule; rules never change it.
 */
public final class Comparison {

    private final LlpStatusSheet current;
    private final LlpStatusSheet accepted;
    private final List<LlpRecord> currentLines;
    private final List<LinePair> pairs;
    private final Map<LlpRecord, List<LlpLimit>> limits;

    private Comparison(LlpStatusSheet current, LlpStatusSheet accepted, List<LlpRecord> currentLines,
                       List<LinePair> pairs, Map<LlpRecord, List<LlpLimit>> limits) {
        this.current = current;
        this.accepted = accepted;
        this.currentLines = currentLines;
        this.pairs = pairs;
        this.limits = limits;
    }

    /**
     * @param accepted      the last accepted sheet, or null if there is none yet
     * @param acceptedLines its lines; ignored when {@code accepted} is null
     * @param limits        each line's limits, keyed by the line object itself
     */
    public static Comparison of(LlpStatusSheet current, List<LlpRecord> currentLines,
                                LlpStatusSheet accepted, List<LlpRecord> acceptedLines,
                                Map<LlpRecord, List<LlpLimit>> limits) {
        Objects.requireNonNull(current, "current sheet");
        List<LlpRecord> acc = accepted == null ? List.of() : List.copyOf(acceptedLines);
        Map<LlpRecord, List<LlpLimit>> byLine = new IdentityHashMap<>();
        limits.forEach((line, ls) -> byLine.put(line, List.copyOf(ls)));
        return new Comparison(current, accepted, List.copyOf(currentLines),
                List.copyOf(LineMatcher.match(currentLines, acc)), byLine);
    }

    public LlpStatusSheet current() { return current; }

    public Optional<LlpStatusSheet> accepted() { return Optional.ofNullable(accepted); }

    public List<LlpRecord> currentLines() { return currentLines; }

    public List<LinePair> pairs() { return pairs; }

    public List<LlpLimit> limitsOf(LlpRecord line) {
        return limits.getOrDefault(line, List.of());
    }

    public Optional<LlpLimit> limitOf(LlpRecord line, LimitUnit unit) {
        return limitsOf(line).stream().filter(l -> l.getLimitUnit() == unit).findFirst();
    }
}
