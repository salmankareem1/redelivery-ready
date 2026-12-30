import { useEffect, useState } from 'react'
import { api, type Aircraft } from './api.ts'
import { aircraftHref } from './useHashRoute.ts'

export default function PortfolioPage() {
  const [aircraft, setAircraft] = useState<Aircraft[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api.listAircraft().then(setAircraft).catch((e: Error) => setError(e.message))
  }, [])

  return (
    <>
      <h1>Redelivery Ready</h1>
      <p className="sub">Portfolio of aircraft due for lease return. Select an aircraft to see its findings.</p>

      {error && <p className="error" role="alert">{error}</p>}

      <table>
        <thead>
          <tr>
            <th>MSN</th>
            <th>Type</th>
            <th>Lessee</th>
            <th>Scheduled redelivery</th>
          </tr>
        </thead>
        <tbody>
          {aircraft.map((a) => (
            <tr key={a.id}>
              <td>
                <a href={aircraftHref(a.msn)}>{a.msn}</a>
              </td>
              <td>{a.model}</td>
              <td>{a.lessee}</td>
              <td>{a.scheduledRedeliveryDate}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  )
}
