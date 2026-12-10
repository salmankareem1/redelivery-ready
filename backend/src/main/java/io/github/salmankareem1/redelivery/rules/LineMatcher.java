package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pairs CURRENT lines with LAST_ACCEPTED lines. Never guesses:
 * <ol>
 *   <li>Same part number and same serial number: the same part.</li>
 *   <li>Same part number, different serial: paired only if exactly one unpaired line with that part
 *       number is left on each side. With more, which one replaced which is ambiguous, so none are paired.</li>
 *   <li>Everything else is left unpaired. Lines without a part number are never paired.</li>
 * </ol>
 */
final class LineMatcher {

    private LineMatcher() {
    }

    static List<LinePair> match(List<LlpRecord> currentLines, List<LlpRecord> acceptedLines) {
        List<LlpRecord> current = new ArrayList<>(currentLines);
        List<LlpRecord> accepted = new ArrayList<>(acceptedLines);
        List<LinePair> pairs = new ArrayList<>();

        // Pass 1: same part number and serial number.
        for (LlpRecord c : List.copyOf(current)) {
            if (c.getPartNumber() == null || c.getSerialNumber() == null) {
                continue;
            }
            accepted.stream()
                    .filter(a -> c.getPartNumber().equals(a.getPartNumber())
                            && c.getSerialNumber().equals(a.getSerialNumber()))
                    .findFirst()
                    .ifPresent(a -> {
                        pairs.add(new LinePair(c, a));
                        current.remove(c);
                        accepted.remove(a);
                    });
        }

        // Pass 2: same part number, only when exactly one candidate is left on each side.
        Map<String, List<LlpRecord>> currentByPart = byPartNumber(current);
        Map<String, List<LlpRecord>> acceptedByPart = byPartNumber(accepted);
        currentByPart.forEach((partNumber, cs) -> {
            List<LlpRecord> as = acceptedByPart.getOrDefault(partNumber, List.of());
            if (cs.size() == 1 && as.size() == 1) {
                pairs.add(new LinePair(cs.get(0), as.get(0)));
                current.remove(cs.get(0));
                accepted.remove(as.get(0));
            }
        });

        // Leftovers.
        current.forEach(c -> pairs.add(new LinePair(c, null)));
        accepted.forEach(a -> pairs.add(new LinePair(null, a)));
        return pairs;
    }

    private static Map<String, List<LlpRecord>> byPartNumber(List<LlpRecord> lines) {
        Map<String, List<LlpRecord>> map = new LinkedHashMap<>();
        lines.stream()
                .filter(l -> Objects.nonNull(l.getPartNumber()))
                .forEach(l -> map.computeIfAbsent(l.getPartNumber(), k -> new ArrayList<>()).add(l));
        return map;
    }
}
