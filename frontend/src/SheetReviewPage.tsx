import { Fragment, useEffect, useState } from 'react'
import { api, documentFileUrl, type Sheet, type SheetDocument, type SheetLine } from './api.ts'
import { formatDateTime, limitUnitName, sheetKindName } from './labels.ts'
import { NAME_KEY } from './reviewer.ts'
import { aircraftHref } from './useHashRoute.ts'

/**
 * Compare what the AI read with the original document, then accept or reject the sheet. Values can't be edited:
 * a wrong reading is rejected, and the document read again.
 */
export default function SheetReviewPage({ msn, documentId }: { msn: string; documentId: number }) {
  const [document, setDocument] = useState<SheetDocument | null>(null)
  const [sheet, setSheet] = useState<Sheet | null>(null)
  const [checked, setChecked] = useState<ReadonlySet<number>>(new Set())
  const [page, setPage] = useState(1)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([api.getDocument(documentId), api.getSheet(documentId)])
      .then(([d, s]) => {
        setDocument(d)
        setSheet(s)
      })
      .catch((e: Error) => setError(e.message))
  }, [documentId])

  function toggle(id: number) {
    setChecked((before) => {
      const after = new Set(before)
      if (!after.delete(id)) after.add(id)
      return after
    })
  }

  const flagged = sheet?.lines.filter(needsCheck) ?? []
  const awaiting = sheet?.reviewStatus === 'AWAITING_REVIEW'

  return (
    <>
      <p>
        <a href={aircraftHref(msn)}>← MSN {msn}</a>
      </p>
      <h1>Review status sheet</h1>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {!error && !sheet && <p>Loading sheet…</p>}
      {sheet && document && (
        <>
          <p className="sub">
            Engine {sheet.assetSerialNumber} · {sheetKindName(sheet.sheetKind)} · {document.fileName}
          </p>
          <div className="review-layout">
            <section className="original" aria-label="Original document">
              {document.contentType === 'application/pdf' ? (
                // Remounted per page: a PDF viewer ignores a changed #page on a file it already shows
                <iframe key={page} title="Original document" src={`${documentFileUrl(documentId)}#page=${page}&navpanes=0`} />
              ) : (
                <img alt="Original document" src={documentFileUrl(documentId)} />
              )}
              <a href={documentFileUrl(documentId)} target="_blank" rel="noreferrer">
                Open in a new tab
              </a>
            </section>

            <section aria-label="What was read">
              <dl className="sheet-header">
                <Value label="Status date" value={sheet.asOfDate} />
                <Value label="Engine hours (TSN)" value={sheet.assetTsn} />
                <Value label="Engine cycles (CSN)" value={sheet.assetCsn} />
                <Value label="Thrust rating" value={sheet.thrustRating} />
              </dl>

              <p className={flagged.length > 0 ? 'flag-summary' : 'empty'}>
                {flagged.length === 0
                  ? 'No lines were flagged. Still compare the values with the document before accepting.'
                  : `${flagged.length} of ${sheet.lines.length} lines need checking against the document.`}
              </p>

              <div className="table-scroll">
                <table aria-label="Lines read from the document">
                  <thead>
                    <tr>
                      <th>Row</th>
                      <th>Part number</th>
                      <th>Serial number</th>
                      <th>Life limit</th>
                      <th>Used</th>
                      <th>Remaining</th>
                      <th>AI confidence</th>
                    </tr>
                  </thead>
                  <tbody>
                    {sheet.lines.map((l) => (
                      <Fragment key={l.id}>
                        <LineRow line={l} />
                        {needsCheck(l) && (
                          <tr className="flagged flag-reason">
                            <td></td>
                            <td colSpan={6}>
                              <p>{l.note ?? 'This line was not validated.'}</p>
                              <div className="actions">
                                {awaiting && (
                                  <label>
                                    <input type="checkbox" checked={checked.has(l.id)} onChange={() => toggle(l.id)} />{' '}
                                    I checked row {l.row ?? '?'} against the document
                                  </label>
                                )}
                                {document.contentType === 'application/pdf' && l.page !== null && l.page !== page && (
                                  <button type="button" className="link" onClick={() => setPage(l.page ?? 1)}>
                                    Show page {l.page}
                                  </button>
                                )}
                              </div>
                            </td>
                          </tr>
                        )}
                      </Fragment>
                    ))}
                  </tbody>
                </table>
              </div>

              {awaiting ? (
                <DecisionForm
                  sheetId={sheet.id}
                  flagged={flagged}
                  checked={checked}
                  onDecided={setSheet}
                />
              ) : (
                <Decision sheet={sheet} msn={msn} />
              )}
            </section>
          </div>
        </>
      )}
    </>
  )
}

/** Anything not positively validated needs a person, including a status this page doesn't know. */
function needsCheck(l: SheetLine): boolean {
  return l.validationStatus !== 'VALID'
}

function Value({ label, value }: { label: string; value: string | number | null }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value ?? <em>not read</em>}</dd>
    </div>
  )
}

