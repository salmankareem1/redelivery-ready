import { useEffect, useState } from 'react'
import { api, type ReviewItem } from './api.ts'
import { daysText, ruleName, sheetKindName } from './labels.ts'
import { aircraftHref, sheetHref } from './useHashRoute.ts'

/** Everything waiting for a person's decision, across all aircraft, in the order the server ranked it. */
export default function ReviewFirst() {
  const [items, setItems] = useState<ReviewItem[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api.portfolioReviews().then(setItems).catch((e: Error) => setError(e.message))
  }, [])

  return (
    <section aria-labelledby="review-first">
      <h2 id="review-first">Review first{items && items.length > 0 && ` (${items.length})`}</h2>
      {error && <p className="error" role="alert">{error}</p>}
      {items?.length === 0 && (
        <p className="empty">
          Nothing is waiting for a decision. An aircraft marked “Not fully assessed” may still have problems nobody
          has raised.
        </p>
      )}
      {items && items.length > 0 && (
        <>
          <table>
            <thead>
              <tr>
                <th>Decision needed</th>
                <th>Aircraft</th>
                <th>Engine</th>
                <th>Return</th>
                <th>Urgency</th>
              </tr>
            </thead>
            <tbody>
              {items.map((i) => (
                <tr key={`${i.kind}-${i.id}`}>
                  <td>
                    <Decision item={i} />
                  </td>
                  <td className="msn">{i.msn}</td>
                  <td>{i.assetSerialNumber ?? '—'}</td>
                  <td>{daysText(i.daysToReturn)}</td>
                  <td>{i.urgency}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">
            Urgency uses the same points and multipliers as the priority score. A sheet waiting for review counts as an
            open critical finding, because nobody knows yet what it will show.
          </p>
        </>
      )}
    </section>
  )
}

function Decision({ item }: { item: ReviewItem }) {
  if (item.kind === 'SHEET') {
    return (
      <>
        <span className="badge">SHEET</span>{' '}
        <a href={sheetHref(item.msn, item.documentId)}>Review the {sheetKindName(item.sheetKind).toLowerCase()} sheet</a>
        <span className="days">dated {item.sheetDate}</span>
      </>
    )
  }
  return (
    <>
      <span className={`badge sev-${item.severity.toLowerCase()}`}>{item.severity}</span>{' '}
      <a href={aircraftHref(item.msn)}>{ruleName(item.ruleCode)}</a>
      {item.partNumber && <span className="days">part {item.partNumber}</span>}
    </>
  )
}
