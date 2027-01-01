import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { Sheet } from './api.ts'
import SheetReviewPage from './SheetReviewPage.tsx'
import { fakeApi, ok, sheet, sheetDocument, sheetLine } from './test/fakeApi.ts'

const ACCEPT = 'POST /api/sheets/20/accept'
const REJECT = 'POST /api/sheets/20/reject'
const NOTE = 'Serial SN-DEMO-0O1-2 differs only by look-alike characters (O/0): likely misread'

const oneFlagged = () =>
  sheet({ lines: [sheetLine(1), sheetLine(2, { page: 2, validationStatus: 'NEEDS_REVIEW', note: NOTE })] })

function setup(s: Sheet, extra: Parameters<typeof fakeApi>[0] = {}, contentType = 'application/pdf') {
  const api = fakeApi({
    'GET /api/documents/7': ok(sheetDocument({ contentType })),
    'GET /api/documents/7/sheet': ok(s),
    ...extra,
  })
  render(<SheetReviewPage msn="DEMO-9001" documentId={7} />)
  return api
}

const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }))
const typeName = async () => userEvent.type(await screen.findByLabelText('Your name'), 'a.reviewer')

describe('SheetReviewPage', () => {
  it('shows the original next to what was read, with the reason only on flagged lines', async () => {
    setup(oneFlagged())

    expect(await screen.findByTitle('Original document')).toHaveAttribute('src', '/api/documents/7/file#page=1&navpanes=0')
    expect(screen.getByText('1 of 2 lines need checking against the document.')).toBeInTheDocument()
    expect(screen.getByText(NOTE)).toBeInTheDocument()
    expect(screen.getAllByRole('checkbox')).toHaveLength(1)
    const table = screen.getByRole('table', { name: 'Lines read from the document' })
    expect(within(table).getByRole('row', { name: /SN-DEMO-001-1/ })).not.toHaveClass('flagged')
    expect(within(table).getByRole('row', { name: /SN-DEMO-001-2 30000 cycles 15650 14350 98%/ })).toHaveClass('flagged')
  })

  it('opens the page a flagged line was read from', async () => {
    setup(oneFlagged())

    await click('Show page 2')

    expect(screen.getByTitle('Original document')).toHaveAttribute('src', '/api/documents/7/file#page=2&navpanes=0')
  })

  it('shows a scan as an image', async () => {
    setup(sheet(), {}, 'image/jpeg')

    expect(await screen.findByRole('img', { name: 'Original document' })).toHaveAttribute('src', '/api/documents/7/file')
  })

  it('will not accept while a flagged line is unchecked', async () => {
    const api = setup(oneFlagged())
    await typeName()

    await click('Accept sheet')

    expect(screen.getByRole('alert')).toHaveTextContent('Check every flagged line first. Not checked yet: row 2.')
    expect(api.posts()).toHaveLength(0)
  })

  it('notices a box unticked after the first click', async () => {
    const api = setup(oneFlagged())
    await typeName()
    await userEvent.click(screen.getByRole('checkbox'))
    await click('Accept sheet')
    await userEvent.click(screen.getByRole('checkbox'))

    await click('Yes, accept sheet')

    expect(screen.getByRole('alert')).toHaveTextContent('Not checked yet: row 2.')
    expect(api.posts()).toHaveLength(0)
  })

  it('accepts after the lines are checked and the final check, then shows the decision', async () => {
    const api = setup(oneFlagged(), {
      [ACCEPT]: ok(sheet({ reviewStatus: 'ACCEPTED', reviewedBy: 'a.reviewer', reviewedAt: '2026-12-30T11:00:00Z' })),
    })
    await typeName()
    await userEvent.click(screen.getByRole('checkbox'))
    await click('Accept sheet')
    expect(api.posts()).toHaveLength(0)

    await click('Yes, accept sheet')

    expect(await screen.findByRole('status')).toHaveTextContent('Accepted by a.reviewer')
    expect(api.posts()).toEqual([
      { method: 'POST', url: '/api/sheets/20/accept', body: { reviewedBy: 'a.reviewer', note: '', checkedLineIds: [102] } },
    ])
    expect(screen.queryByRole('form')).not.toBeInTheDocument()
  })

  it('rejects only with a note, and needs no boxes ticked', async () => {
    const api = setup(oneFlagged(), {
      [REJECT]: ok(sheet({ reviewStatus: 'REJECTED', reviewedBy: 'a.reviewer', reviewNote: 'Row 2 misread' })),
    })
    await typeName()
    await click('Reject sheet')
    expect(screen.getByRole('alert')).toHaveTextContent('A note is required to reject a sheet.')

    await userEvent.type(screen.getByLabelText(/^Note/), 'Row 2 misread')
    await click('Reject sheet')
    await click('Yes, reject sheet')

    expect(await screen.findByRole('status')).toHaveTextContent('Rejected by a.reviewer: Row 2 misread')
    expect(api.posts()[0].body).toEqual({ reviewedBy: 'a.reviewer', note: 'Row 2 misread' })
  })

  it('needs a reviewer name, and sends nothing after Cancel', async () => {
    const api = setup(sheet())
    await click('Accept sheet')
    expect(screen.getByRole('alert')).toHaveTextContent('Enter your name')

    await typeName()
    await click('Accept sheet')
    await click('Cancel')

    expect(screen.getByRole('button', { name: 'Accept sheet' })).toBeInTheDocument()
    expect(api.posts()).toHaveLength(0)
  })

  it('shows the API’s refusal when someone else decided first', async () => {
    setup(sheet(), { [ACCEPT]: () => ({ status: 409, body: { detail: 'Sheet 20 was already reviewed: REJECTED' } }) })
    await typeName()
    await click('Accept sheet')
    await click('Yes, accept sheet')

    expect(await screen.findByRole('alert')).toHaveTextContent('already reviewed: REJECTED')
  })

  it('treats a line that was never validated as needing a check', async () => {
    setup(sheet({ lines: [sheetLine(1, { validationStatus: 'PENDING' })] }))

    expect(await screen.findByText('This line was not validated.')).toBeInTheDocument()
    expect(screen.getByRole('checkbox')).toBeInTheDocument()
  })

  it('shows unread values as not read, never as blank', async () => {
    setup(sheet({ assetCsn: null, lines: [sheetLine(1, { serialNumber: null, validationStatus: 'NEEDS_REVIEW', note: 'No serial number' })] }))

    expect(await screen.findAllByText('not read')).toHaveLength(2)
  })
})
