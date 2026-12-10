import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import SupportTicketPage from './SupportTicketPage'

function response(status: number, body: unknown = {}) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
function fill(subject = 'Synthetic access problem', description = 'Synthetic description') {
  fireEvent.change(screen.getByLabelText(/Subject/), { target: { value: subject } })
  fireEvent.change(screen.getByLabelText(/Description/), { target: { value: description } })
}
function submit() { fireEvent.click(screen.getByRole('button', { name: 'Submit ticket' })) }

describe('NTF-42 support submission', () => {
  it('renders the required accessible form and matching field limits', () => {
    render(<SupportTicketPage />)
    expect(screen.getByRole('heading', { name: 'Submit a support ticket' })).toBeInTheDocument()
    expect(screen.getByLabelText(/Subject/)).toHaveAttribute('maxlength', '200')
    expect(screen.getByLabelText(/Description/)).toHaveAttribute('maxlength', '5000')
    expect(screen.getByLabelText(/Description/)).toBeRequired()
  })

  it.each(['', '   ', '\t\n'])('rejects subject %j without calling the backend and preserves description', subject => {
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage />)
    fill(subject)
    submit()
    expect(screen.getByText('Subject is required.')).toBeInTheDocument()
    const field = screen.getByLabelText(/Subject/)
    expect(field).toHaveAttribute('aria-invalid', 'true')
    expect(field).toHaveAccessibleDescription(/Subject is required/)
    expect(field).toHaveFocus()
    expect(screen.getByLabelText(/Description/)).toHaveValue('Synthetic description')
    expect(fetch).not.toHaveBeenCalled()
    expect(screen.queryByText(/Ticket number:/)).not.toBeInTheDocument()
  })

  it.each(['', '   '])('rejects description %j without a request', description => {
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage />)
    fill('Synthetic', description)
    submit()
    expect(screen.getByText('Description is required.')).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })

  it('rejects oversized fields consistently with the backend', () => {
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage />)
    fill('s'.repeat(201), 'd'.repeat(5001))
    submit()
    expect(screen.getByText('Subject must be 200 characters or fewer.')).toBeInTheDocument()
    expect(screen.getByText('Description must be 5000 characters or fewer.')).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })

  it('sends only subject and description with the Auth0 bearer token and displays the returned number', async () => {
    const fetch = vi.fn().mockResolvedValue(response(201, { ticketNumber: 'SUP-001234' }))
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage getAccessToken={async () => 'synthetic-token'} />)
    fill()
    submit()
    expect(await screen.findByText('Ticket submitted successfully')).toBeInTheDocument()
    expect(screen.getByText('SUP-001234')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/support-tickets', expect.objectContaining({
      method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer synthetic-token' },
      body: JSON.stringify({ subject: 'Synthetic access problem', description: 'Synthetic description' }),
    }))
    expect(screen.getByLabelText(/Subject/)).toHaveValue('')
  })

  it('prevents duplicate submissions while pending and announces loading', async () => {
    let complete!: (value: Response) => void
    const fetch = vi.fn(() => new Promise<Response>(resolve => { complete = resolve }))
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage />)
    fill()
    submit()
    expect(screen.getByRole('button', { name: 'Submitting…' })).toBeDisabled()
    fireEvent.submit(screen.getByRole('form'))
    expect(fetch).toHaveBeenCalledTimes(1)
    await act(async () => complete(response(201, { ticketNumber: 'SUP-000002' })))
    expect(await screen.findByText('SUP-000002')).toBeInTheDocument()
  })

  it('shows backend field errors accessibly and retains input', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(400, { fieldErrors: { subject: 'Correct the subject.' } })))
    render(<SupportTicketPage />)
    fill()
    submit()
    expect(await screen.findByText('Correct the subject.')).toBeInTheDocument()
    expect(screen.getByLabelText(/Subject/)).toHaveFocus()
    expect(screen.getByLabelText(/Description/)).toHaveValue('Synthetic description')
    expect(screen.queryByText('Ticket submitted successfully')).not.toBeInTheDocument()
  })

  it.each([400, 401, 403, 500, 503])('handles HTTP %s without false success and allows retry', async status => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(status)))
    render(<SupportTicketPage />)
    fill()
    submit()
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(screen.queryByText('Ticket submitted successfully')).not.toBeInTheDocument()
    expect(screen.getByLabelText(/Subject/)).toHaveValue('Synthetic access problem')
    expect(screen.getByRole('button', { name: 'Submit ticket' })).toBeEnabled()
  })

  it('recovers from network failure and removes an old confirmation on a later failure', async () => {
    const fetch = vi.fn().mockRejectedValueOnce(new TypeError('Network'))
      .mockResolvedValueOnce(response(201, { ticketNumber: 'SUP-000003' }))
      .mockRejectedValueOnce(new TypeError('Network'))
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage />)
    fill()
    submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('Submission failed')
    submit()
    expect(await screen.findByText('SUP-000003')).toBeInTheDocument()
    fill()
    submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('Submission failed')
    expect(screen.queryByText('SUP-000003')).not.toBeInTheDocument()
  })

  it.each([{}, { ticketNumber: 123 }, { ticketNumber: 'fake' }])('does not confirm malformed success %j', async body => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(201, body)))
    render(<SupportTicketPage />)
    fill()
    submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('Submission failed')
    expect(screen.queryByText('Ticket submitted successfully')).not.toBeInTheDocument()
  })

  it('does not submit when Auth0 cannot supply a token', async () => {
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    render(<SupportTicketPage getAccessToken={async () => undefined} />)
    fill()
    submit()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Submission failed'))
    expect(fetch).not.toHaveBeenCalled()
  })
})
