import { useState, type FormEvent } from 'react'
import { api, type DelayCost, type DelayCostRequest } from './api.ts'

const FIELDS: { key: keyof DelayCostRequest; label: string; step: string }[] = [
  { key: 'dailyRent', label: 'Daily rent', step: '0.01' },
  { key: 'otherDailyCosts', label: 'Other daily costs', step: '0.01' },
  { key: 'lowDays', label: 'Days late: low', step: '1' },
  { key: 'expectedDays', label: 'Days late: expected', step: '1' },
  { key: 'highDays', label: 'Days late: high', step: '1' },
]

type Figures = Record<keyof DelayCostRequest, string>
const EMPTY: Figures = { dailyRent: '', otherDailyCosts: '', lowDays: '', expectedDays: '', highDays: '' }

const money = (n: number) => n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** What a late return would cost, from the user's own figures. Starts empty: there are no reliable defaults. */
export default function DelayCostForm() {
  const [figures, setFigures] = useState(EMPTY)
  const [result, setResult] = useState<DelayCost | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  function change(key: keyof DelayCostRequest, value: string) {
    setFigures({ ...figures, [key]: value })
    setResult(null) // never show a cost next to figures it wasn't worked out from
    setError(null)
  }

  async function calculate(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const number = (s: string) => (s.trim() === '' ? null : Number(s))
      setResult(
        await api.delayCost({
          dailyRent: number(figures.dailyRent),
          otherDailyCosts: number(figures.otherDailyCosts),
          lowDays: number(figures.lowDays),
          expectedDays: number(figures.expectedDays),
          highDays: number(figures.highDays),
        }),
      )
    } catch (e) {
      setResult(null)
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section aria-labelledby="delay-cost">
      <h2 id="delay-cost">Cost of delay</h2>
      <p className="hint">
        What it would cost if this aircraft came back late: days late × (daily rent + other daily costs, such as
        storage). Use your own figures, all in one currency. They are not saved.
      </p>
      <form className="upload" onSubmit={calculate} noValidate>
        {FIELDS.map((f) => (
          <label key={f.key}>
            {f.label}
            <input
              type="number"
              min="0"
              step={f.step}
              value={figures[f.key]}
              disabled={busy}
              onChange={(e) => change(f.key, e.target.value)}
            />
          </label>
        ))}
        <button type="submit" disabled={busy}>
          Calculate
        </button>
        {error && <p className="error" role="alert">{error}</p>}
      </form>
      {result && (
        <>
          <table aria-label="Cost of delay">
            <thead>
              <tr>
                <th>Case</th>
                <th>Days late</th>
                <th>Cost</th>
              </tr>
            </thead>
            <tbody>
              {(['low', 'expected', 'high'] as const).map((c) => (
                <tr key={c}>
                  <th scope="row">{c[0].toUpperCase() + c.slice(1)}</th>
                  <td>{result[c].days}</td>
                  <td>{money(result[c].cost)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">
            {money(result.costPerDay)} per day. This only multiplies the figures you entered. It does not predict how
            late the aircraft will be.
          </p>
        </>
      )}
    </section>
  )
}
