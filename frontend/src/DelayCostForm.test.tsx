import { fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { DelayCost } from './api.ts'
import DelayCostForm from './DelayCostForm.tsx'
import { fakeApi, ok } from './test/fakeApi.ts'

// Made-up round numbers, not real lease figures.
const RESULT: DelayCost = {
  costPerDay: 1200.5,
  low: { days: 10, cost: 12005 },
  expected: { days: 30, cost: 36015 },
  high: { days: 90, cost: 108045 },
}
const money = (n: number) => n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })

function fill() {
  for (const [label, value] of [
    ['Daily rent', '1000.5'],
    ['Other daily costs', '200'],
    ['Days late: low', '10'],
    ['Days late: expected', '30'],
    ['Days late: high', '90'],
  ]) {
    fireEvent.change(screen.getByLabelText(label), { target: { value } })
  }
}

const calculate = () => userEvent.click(screen.getByRole('button', { name: 'Calculate' }))

describe('DelayCostForm', () => {
  it('starts with no figures and no result', () => {
    fakeApi({})
    render(<DelayCostForm />)

    for (const input of screen.getAllByRole('spinbutton')) expect(input).toHaveValue(null)
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('sends each figure in its own field and shows the three cases', async () => {
    const api = fakeApi({ 'POST /api/delay-cost': ok(RESULT) })
    render(<DelayCostForm />)
    fill()
    await calculate()

    const table = await screen.findByRole('table', { name: 'Cost of delay' })
    expect(api.posts()[0].body).toEqual({
      dailyRent: 1000.5, otherDailyCosts: 200, lowDays: 10, expectedDays: 30, highDays: 90,
    })
    for (const [name, c] of [['Low', RESULT.low], ['Expected', RESULT.expected], ['High', RESULT.high]] as const) {
      const row = within(within(table).getByRole('rowheader', { name }).closest('tr')!)
      expect(row.getByText(String(c.days))).toBeInTheDocument()
      expect(row.getByText(money(c.cost))).toBeInTheDocument()
    }
  })

  it('sends an empty field as missing, not as 0, and shows the reason', async () => {
    const api = fakeApi({
      'POST /api/delay-cost': () => ({ status: 400, body: { detail: 'Enter the daily rent' } }),
    })
    render(<DelayCostForm />)
    await calculate()

    expect(await screen.findByRole('alert')).toHaveTextContent('Enter the daily rent')
    expect(api.posts()[0].body).toMatchObject({ dailyRent: null, otherDailyCosts: null, lowDays: null })
  })

  it('removes the result as soon as a figure changes', async () => {
    fakeApi({ 'POST /api/delay-cost': ok(RESULT) })
    render(<DelayCostForm />)
    fill()
    await calculate()
    await screen.findByRole('table')

    await userEvent.type(screen.getByLabelText('Daily rent'), '0')

    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })
})
