import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { ReviewItem } from './api.ts'
import ReviewFirst from './ReviewFirst.tsx'
import { fakeApi, ok } from './test/fakeApi.ts'

const SHEET: ReviewItem = {
  kind: 'SHEET',
  id: 1,
  msn: 'DEMO-9001',
  assetSerialNumber: 'ESN-DEMO-001',
  daysToReturn: 180,
  urgency: 40,
  sheetKind: 'CURRENT',
  sheetDate: '2026-12-20',
  documentId: 7,
}

const FINDING: ReviewItem = {
  kind: 'FINDING',
  id: 1, // the same number as the sheet on purpose: they are different things
  msn: 'DEMO-9003',
  assetSerialNumber: 'ESN-DEMO-005',
  daysToReturn: -2,
  urgency: 15,
  severity: 'WARNING',
  ruleCode: 'LLP_CYCLES_GAIN_MISMATCH',
  partNumber: 'DEMO-HPC-S12',
}

function setup(...items: ReviewItem[]) {
  fakeApi({ 'GET /api/portfolio/reviews': ok(items) })
  render(<ReviewFirst />)
}

describe('ReviewFirst', () => {
  it('links a waiting sheet to its review page', async () => {
    setup(SHEET)

    const link = await screen.findByRole('link', { name: 'Review the current sheet' })
    expect(link).toHaveAttribute('href', '#/aircraft/DEMO-9001/documents/7')
    const row = within(link.closest('tr')!)
    for (const text of ['dated 2026-12-20', 'DEMO-9001', 'ESN-DEMO-001', 'in 180 days', '40']) {
      expect(row.getByText(text)).toBeInTheDocument()
    }
  })

  it('links a finding to its aircraft and shows the severity and part', async () => {
    setup(FINDING)

    const link = await screen.findByRole('link', { name: 'Part and engine gained different cycles' })
    expect(link).toHaveAttribute('href', '#/aircraft/DEMO-9003')
    const row = within(link.closest('tr')!)
    for (const text of ['WARNING', 'part DEMO-HPC-S12', '2 days overdue', '15']) {
      expect(row.getByText(text)).toBeInTheDocument()
    }
  })

  it('keeps the order the server ranked them in, and counts them', async () => {
    setup(FINDING, SHEET)

    expect(await screen.findByRole('heading', { name: 'Review first (2)' })).toBeInTheDocument()
    expect(screen.getAllByRole('link').map((l) => l.textContent)).toEqual([
      'Part and engine gained different cycles',
      'Review the current sheet',
    ])
  })

  it('does not claim all is well when the list is empty', async () => {
    setup()

    expect(await screen.findByText(/Nothing is waiting for a decision/)).toHaveTextContent('may still have problems')
  })

  it('shows an error instead of an empty list', async () => {
    fakeApi({ 'GET /api/portfolio/reviews': () => ({ status: 500, body: { detail: 'Database is down' } }) })
    render(<ReviewFirst />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Database is down')
    expect(screen.queryByText(/Nothing is waiting/)).not.toBeInTheDocument()
  })
})