function LineRow({ line }: { line: SheetLine }) {
  const limits = line.limits.length > 0 ? line.limits : [null]
  return limits.map((limit, i) => (
    <tr key={limit?.unit ?? 'none'} className={needsCheck(line) ? 'flagged' : undefined}>
      {i === 0 && (
        <>
          <td rowSpan={limits.length}>{line.row ?? '?'}</td>
          <td rowSpan={limits.length}>
            {line.partNumber ? <span className="ident">{line.partNumber}</span> : <em>not read</em>}
            <br />
            <small>{[line.description, line.module].filter(Boolean).join(' · ')}</small>
          </td>
          <td rowSpan={limits.length}>
            {line.serialNumber ? <span className="ident">{line.serialNumber}</span> : <em>not read</em>}
          </td>
        </>
      )}
      <td>
        {limit ? `${limit.limit} ${limitUnitName(limit.unit)}` : <em>not read</em>}
        {limit?.startDate && (
          <>
            <br />
            <small>from {limit.startDate}</small>
          </>
        )}
      </td>
      <td>{limit?.used ?? <em>not read</em>}</td>
      <td>{limit?.remaining ?? <em>not stated</em>}</td>
      {i === 0 && (
        <td rowSpan={limits.length}>{line.confidence === null ? '–' : `${Math.round(line.confidence * 100)}%`}</td>
      )}
    </tr>
  ))
}

function Decision({ sheet, msn }: { sheet: Sheet; msn: string }) {
  const accepted = sheet.reviewStatus === 'ACCEPTED'
  return (
    <div className="decision" role="status">
      <p>
        <strong>{accepted ? 'Accepted' : 'Rejected'}</strong> by {sheet.reviewedBy}
        {sheet.reviewedAt && ` on ${formatDateTime(sheet.reviewedAt)}`}
        {sheet.reviewNote && `: ${sheet.reviewNote}`}
      </p>
      <p>
        {accepted
          ? 'The checks can now use this sheet. '
          : 'The checks will not use this sheet. The document can be read again. '}
        <a href={aircraftHref(msn)}>{accepted ? 'Go and run the checks' : 'Back to the aircraft'}</a>
      </p>
    </div>
  )
}

type Choice = 'accept' | 'reject'

function DecisionForm({
  sheetId,
  flagged,
  checked,
  onDecided,
}: {
  sheetId: number
  flagged: SheetLine[]
  checked: ReadonlySet<number>
  onDecided: (sheet: Sheet) => void
}) {
  const [name, setName] = useState(() => localStorage.getItem(NAME_KEY) ?? '')
  const [note, setNote] = useState('')
  const [pending, setPending] = useState<Choice | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const unchecked = flagged.filter((l) => !checked.has(l.id))

  function problemWith(choice: Choice): string | null {
    if (!name.trim()) return 'Enter your name to review this sheet.'
    if (choice === 'reject' && !note.trim()) return 'A note is required to reject a sheet.'
    if (choice === 'accept' && unchecked.length > 0) {
      return `Check every flagged line first. Not checked yet: row ${unchecked.map((l) => l.row ?? '?').join(', ')}.`
    }
    return null
  }

  function ask(choice: Choice) {
    const problem = problemWith(choice)
    setError(problem)
    if (!problem) setPending(choice)
  }

  async function submit() {
    if (!pending) return
    // A box may have been unticked since the first click
    const problem = problemWith(pending)
    if (problem) {
      setError(problem)
      setPending(null)
      return
    }
    setSaving(true)
    const review = { reviewedBy: name.trim(), note: note.trim() }
    try {
      const decided = await (pending === 'accept'
        ? api.acceptSheet(sheetId, { ...review, checkedLineIds: flagged.map((l) => l.id) })
        : api.rejectSheet(sheetId, review))
      localStorage.setItem(NAME_KEY, review.reviewedBy)
      onDecided(decided)
    } catch (e) {
      setError((e as Error).message)
      setPending(null)
      setSaving(false)
    }
  }

  return (
    <form className="review" onSubmit={(e) => e.preventDefault()} aria-label="Review this sheet">
      <div className="fields">
        <label htmlFor="sheet-name">Your name</label>
        <input id="sheet-name" value={name} onChange={(e) => setName(e.target.value)} disabled={pending !== null} />
        <label htmlFor="sheet-note">Note (required to reject)</label>
        <textarea id="sheet-note" value={note} onChange={(e) => setNote(e.target.value)} disabled={pending !== null} />
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {pending === null ? (
        <div className="actions">
          <button type="button" onClick={() => ask('accept')}>
            Accept sheet
          </button>
          <button type="button" className="secondary" onClick={() => ask('reject')}>
            Reject sheet
          </button>
        </div>
      ) : (
        <div className="confirm-step" role="group" aria-label="Final check">
          <p>
            This decision is final.{' '}
            {pending === 'accept'
              ? 'Accept these values as what the document says?'
              : 'Reject this reading?'}
          </p>
          <button type="button" onClick={submit} disabled={saving}>
            {saving ? 'Saving…' : pending === 'accept' ? 'Yes, accept sheet' : 'Yes, reject sheet'}
          </button>
          <button type="button" className="secondary" onClick={() => setPending(null)} disabled={saving}>
            Cancel
          </button>
        </div>
      )}
    </form>
  )
}
