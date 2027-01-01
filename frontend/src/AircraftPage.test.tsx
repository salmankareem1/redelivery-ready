import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import AircraftPage from './AircraftPage.tsx'
import { AIRCRAFT, fakeApi, finding, ok } from './test/fakeApi.ts'

const FINDINGS = '/api/aircraft/DEMO-9001/findings'

function setup(findings: ReturnType<typeof finding>[], extra: Parameters<typeof fakeApi>[0] = {}) {
  const api = fakeApi({ 'GET /api/aircraft': ok(AIRCRAFT), [`GET ${FINDINGS}`]: ok(findings), 'GET /api/aircraft/DEMO-9001/assets': ok([]), ...extra })
  render(<AircraftPage msn="DEMO-9001" />)
  return api
}

const card = async (name: string) => (await screen.findByRole('heading', { name })).closest('article')!

describe('AircraftPage', () => {
  it('shows the aircraft and its open findings with severity as text', async () => {
    setup([finding(), finding({ id: 2, ruleCode: 'LLP_REMAINING_MISMATCH', severity: 'CRITICAL' })])

    expect(await screen.findByText(/Atlantic Example Air/)).toBeInTheDocument()
    const serial = await card('Serial number changed')
    expect(within(serial).getByText('WARNING')).toBeInTheDocument()
    expect(within(serial).getByText(/Engine ESN-DEMO-001 \(ENG1\)/)).toBeInTheDocument()
    expect(within(await card('Stated remaining life does not add up')).getByText('CRITICAL')).toBeInTheDocument()
  })

  it('keeps the order the API gives (most severe first)', async () => {
    setup([
      finding({ id: 2, ruleCode: 'LLP_REMAINING_MISMATCH', severity: 'CRITICAL' }),
      finding({ id: 1 }),
    ])

    await screen.findByText('Serial number changed')
    expect(screen.getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Stated remaining life does not add up',
      'Serial number changed',
    ])
  })

  it('filters by status and counts each tab', async () => {
    setup([
      finding({ id: 1 }),
      finding({ id: 2, status: 'CONFIRMED', ruleCode: 'LLP_PART_MISSING', reviewedBy: 'a.reviewer' }),
    ])

    expect(await screen.findByRole('tab', { name: 'Open (1)' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tab', { name: 'Confirmed (1)' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Dismissed (0)' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'All (2)' })).toBeInTheDocument()
    expect(screen.queryByText('Part missing from current sheet')).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('tab', { name: 'Confirmed (1)' }))
    expect(screen.getByText('Part missing from current sheet')).toBeInTheDocument()
    expect(screen.queryByText('Serial number changed')).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('tab', { name: 'Dismissed (0)' }))
    expect(screen.getByText('No findings with this status.')).toBeInTheDocument()
  })

  it('highlights the value that changed between the sheets, and only that one', async () => {
    setup([finding()])

    const table = within(await card('Serial number changed')).getByRole('table')
    const serialRow = within(table).getByRole('row', { name: /Serial number/ })
    expect(serialRow).toHaveClass('changed')
    expect(within(serialRow).getByText(/\(changed\)/)).toBeInTheDocument()
    expect(within(table).getByRole('row', { name: /Part number/ })).not.toHaveClass('changed')
  })

  it('shows only the sheet a one-sided finding is about, never implying the other side is missing', async () => {
    setup([finding({ ruleCode: 'LLP_REMAINING_MISMATCH', severity: 'CRITICAL', accepted: null })])

    const table = within(await card('Stated remaining life does not add up')).getByRole('table')
    expect(within(table).getAllByRole('columnheader').map((h) => h.textContent)).toEqual(['', 'Current sheet'])
    expect(within(table).queryByText(/Not on sheet/)).not.toBeInTheDocument()
    expect(within(table).queryByText(/\(changed\)/)).not.toBeInTheDocument()
  })

  it('shows the evidence only when asked', async () => {
    setup([finding()])

    const c = await card('Serial number changed')
    expect(within(c).queryByRole('table', { name: 'Evidence' })).not.toBeInTheDocument()
    await userEvent.click(within(c).getByRole('button', { name: 'Show evidence' }))
    const evidence = within(c).getByRole('table', { name: 'Evidence' })
    expect(within(evidence).getByRole('row', { name: /Current serial number SN-DEMO-777-3/ })).toBeInTheDocument()
  })

  it('runs the checks, reports per engine, and reloads the findings', async () => {
    const api = setup([], {
      'POST /api/aircraft/DEMO-9001/rules/run': ok({
        msn: 'DEMO-9001',
        created: 1,
        alreadyKnown: 0,
        assets: [
          { assetSerialNumber: 'ESN-DEMO-001', position: 'ENG1', created: 1, alreadyKnown: 0, note: null },
          { assetSerialNumber: 'ESN-DEMO-002', position: 'ENG2', created: 0, alreadyKnown: 0, note: null },
        ],
      }),
    })
    expect(await screen.findByText(/No findings yet/)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Run checks' }))

    const results = await screen.findByRole('list', { name: 'Check results' })
    expect(within(results).getByText('ENG1 ESN-DEMO-001: 1 new, 0 already known')).toBeInTheDocument()
    expect(within(results).getByText('ENG2 ESN-DEMO-002: nothing found')).toBeInTheDocument()
    expect(api.calls.filter((c) => c.url === FINDINGS)).toHaveLength(2)
  })

  it('shows a reviewed finding’s decision instead of the review form', async () => {
    setup([
      finding({
        status: 'DISMISSED',
        reviewedBy: 'a.reviewer',
        reviewerRole: 'Records specialist',
        reviewedAt: '2026-12-30T11:00:00Z',
        reviewNote: 'Replacement documented',
      }),
    ])
    await userEvent.click(await screen.findByRole('tab', { name: 'Dismissed (1)' }))

    const c = await card('Serial number changed')
    expect(within(c).getByText(/Dismissed by a.reviewer \(Records specialist\)/)).toBeInTheDocument()
    expect(within(c).getByText(/Replacement documented/)).toBeInTheDocument()
    expect(within(c).queryByRole('form')).not.toBeInTheDocument()
  })

  it('shows the API’s message when the aircraft does not exist', async () => {
    fakeApi({
      'GET /api/aircraft': ok(AIRCRAFT),
      'GET /api/aircraft/0000/findings': () => ({ status: 404, body: { detail: 'No aircraft with MSN 0000' } }),
    })
    render(<AircraftPage msn="0000" />)

    expect(await screen.findByRole('alert')).toHaveTextContent('No aircraft with MSN 0000')
  })
})
