package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.findings.Finding;
import io.github.salmankareem1.redelivery.findings.FindingRepository;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs every {@link Rule} on an asset and saves what they find as OPEN findings.
 *
 * <p>It only creates findings. It never edits sheet data and never confirms or dismisses a finding.
 * Each finding gets a fingerprint from its rule, asset, sheets, lines and key; a hit whose fingerprint
 * already exists (whatever its review status) is skipped, so re-running never duplicates a finding and
 * never re-opens one a reviewer dismissed.
 */
@Service
public class RulesEngine {

    private final ComparisonLoader loader;
    private final List<Rule> rules;
    private final FindingRepository findings;

    public RulesEngine(ComparisonLoader loader, List<Rule> rules, FindingRepository findings) {
        this.loader = loader;
        this.rules = rules.stream().sorted(Comparator.comparing(Rule::code)).toList();   // predictable order
        this.findings = findings;
    }

    @Transactional
    public RunSummary run(Long assetId) {
        Optional<Comparison> loaded = loader.load(assetId);
        if (loaded.isEmpty()) {
            return new RunSummary(assetId, 0, 0, "No accepted CURRENT status sheet to check");
        }
        Comparison comparison = loaded.get();
        Asset asset = comparison.current().getAsset();
        Aircraft aircraft = asset.getAircraft();
        if (aircraft == null) {
            return new RunSummary(assetId, 0, 0, "Asset is not fitted to an aircraft; findings need one");
        }

        int created = 0;
        int alreadyKnown = 0;
        Set<String> seenThisRun = new HashSet<>();
        for (Rule rule : rules) {
            for (RuleHit hit : rule.evaluate(comparison)) {
                String fingerprint = fingerprint(rule.code(), asset, comparison, hit);
                if (!seenThisRun.add(fingerprint) || findings.existsByFingerprint(fingerprint)) {
                    alreadyKnown++;
                    continue;
                }
                findings.save(new Finding(aircraft, asset, hit.current(), hit.accepted(), rule.code(),
                        hit.severity(), hit.message(), hit.evidence(), fingerprint));
                created++;
            }
        }
        return new RunSummary(assetId, created, alreadyKnown, null);
    }

    /**
     * What the rules see on the asset's latest accepted sheets right now. Saves nothing: it tells which saved
     * findings still apply, and whether there are discrepancies nobody has raised yet.
     */
    @Transactional(readOnly = true)
    public SheetCheck check(Long assetId) {
        Optional<Comparison> loaded = loader.load(assetId);
        if (loaded.isEmpty()) {
            return new SheetCheck(false, false, Set.of());
        }
        Comparison comparison = loaded.get();
        Set<String> fingerprints = new HashSet<>();
        for (Rule rule : rules) {
            for (RuleHit hit : rule.evaluate(comparison)) {
                fingerprints.add(fingerprint(rule.code(), comparison.current().getAsset(), comparison, hit));
            }
        }
        return new SheetCheck(true, comparison.accepted().isPresent(), fingerprints);
    }

    /** SHA-256 of what identifies a hit. Changing this would make old findings look new, so don't. */
    static String fingerprint(String ruleCode, Asset asset, Comparison comparison, RuleHit hit) {
        String source = String.join("|",
                ruleCode,
                "asset=" + asset.getId(),
                "currentSheet=" + comparison.current().getId(),
                "acceptedSheet=" + comparison.accepted().map(s -> String.valueOf(s.getId())).orElse(""),
                "currentLine=" + idOf(hit.current()),
                "acceptedLine=" + idOf(hit.accepted()),
                "key=" + (hit.key() == null ? "" : hit.key()));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in Java", e);
        }
    }

    private static String idOf(LlpRecord line) {
        return line == null ? "" : String.valueOf(line.getId());
    }
}
