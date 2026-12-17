import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { GetAccessToken } from './auth'
import NoticePage from './NoticePage'
import NoticeSearchPage from './NoticeSearchPage'

const jean = {
  id: 1, fullName: 'Jean Tremblay', birthYear: 1948, deathDate: '2026-10-21', city: 'Laval',
  newspaper: 'La Presse', publishedOn: '2026-10-23',
  excerpt: 'Jean Tremblay, age 78, of Laval, passed away peacefully on October 21, 2026…',
}
const chantal = {
  id: 2, fullName: 'Chantal Tremblay', birthYear: null, deathDate: '2026-10-20', city: null,
  newspaper: 'Le Soleil', publishedOn: '2026-10-22', excerpt: 'Chantal Tremblay, of Québec…',
}

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function Where() {
  const location = useLocation()
  return <output data-testid="where">{location.pathname + location.search}</output>
}

function renderAt(path: string, staff = false, getAccessToken?: GetAccessToken) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/search" element={<NoticeSearchPage staff={staff} getAccessToken={getAccessToken} />} />
        <Route path="/notices/:id" element={<NoticePage />} />
        <Route path="/" element={<h1>Home page</h1>} />
      </Routes>
      <Where />
    </MemoryRouter>,
  )
}

function search(name: string) {
  fireEvent.change(screen.getByLabelText('Name of the person'), { target: { value: name } })
  fireEvent.click(screen.getByRole('button', { name: 'Search' }))
}

describe('NTF-44 search candidate records', () => {
  it.each([false, true])('authenticates public notice searches for report ownership (staff=%s)', async staff => {
    const fetch = vi.fn().mockResolvedValue(json(200, { total: 1, notices: [jean] }))
    vi.stubGlobal('fetch', fetch)
    renderAt('/search?mode=notices&name=Tremblay', staff, async () => 'synthetic-token')

    expect(await screen.findByRole('link', { name: 'View notice for Jean Tremblay' })).toBeVisible()
    expect(fetch).toHaveBeenCalledWith('/api/public/notices?name=Tremblay', expect.objectContaining({
      headers: { Accept: 'application/json', Authorization: 'Bearer synthetic-token' },
    }))
    expect(fetch).toHaveBeenCalledTimes(1)
  })

  it('lists matching notices with name, date and source (scenario 1)', async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, { name: 'Tremblay', total: 2, notices: [jean, chantal] }))
    vi.stubGlobal('fetch', fetch)
    renderAt('/search')

    expect(screen.getByRole('heading', { name: 'Search public obituary notices', level: 1 })).toBeInTheDocument()
    search('  Tremblay ')

    expect(await screen.findByText('2 notices found for “Tremblay”')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/public/notices?name=Tremblay', expect.objectContaining({ cache: 'no-store' }))
    expect(screen.getByTestId('where')).toHaveTextContent('/search?name=Tremblay')

    const cards = screen.getAllByRole('listitem')
    expect(cards).toHaveLength(2)
    const first = within(cards[0])
    expect(first.getByRole('heading', { name: 'Jean Tremblay', level: 2 })).toBeInTheDocument()
    expect(first.getByText(/1948 – 2026\s+·\s+Laval/)).toBeInTheDocument()
    expect(first.getByText('La Presse')).toBeInTheDocument()
    expect(within(cards[1]).getByText('2026')).toBeInTheDocument()
    expect(within(cards[1]).getByText('Le Soleil')).toBeInTheDocument()
  })

  it('links each result to the full notice', async () => {
    vi.stubGlobal('fetch', vi.fn((url: string) => Promise.resolve(url.startsWith('/api/public/notices/')
      ? json(200, { ...jean, noticeText: 'Jean Tremblay, age 78, of Laval, passed away.', sourceUrl: 'https://example.com/n/1' })
      : json(200, { name: 'Tremblay', total: 1, notices: [jean] }))))
    renderAt('/search?name=Tremblay')

    const link = await screen.findByRole('link', { name: 'View notice for Jean Tremblay' })
    expect(link).toHaveAttribute('href', '/notices/1')
    fireEvent.click(link)

    expect(await screen.findByRole('heading', { name: 'Jean Tremblay', level: 1 })).toBeInTheDocument()
    expect(screen.getByText('Jean Tremblay, age 78, of Laval, passed away.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Read the full notice/ })).toHaveAttribute('href', 'https://example.com/n/1')
    expect(screen.getByText('La Presse, October 23, 2026')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Search results' })).toHaveAttribute('href', '/search?name=Tremblay')
  })

  it('shows an empty list and a no-match message (scenario 2)', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, { name: 'Zzyx Qwerty', total: 0, notices: [] })))
    renderAt('/search?name=Zzyx%20Qwerty')

    expect(await screen.findByText('0 notices found for “Zzyx Qwerty”')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'No notices found for “Zzyx Qwerty”' })).toBeInTheDocument()
    expect(screen.queryAllByRole('listitem')).toHaveLength(0)

    fireEvent.click(screen.getByRole('button', { name: 'Clear search' }))
    expect(screen.getByTestId('where')).toHaveTextContent(/^\/search$/)
    expect(screen.getByLabelText('Name of the person')).toHaveValue('')
    expect(screen.queryByText(/notices found/)).not.toBeInTheDocument()
  })

  it('asks for at least 2 letters without calling the API', () => {
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    renderAt('/search')

    search('T')
    expect(screen.getByRole('alert')).toHaveTextContent('Enter at least 2 letters to search.')
    expect(screen.getByLabelText('Name of the person')).toHaveAttribute('aria-invalid', 'true')
    expect(fetch).not.toHaveBeenCalled()
  })

  it('keeps the search and offers Try again when the service is unavailable', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce(json(503))
      .mockResolvedValueOnce(json(200, { name: 'Tremblay', total: 1, notices: [jean] }))
    vi.stubGlobal('fetch', fetch)
    renderAt('/search?name=Tremblay')

    expect(await screen.findByText('We couldn’t reach the notice service')).toBeInTheDocument()
    expect(screen.getByLabelText('Name of the person')).toHaveValue('Tremblay')
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('1 notice found for “Tremblay”')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledTimes(2)
  })

  it('treats a network error as unavailable', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    renderAt('/search?name=Tremblay')
    expect(await screen.findByText('We couldn’t reach the notice service')).toBeInTheDocument()
  })

  it('says when a notice does not exist', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(404)))
    renderAt('/notices/999')
    expect(await screen.findByRole('heading', { name: 'Notice not found' })).toBeInTheDocument()
  })
})


