import { describe, expect, it } from 'vitest'
import { aircraftHref, parseHash, sheetHref } from './useHashRoute.ts'
import { evidenceLabel, ruleName } from './labels.ts'

describe('parseHash', () => {
  it('reads a sheet review page, and links to it', () => {
    expect(sheetHref('DEMO-9001', 7)).toBe('#/aircraft/DEMO-9001/documents/7')
    expect(parseHash(sheetHref('DEMO-9001', 7))).toEqual({ page: 'sheet', msn: 'DEMO-9001', documentId: 7 })
  })

  it('reads an aircraft page', () => {
    expect(parseHash('#/aircraft/DEMO-9001')).toEqual({ page: 'aircraft', msn: 'DEMO-9001' })
  })

  it('round-trips an MSN that needs encoding', () => {
    expect(parseHash(aircraftHref('A/B 1'))).toEqual({ page: 'aircraft', msn: 'A/B 1' })
  })

  it('falls back to the portfolio for anything else', () => {
    expect(parseHash('')).toEqual({ page: 'portfolio' })
    expect(parseHash('#/')).toEqual({ page: 'portfolio' })
    expect(parseHash('#/aircraft/')).toEqual({ page: 'portfolio' })
    expect(parseHash('#/aircraft/DEMO-9001/documents/abc')).toEqual({ page: 'portfolio' })
    expect(parseHash('#/aircraft/DEMO-9001/extra')).toEqual({ page: 'portfolio' })
  })
})

describe('labels', () => {
  it('names known rules in plain English', () => {
    expect(ruleName('LLP_REMAINING_MISMATCH')).toBe('Stated remaining life does not add up')
  })

  it('shows an unknown rule code as it is rather than hiding it', () => {
    expect(ruleName('LLP_SOMETHING_NEW')).toBe('LLP_SOMETHING_NEW')
  })

  it('turns evidence keys into words', () => {
    expect(evidenceLabel('remainingStated')).toBe('Remaining stated')
    expect(evidenceLabel('acceptedAssetCsn')).toBe('Accepted asset csn')
  })
})
