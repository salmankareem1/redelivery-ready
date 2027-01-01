import { useEffect, useState } from 'react'
import { api, type AircraftRisk, type RiskLevel } from './api.ts'
import { aircraftHref } from './useHashRoute.ts'

const LEVEL_NAMES: Record<Exclude<RiskLevel, 'NONE'>, string> = { HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' }

export default function PortfolioPage() {
  const [aircraft, setAircraft] = useState<AircraftRisk[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api.portfolioRisk().then(setAircraft).catch((e: Error) => setError(e.message))
  }, [])

  return (
    <>
      <h1>Redelivery Ready</h1>
      <p className="sub">Aircraft due for lease return, most urgent first. Select one to see its findings.</p>

      {error && <p className="error" role="alert">{error}</p>}
      {!aircraft && !error && <p className="empty">Loading…</p>}

      {aircraft && (
        <>
          <table>
            <thead>
              <tr>
                <th>Aircraft</th>
                <th>Lessee</th>
                <th>Scheduled return</th>
                <th>Priority</th>
                <th>Why</th>
              </tr>
            </thead>
            <tbody>
              {aircraft.map((a) => (
                <tr key={a.msn}>
                  <td className="msn">
                    <a href={aircraftHref(a.msn)}>{a.msn}</a>
                    <span className="days">{a.model}</span>
                  </td>
                  <td>{a.lessee}</td>
                  <td>
                    {a.scheduledRedeliveryDate}
                    <span className="days">{daysText(a.daysToReturn)}</span>
                  </td>
                  <td>
                    <Priority risk={a} />
                  </td>
                  <td>
                    <Why risk={a} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">
            The score ranks aircraft by their findings and how close the return is. It is not a probability of delay,
            and it covers only life-limited engine parts. The weights are this project&apos;s own judgement.
          </p>
        </>
      )}
    </>
  )
}

/** An aircraft with gaps never shows as clear, whatever its score. */
function Priority({ risk }: { risk: AircraftRisk }) {
  return (
    <div className="priority">
      {risk.level !== 'NONE' && (
        <span className={`badge level-${risk.level.toLowerCase()}`}>
          {LEVEL_NAMES[risk.level]} · {risk.score}
        </span>
      )}
      {risk.gaps.length > 0 && <span className="badge not-assessed">Not fully assessed</span>}
      {risk.level === 'NONE' && risk.gaps.length === 0 && <span>Nothing outstanding</span>}
    </div>
  )
}

function Why({ risk }: { risk: AircraftRisk }) {
  const n = risk.outdatedFindings
  if (risk.reasons.length + risk.gaps.length + n === 0) return <>No open or confirmed findings</>
  return (
    <ul className="why">
      {risk.reasons.map((r) => (
        <li key={r}>{r}</li>
      ))}
      {risk.gaps.map((g) => (
        <li key={g} className="gap">{g}</li>
      ))}
      {n > 0 && (
        <li>{n === 1 ? '1 finding from older sheets is not counted' : `${n} findings from older sheets are not counted`}</li>
      )}
    </ul>
  )
}

function daysText(days: number): string {
  if (days === 0) return 'due today'
  const length = Math.abs(days) === 1 ? '1 day' : `${Math.abs(days)} days`
  return days < 0 ? `${length} overdue` : `in ${length}`
}
