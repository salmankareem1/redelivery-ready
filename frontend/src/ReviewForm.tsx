import { useState } from 'react'
import { api } from './api.ts'

type Decision = 'confirm' | 'dismiss'

const NAME_KEY = 'redelivery.reviewer.name'
const ROLE_KEY = 'redelivery.reviewer.role'

/**
 * Confirm or dismiss one finding. A decision is final, so it is asked twice. The reviewer's name and
 * role are remembered in this browser only; they are not verified (no sign-in yet).
 */
export default function ReviewForm({ findingId, onReviewed }: { findingId: number; onReviewed: () => void }) {
  const [name, setName] = useState(() => localStorage.getItem(NAME_KEY) ?? '')
  const [role, setRole] = useState(() => localStorage.getItem(ROLE_KEY) ?? '')
  const [note, setNote] = useState('')
  const [pending, setPending] = useState<Decision | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  function ask(decision: Decision) {
    if (!name.trim()) {
      setError('Enter your name to review this finding.')
      return
    }
    if (decision === 'dismiss' && !note.trim()) {
      setError('A note is required to dismiss a finding.')
      return
    }
    setError(null)
    setPending(decision)
  }

  async function submit() {
    if (!pending) return
    setSaving(true)
    const review = { reviewedBy: name.trim(), reviewerRole: role.trim(), note: note.trim() }
    try {
      await (pending === 'confirm' ? api.confirm(findingId, review) : api.dismiss(findingId, review))
      localStorage.setItem(NAME_KEY, review.reviewedBy)
      localStorage.setItem(ROLE_KEY, review.reviewerRole)
      onReviewed()
    } catch (e) {
      setError((e as Error).message)
      setPending(null)
    } finally {
      setSaving(false)
    }
  }

  const id = (field: string) => `review-${findingId}-${field}`

  return (
    <form className="review" onSubmit={(e) => e.preventDefault()} aria-label="Review this finding">
      <div className="fields">
        <label htmlFor={id('name')}>Your name</label>
        <input id={id('name')} value={name} onChange={(e) => setName(e.target.value)} disabled={pending !== null} />
        <label htmlFor={id('role')}>Role</label>
        <input
          id={id('role')}
          value={role}
          placeholder="e.g. Records specialist"
          onChange={(e) => setRole(e.target.value)}
          disabled={pending !== null}
        />
        <label htmlFor={id('note')}>Note (required to dismiss)</label>
        <textarea id={id('note')} value={note} onChange={(e) => setNote(e.target.value)} disabled={pending !== null} />
      </div>

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      {pending === null ? (
        <div className="actions">
          <button type="button" onClick={() => ask('confirm')}>
            Confirm
          </button>
          <button type="button" className="secondary" onClick={() => ask('dismiss')}>
            Dismiss
          </button>
        </div>
      ) : (
        <div className="confirm-step" role="group" aria-label="Final check">
          <p>
            This decision is final. {pending === 'confirm' ? 'Confirm' : 'Dismiss'} this finding?
          </p>
          <button type="button" onClick={submit} disabled={saving}>
            {saving ? 'Saving…' : pending === 'confirm' ? 'Yes, confirm finding' : 'Yes, dismiss finding'}
          </button>
          <button type="button" className="secondary" onClick={() => setPending(null)} disabled={saving}>
            Cancel
          </button>
        </div>
      )}
    </form>
  )
}
