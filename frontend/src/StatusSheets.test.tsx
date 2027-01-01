import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { SheetDocument } from './api.ts'
import StatusSheets from './StatusSheets.tsx'
import { fakeApi, ok, sheetDocument } from './test/fakeApi.ts'

const ASSETS = [
  { id: 1, assetType: 'ENGINE', serialNumber: 'ESN-DEMO-001', model: null, position: 'ENG1' },
  { id: 2, assetType: 'ENGINE', serialNumber: 'ESN-DEMO-002', model: null, position: 'ENG2' },
]

function setup(documents: SheetDocument[], extra: Parameters<typeof fakeApi>[0] = {}) {
  const api = fakeApi({
    'GET /api/aircraft/DEMO-9001/assets': ok(ASSETS),
    'GET /api/assets/1/documents': ok(documents),
    'GET /api/assets/2/documents': ok([]),
    ...extra,
  })
  render(<StatusSheets msn="DEMO-9001" />)
  return api
}

const row = async (name: RegExp) => screen.findByRole('row', { name })

describe('StatusSheets', () => {
  it('shows each sheet’s state, and offers only the actions that state allows', async () => {
    setup([
      sheetDocument({ id: 1, fileName: 'new.pdf', readingStatus: 'UPLOADED', sheetReviewStatus: null }),
      sheetDocument({ id: 2, fileName: 'waiting.pdf' }),
      sheetDocument({ id: 3, fileName: 'accepted.pdf', sheetReviewStatus: 'ACCEPTED' }),
      sheetDocument({ id: 4, fileName: 'rejected.pdf', sheetReviewStatus: 'REJECTED' }),
      sheetDocument({ id: 5, fileName: 'failed.pdf', readingStatus: 'FAILED', errorMessage: 'Wrong engine', sheetReviewStatus: null }),
    ])

    const fresh = within(await row(/new.pdf Not read yet/))
    expect(fresh.getByRole('button', { name: 'Read with AI' })).toBeInTheDocument()
    expect(fresh.queryByRole('link')).not.toBeInTheDocument()

    const waiting = within(await row(/waiting.pdf Waiting for review/))
    expect(waiting.getByRole('link', { name: 'Review' })).toHaveAttribute('href', '#/aircraft/DEMO-9001/documents/2')
    expect(waiting.queryByRole('button')).not.toBeInTheDocument()

    const accepted = within(await row(/accepted.pdf Accepted/))
    expect(accepted.getByRole('link', { name: 'View' })).toBeInTheDocument()
    expect(accepted.queryByRole('button')).not.toBeInTheDocument()

    expect(within(await row(/rejected.pdf Rejected/)).getByRole('button', { name: 'Read again' })).toBeInTheDocument()
    expect(within(await row(/failed.pdf Could not be read: Wrong engine/)).getByRole('button', { name: 'Read again' })).toBeInTheDocument()
  })

  it('uploads the chosen file for the chosen engine and kind', async () => {
    const api = setup([], { 'POST /api/assets/2/documents': ok(sheetDocument()) })
    const file = new File(['%PDF-'], 'demo.pdf', { type: 'application/pdf' })

    await userEvent.selectOptions(await screen.findByLabelText('Engine'), '2')
    await userEvent.selectOptions(screen.getByLabelText('Kind of sheet'), 'LAST_ACCEPTED')
    await userEvent.upload(screen.getByLabelText(/^File/), file)
    await userEvent.click(screen.getByRole('button', { name: 'Upload' }))

    expect(api.posts()).toHaveLength(1)
    expect(api.posts()[0].body).toMatchObject({ sheetKind: 'LAST_ACCEPTED', file: { name: 'demo.pdf' } })
  })

  it('does not guess the engine or kind: nothing is sent until all are chosen', async () => {
    const api = setup([])

    await userEvent.upload(await screen.findByLabelText(/^File/), new File(['%PDF-'], 'demo.pdf', { type: 'application/pdf' }))
    await userEvent.click(screen.getByRole('button', { name: 'Upload' }))

    expect(screen.getByRole('alert')).toHaveTextContent('Choose the engine, the kind of sheet and a file.')
    expect(api.posts()).toHaveLength(0)
  })

  it('shows why reading was refused, e.g. because it is turned off', async () => {
    setup([sheetDocument({ readingStatus: 'UPLOADED', sheetReviewStatus: null })], {
      'POST /api/documents/7/read': () => ({ status: 503, body: { detail: 'Reading is turned off' } }),
    })

    await userEvent.click(await screen.findByRole('button', { name: 'Read with AI' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Reading is turned off')
  })

  it('keeps checking while a sheet is being read', async () => {
    let reads = 0
    setup([], {
      'GET /api/assets/1/documents': () => ({
        status: 200,
        body: [sheetDocument(reads++ === 0 ? { readingStatus: 'READING', sheetReviewStatus: null } : {})],
      }),
    })

    expect(await screen.findByText('Reading…')).toBeInTheDocument()
    expect(await screen.findByText('Waiting for review', {}, { timeout: 4000 })).toBeInTheDocument()
  })
})
