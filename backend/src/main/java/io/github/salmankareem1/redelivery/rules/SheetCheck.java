package io.github.salmankareem1.redelivery.rules;

import java.util.Set;

/**
 * The result of checking an asset's latest accepted sheets without saving anything.
 *
 * @param hasCurrentSheet  there is an accepted CURRENT sheet; without one nothing can be checked
 * @param hasAcceptedSheet there is a LAST_ACCEPTED sheet to compare it with
 * @param fingerprints     the discrepancies found, by the fingerprint their finding has or would get
 */
public record SheetCheck(boolean hasCurrentSheet, boolean hasAcceptedSheet, Set<String> fingerprints) {
}
