// Plain-English labels for codes the API returns.

const RULE_NAMES: Record<string, string> = {
  LLP_SERIAL_CHANGED: 'Serial number changed',
  LLP_REMAINING_MISMATCH: 'Stated remaining life does not add up',
  LLP_CYCLES_GAIN_MISMATCH: 'Part and engine gained different cycles',
  LLP_CYCLES_DECREASED: 'Cycles went down',
  LLP_PART_MISSING: 'Part missing from current sheet',
  LLP_LIFE_LIMIT_REACHED: 'Life limit reached',
}

/** A rule's plain-English name; unknown codes are shown as they are, never hidden. */
export function ruleName(code: string): string {
  return RULE_NAMES[code] ?? code
}

/** "remainingStated" -> "Remaining stated", "currentSheetDate" -> "Current sheet date" */
export function evidenceLabel(key: string): string {
  const words = key.replace(/([a-z0-9])([A-Z])/g, '$1 $2').toLowerCase()
  return words.charAt(0).toUpperCase() + words.slice(1)
}

export function sheetKindName(kind: string): string {
  return kind === 'CURRENT' ? 'Current' : kind === 'LAST_ACCEPTED' ? 'Last accepted' : kind
}

/** "CALENDAR_DAYS" -> "calendar days" */
export function limitUnitName(unit: string): string {
  return unit.toLowerCase().replaceAll('_', ' ')
}

export function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}
