import { useEffect, useState } from 'react'
import './App.css'

type Aircraft = {
  id: number
  msn: string
  aircraftType: string
  lessee: string
  scheduledRedeliveryDate: string
}

export default function App() {
  const [aircraft, setAircraft] = useState<Aircraft[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetch('/api/aircraft')
      .then((res) => {
        if (!res.ok) throw new Error(`HTTP ${res.status}`)
        return res.json() as Promise<Aircraft[]>
      })
      .then(setAircraft)
      .catch((e: Error) => setError(e.message))
  }, [])

  return (
    <main className="page">
      <h1>Redelivery Ready</h1>
      <p className="sub">Portfolio of aircraft due for lease return (synthetic data)</p>

      {error && <p className="error">Could not reach the backend: {error}</p>}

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
              <td>{a.msn}</td>
              <td>{a.aircraftType}</td>
              <td>{a.lessee}</td>
              <td>{a.scheduledRedeliveryDate}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </main>
  )
}
