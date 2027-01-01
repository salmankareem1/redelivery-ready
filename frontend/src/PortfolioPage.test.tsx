import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { AircraftRisk } from './api.ts'
import PortfolioPage from './PortfolioPage.tsx'
import { fakeApi, ok } from './test/fakeApi.ts'

function risk(overrides: Partial<AircraftRisk> = {}): AircraftRisk {
  return {
    msn: 'DEMO-9001',
    model: 'A320-200',
    lessee: 'Atlantic Example Air',
    scheduledRedeliveryDate: '2027-06-30',
    daysToReturn: 180,
    score: 40,
    level: 'HIGH',
    reasons: ['1 open critical finding: 20 points', 'Return in 180 days: ×2'],
    gaps: [],
    outdatedFindings: 0,
    ...overrides,
  }
}

const CLEAR: Partial<AircraftRisk> = { score: 0, level: 'NONE', reasons: [] }

function setup(...aircraft: AircraftRisk[]) {
  fakeApi({ 'GET /api/portfolio/risk': ok(aircraft), 'GET /api/portfolio/reviews': ok([]) })
  render(<PortfolioPage />)
}

const row = async (msn: string) => (await screen.findByRole('link', { name: msn })).closest('tr')!

describe('PortfolioPage', () => {
  it('shows the level, the score and the reasons, and links to the aircraft', async () => {
    setup(risk())

    const r = within(await row('DEMO-9001'))
    expect(r.getByText('High · 40')).toBeInTheDocument()
    expect(r.getByText('1 open critical finding: 20 points')).toBeInTheDocument()
    expect(r.getByText('Return in 180 days: ×2')).toBeInTheDocument()
    expect(r.getByText('in 180 days')).toBeInTheDocument()
    expect(r.queryByText('Not fully assessed')).not.toBeInTheDocument()
    expect(r.getByRole('link')).toHaveAttribute('href', '#/aircraft/DEMO-9001')
  })

  it('keeps the order the server ranked them in', async () => {
    setup(risk({ msn: 'DEMO-3' }), risk({ msn: 'DEMO-1' }), risk({ msn: 'DEMO-2' }))

    await row('DEMO-3')
    expect(screen.getAllByRole('link').map((l) => l.textContent)).toEqual(['DEMO-3', 'DEMO-1', 'DEMO-2'])
  })

  it('never shows an aircraft with something missing as clear', async () => {
    setup(risk({ ...CLEAR, gaps: ['ESN-DEMO-001: no accepted current sheet'] }))

    const r = within(await row('DEMO-9001'))
    expect(r.getByText('Not fully assessed')).toBeInTheDocument()
    expect(r.getByText('ESN-DEMO-001: no accepted current sheet')).toBeInTheDocument()
    expect(r.queryByText('Nothing outstanding')).not.toBeInTheDocument()
  })

  it('shows both the score and the gap when there are both', async () => {
    setup(risk({ gaps: ['ESN-DEMO-002: no accepted current sheet'] }))

    const r = within(await row('DEMO-9001'))
    expect(r.getByText('High · 40')).toBeInTheDocument()
    expect(r.getByText('Not fully assessed')).toBeInTheDocument()
  })

  it('says so when nothing is outstanding', async () => {
    setup(risk(CLEAR))

    const r = within(await row('DEMO-9001'))
    expect(r.getByText('Nothing outstanding')).toBeInTheDocument()
    expect(r.getByText('No open or confirmed findings')).toBeInTheDocument()
  })

  it('mentions findings that no longer count', async () => {
    setup(risk({ ...CLEAR, outdatedFindings: 2 }))

    expect(await screen.findByText('2 findings from older sheets are not counted')).toBeInTheDocument()
  })

  it('says when a return is due or overdue', async () => {
    setup(risk({ msn: 'DEMO-1', daysToReturn: -1 }), risk({ msn: 'DEMO-2', daysToReturn: 0 }))

    expect(within(await row('DEMO-1')).getByText('1 day overdue')).toBeInTheDocument()
    expect(within(await row('DEMO-2')).getByText('due today')).toBeInTheDocument()
  })

  it('shows an error instead of an empty list', async () => {
    fakeApi({
      'GET /api/portfolio/risk': () => ({ status: 500, body: { detail: 'Database is down' } }),
      'GET /api/portfolio/reviews': ok([]),
    })
    render(<PortfolioPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Database is down')
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })
})
