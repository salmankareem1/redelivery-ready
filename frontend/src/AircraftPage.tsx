import { useCallback, useEffect, useState } from 'react'
import { api, type Aircraft, type Finding, type FindingStatus, type RulesRun } from './api.ts'
import FindingCard from './FindingCard.tsx'
import DelayCostForm from './DelayCostForm.tsx'
import StatusSheets from './StatusSheets.tsx'

type Filter = FindingStatus | 'ALL'

const FILTERS: { value: Filter; label: string }[] = [
  { value: 'OPEN', label: 'Open' },
  { value: 'CONFIRMED', label: 'Confirmed' },
  { value: 'DISMISSED', label: 'Dismissed' },
  { value: 'ALL', label: 'All' },
]

export default function AircraftPage({ msn }: { msn: string }) {
  const [aircraft, setAircraft] = useState<Aircraft | null>(null)
  const [findings, setFindings] = useState<Finding[] | null>(null)
  const [filter, setFilter] = useState<Filter>('OPEN')
  const [error, setError] = useState<string | null>(null)
  const [run, setRun] = useState<RulesRun | null>(null)
  const [running, setRunning] = useState(false)

  const loadFindings = useCallback(
    () =>
      api
        .listFindings(msn)
        .then((f) => {
          setFindings(f)
          setError(null)
        })
        .catch((e: Error) => setError(e.message)),
    [msn],
  )

  useEffect(() => {
    // No single-aircraft endpoint yet; the portfolio is small, so pick it from the list.
    api
      .listAircraft()
      .then((list) => setAircraft(list.find((a) => a.msn === msn) ?? null))
      .catch(() => setAircraft(null))
    void loadFindings()
  }, [msn, loadFindings])

  async function runChecks() {
    setRunning(true)
    try {
      setRun(await api.runRules(msn))
      await loadFindings()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setRunning(false)
    }
  }

  const count = (f: Filter) => (findings ?? []).filter((x) => f === 'ALL' || x.status === f).length
  const shown = (findings ?? []).filter((x) => filter === 'ALL' || x.status === filter)

  return (
    <>
      <p>
        <a href="#/">← Portfolio</a>
      </p>
      <h1>MSN {msn}</h1>
      {aircraft && (
        <p className="sub">
          {aircraft.manufacturer} {aircraft.model} · Lessee {aircraft.lessee} · Scheduled redelivery{' '}
          {aircraft.scheduledRedeliveryDate}
        </p>
      )}

      {aircraft && <StatusSheets msn={msn} />}

      <h2>Findings</h2>
      <section className="run">
        <button type="button" onClick={runChecks} disabled={running}>
          {running ? 'Running checks…' : 'Run checks'}
        </button>
        {run && (
          <ul className="run-result" aria-label="Check results">
            {run.assets.map((a) => (
              <li key={a.assetSerialNumber}>
                {a.position ?? 'Off-wing'} {a.assetSerialNumber}:{' '}
                {a.note ??
                  (a.created === 0 && a.alreadyKnown === 0
                    ? 'nothing found'
                    : `${a.created} new, ${a.alreadyKnown} already known`)}
              </li>
            ))}
          </ul>
        )}
      </section>

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      <div className="tabs" role="tablist" aria-label="Filter findings by status">
        {FILTERS.map((f) => (
          <button
            key={f.value}
            type="button"
            role="tab"
            aria-selected={filter === f.value}
            className={filter === f.value ? 'tab active' : 'tab'}
            onClick={() => setFilter(f.value)}
          >
            {f.label} ({count(f.value)})
          </button>
        ))}
      </div>

      {findings === null && !error && <p>Loading findings…</p>}
      {findings !== null && shown.length === 0 && (
        <p className="empty">
          {findings.length === 0
            ? 'No findings yet. Run checks to compare the current LLP sheets with the last accepted ones.'
            : 'No findings with this status.'}
        </p>
      )}
      {shown.map((f) => (
        <FindingCard key={f.id} finding={f} onReviewed={loadFindings} />
      ))}

      {aircraft && <DelayCostForm />}
    </>
  )
}
