import { useState } from 'react'
import type { Finding, LineView } from './api.ts'
import { evidenceLabel, formatDateTime, ruleName } from './labels.ts'
import ReviewForm from './ReviewForm.tsx'

function differs(a: string | null | undefined, b: string | null | undefined) {
  return a != null && b != null && a !== b
}

const FIELDS: { label: string; get: (l: LineView) => string | null; compare: boolean }[] = [
  { label: 'Part number', get: (l) => l.partNumber, compare: true },
  { label: 'Serial number', get: (l) => l.serialNumber, compare: true },
  { label: 'Module', get: (l) => l.module, compare: true },
  { label: 'Sheet date', get: (l) => l.sheetDate, compare: false },
]

/**
 * The line(s) a finding is about. A finding about one sheet only shows that sheet: a missing side means
 * "not part of this finding", not "not on the sheet" (whether a part is missing is the rule's message).
 */
function Comparison({ accepted, current }: { accepted: LineView | null; current: LineView | null }) {
  const columns = [
    { title: 'Last accepted sheet', line: accepted },
    { title: 'Current sheet', line: current },
  ].filter((c): c is { title: string; line: LineView } => c.line !== null)

  return (
    <table className="compare">
      <thead>
        <tr>
          <th scope="col"></th>
          {columns.map((c) => (
            <th scope="col" key={c.title}>
              {c.title}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {FIELDS.map((field) => {
          const changed = field.compare && accepted !== null && current !== null
            && differs(field.get(accepted), field.get(current))
          return (
            <tr key={field.label} className={changed ? 'changed' : undefined}>
              <th scope="row">{field.label}</th>
              {columns.map((c, i) => (
                <td key={c.title}>
                  {field.get(c.line) ?? '—'}
                  {changed && i === columns.length - 1 && <span className="changed-label"> (changed)</span>}
                </td>
              ))}
            </tr>
          )
        })}
      </tbody>
    </table>
  )
}

export default function FindingCard({ finding, onReviewed }: { finding: Finding; onReviewed: () => void }) {
  const [showEvidence, setShowEvidence] = useState(false)
  const f = finding
  const titleId = `finding-${f.id}-title`

  return (
    <article className={`card sev-${f.severity.toLowerCase()}`} aria-labelledby={titleId}>
      <header className="card-head">
        <span className={`badge sev-${f.severity.toLowerCase()}`}>{f.severity}</span>
        <h2 id={titleId}>{ruleName(f.ruleCode)}</h2>
        <span className="status">{f.status}</span>
      </header>
      <p className="engine">
        Engine {f.assetSerialNumber ?? '—'}
        {f.assetPosition && ` (${f.assetPosition})`}
      </p>
      <p>{f.message}</p>

      {(f.current || f.accepted) && <Comparison accepted={f.accepted} current={f.current} />}

      <button type="button" className="link" aria-expanded={showEvidence} onClick={() => setShowEvidence(!showEvidence)}>
        {showEvidence ? 'Hide evidence' : 'Show evidence'}
      </button>
      {showEvidence && (
        <table className="evidence" aria-label="Evidence">
          <tbody>
            {Object.entries(f.evidence).map(([k, v]) => (
              <tr key={k}>
                <th scope="row">{evidenceLabel(k)}</th>
                <td>{String(v)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {f.status === 'OPEN' ? (
        <ReviewForm findingId={f.id} onReviewed={onReviewed} />
      ) : (
        <p className="decision">
          {f.status === 'CONFIRMED' ? 'Confirmed' : 'Dismissed'} by {f.reviewedBy}
          {f.reviewerRole && ` (${f.reviewerRole})`}
          {f.reviewedAt && ` on ${formatDateTime(f.reviewedAt)}`}
          {f.reviewNote && <>: “{f.reviewNote}”</>}
        </p>
      )}
    </article>
  )
}
