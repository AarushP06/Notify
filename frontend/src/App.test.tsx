import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import App from './App'

function mockResponse(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('project connection', () => {
  it('shows loading while the request is pending', () => {
    vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})))
    render(<App />)
    expect(screen.getByRole('status')).toHaveTextContent('Checking connection')
    expect(screen.getByRole('button')).toBeDisabled()
  })

  it('calls the relative API and reports a verified connection', async () => {
    const fetch = vi.fn().mockResolvedValue(mockResponse(200, { application: 'UP', database: 'UP' }))
    vi.stubGlobal('fetch', fetch)
    render(<App />)
    expect(await screen.findByText('All systems connected')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/status', expect.objectContaining({ cache: 'no-store' }))
  })

  it('distinguishes an unavailable database', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(mockResponse(503, { application: 'UP', database: 'DOWN' })))
    render(<App />)
    expect(await screen.findByText('Database unavailable')).toBeInTheDocument()
  })

  it('handles an unavailable backend and allows retry', async () => {
    const fetch = vi.fn()
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(mockResponse(200, { application: 'UP', database: 'UP' }))
    vi.stubGlobal('fetch', fetch)
    render(<App />)
    expect(await screen.findByText('Connection unavailable')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: /check again/i }))
    expect(await screen.findByText('All systems connected')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledTimes(2)
  })

  it('rejects an unexpected API response', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(mockResponse(200, { message: 'unrelated service' })))
    render(<App />)
    expect(await screen.findByText('Connection unavailable')).toBeInTheDocument()
  })

  it('handles a server error without rendering its contents', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('Internal details', { status: 500 })))
    render(<App />)
    expect(await screen.findByText('Connection unavailable')).toBeInTheDocument()
    expect(screen.queryByText('Internal details')).not.toBeInTheDocument()
  })
})