it.each(['clients', 'notices'])('preserves criteria and %s mode after viewing a fixture notice', async mode => {
  vi.stubGlobal('fetch', vi.fn((url: string) => Promise.resolve(url.includes('/api/client-matches')
    ? json(200, { syntheticClients: true, total: 1, noticesSearched: 1, noticeTotal: 1, conflicts: [], matches: [{
      client: { id: 'SYN-001', fullName: 'Jean Tremblay', birthYear: 1948, city: 'Laval' }, notice: jean,
      noticeSource: 'DEVELOPMENT_FIXTURE', status: 'POTENTIAL_MATCH', matchingAttributes: ['NAME', 'BIRTH_YEAR'], conflictingAttributes: [],
    }] })
    : url.startsWith('/api/public/notices/')
      ? json(200, { ...jean, noticeText: 'Fictional obituary.', sourceUrl: 'https://example.org/fixture/1', noticeSource: 'DEVELOPMENT_FIXTURE' })
      : json(200, { total: 1, notices: [jean] }))))
  renderAt(`/search?mode=${mode}&name=Tremblay`, true)
  fireEvent.click(await screen.findByRole('link', { name: mode === 'clients' ? 'View notice for sample client SYN-001' : 'View notice for Jean Tremblay' }))
  expect(await screen.findByText(/Fictional development obituary fixture.*Published/)).toBeInTheDocument()
  const back = screen.getByRole('link', { name: 'Search results' })
  expect(back).toHaveAttribute('href', `/search?name=Tremblay&mode=${mode}`)
  fireEvent.click(back)
  expect(screen.getByLabelText('Name of the person')).toHaveValue('Tremblay')
  expect(screen.getByRole('heading', { name: mode === 'clients' ? 'Search client records' : 'Search public obituary notices', level: 1 })).toBeInTheDocument()
})
