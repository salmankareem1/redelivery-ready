import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import AircraftPage from './AircraftPage.tsx'
import { AIRCRAFT, fakeApi, finding, ok } from './test/fakeApi.ts'

function setup(review: Parameters<typeof fakeApi>[0] = {}) {
  const api = fakeApi({
    'GET /api/aircraft': ok(AIRCRAFT),
    'GET /api/aircraft/DEMO-9001/findings': ok([finding()]),
    'GET /api/aircraft/DEMO-9001/assets': ok([]),
    ...review,
  })
  render(<AircraftPage msn="DEMO-9001" />)
  return api
}

const form = async () => screen.findByRole('form', { name: 'Review this finding' })

describe('Reviewing a finding', () => {
  it('confirms only after the final check, sends the review and reloads', async () => {
    const api = setup({ 'POST /api/findings/1/confirm': ok(finding({ status: 'CONFIRMED' })) })
    const f = await form()

    await userEvent.type(within(f).getByLabelText('Your name'), 'test.reviewer')
    await userEvent.type(within(f).getByLabelText('Role'), 'Records specialist')
    await userEvent.click(within(f).getByRole('button', { name: 'Confirm' }))

    expect(within(f).getByText('This decision is final. Confirm this finding?')).toBeInTheDocument()
    expect(api.posts()).toHaveLength(0)

    await userEvent.click(within(f).getByRole('button', { name: 'Yes, confirm finding' }))

    expect(api.posts()).toEqual([
      {
        method: 'POST',
        url: '/api/findings/1/confirm',
        body: { reviewedBy: 'test.reviewer', reviewerRole: 'Records specialist', note: '' },
      },
    ])
    expect(api.calls.filter((c) => c.url === '/api/aircraft/DEMO-9001/findings')).toHaveLength(2)
    expect(localStorage.getItem('redelivery.reviewer.name')).toBe('test.reviewer')
  })

  it('dismisses with a note', async () => {
    const api = setup({ 'POST /api/findings/1/dismiss': ok(finding({ status: 'DISMISSED' })) })
    const f = await form()

    await userEvent.type(within(f).getByLabelText('Your name'), 'test.reviewer')
    await userEvent.type(within(f).getByLabelText('Note (required to dismiss)'), 'Replacement documented')
    await userEvent.click(within(f).getByRole('button', { name: 'Dismiss' }))
    await userEvent.click(within(f).getByRole('button', { name: 'Yes, dismiss finding' }))

    expect(api.posts()).toHaveLength(1)
    expect(api.posts()[0].url).toBe('/api/findings/1/dismiss')
    expect(api.posts()[0].body).toMatchObject({ note: 'Replacement documented' })
  })

  it('does not dismiss without a note', async () => {
    const api = setup()
    const f = await form()

    await userEvent.type(within(f).getByLabelText('Your name'), 'test.reviewer')
    await userEvent.type(within(f).getByLabelText('Note (required to dismiss)'), '   ')
    await userEvent.click(within(f).getByRole('button', { name: 'Dismiss' }))

    expect(within(f).getByRole('alert')).toHaveTextContent('A note is required to dismiss a finding.')
    expect(within(f).queryByRole('button', { name: 'Yes, dismiss finding' })).not.toBeInTheDocument()
    expect(api.posts()).toHaveLength(0)
  })

  it('does not review without a name', async () => {
    const api = setup()
    const f = await form()

    await userEvent.click(within(f).getByRole('button', { name: 'Confirm' }))

    expect(within(f).getByRole('alert')).toHaveTextContent('Enter your name')
    expect(api.posts()).toHaveLength(0)
  })

  it('sends nothing when the final check is cancelled', async () => {
    const api = setup()
    const f = await form()

    await userEvent.type(within(f).getByLabelText('Your name'), 'test.reviewer')
    await userEvent.click(within(f).getByRole('button', { name: 'Confirm' }))
    await userEvent.click(within(f).getByRole('button', { name: 'Cancel' }))

    expect(within(f).getByRole('button', { name: 'Confirm' })).toBeInTheDocument()
    expect(api.posts()).toHaveLength(0)
  })

  it('shows the API’s message when someone else reviewed it first', async () => {
    setup({
      'POST /api/findings/1/confirm': () => ({
        status: 409,
        body: { detail: 'Finding 1 was already reviewed: DISMISSED' },
      }),
    })
    const f = await form()

    await userEvent.type(within(f).getByLabelText('Your name'), 'test.reviewer')
    await userEvent.click(within(f).getByRole('button', { name: 'Confirm' }))
    await userEvent.click(within(f).getByRole('button', { name: 'Yes, confirm finding' }))

    expect(await within(f).findByRole('alert')).toHaveTextContent('Finding 1 was already reviewed: DISMISSED')
    expect(localStorage.getItem('redelivery.reviewer.name')).toBeNull()
  })

  it('remembers the reviewer from last time', async () => {
    localStorage.setItem('redelivery.reviewer.name', 'test.reviewer')
    localStorage.setItem('redelivery.reviewer.role', 'Records specialist')
    setup()
    const f = await form()

    expect(within(f).getByLabelText('Your name')).toHaveValue('test.reviewer')
    expect(within(f).getByLabelText('Role')).toHaveValue('Records specialist')
  })
})
