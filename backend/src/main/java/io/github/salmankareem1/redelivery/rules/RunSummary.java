package io.github.salmankareem1.redelivery.rules;

/**
 * Result of running the rules on one asset.
 *
 * @param created      new findings saved
 * @param alreadyKnown hits that matched an existing finding (any status), so were not saved again
 * @param note         why the asset was not checked, or null if it was
 */
public record RunSummary(Long assetId, int created, int alreadyKnown, String note) {
}
