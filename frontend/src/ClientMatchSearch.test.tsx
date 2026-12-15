import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import NoticeSearchPage from './NoticeSearchPage'
import type { GetAccessToken } from './auth'

const match = {
  client: { id: 'SYN-001', fullName: 'Jean Tremblay', birthYear: 1948, city: 'Laval' },
  notice: { id: 1, fullName: 'Jean Tremblay', birthYear: 1948, city: 'Laval', deathDate: '2026-10-21', newspaper: 'Fictional source', publishedOn: '2026-10-23', excerpt: 'Synthetic fixture' },
  noticeSource: 'DEVELOPMENT_FIXTURE', status: 'POTENTIAL_MATCH', matchingAttributes: ['NAME', 'BIRTH_YEAR', 'CITY'], conflictingAttributes: [],
}
const body = { syntheticClients: true, total: 1, noticesSearched: 1, noticeTotal: 1, matches: [match], conflicts: [] }
function json(status: number, value?: unknown) { return new Response(value === undefined ? null : JSON.stringify(value), { status }) }
function show(path = '/search', getAccessToken?: GetAccessToken) {
  return render(<MemoryRouter initialEntries={[path]}><NoticeSearchPage staff getAccessToken={getAccessToken} /></MemoryRouter>)
}
function search(name: string) {
  fireEvent.change(screen.getByLabelText('Name of the person'), { target: { value: name } })
  fireEvent.submit(screen.getByRole('search'))
}

describe('NTF-45 staff matching in existing search page', () => {
  it('renders initial search controls and synthetic privacy explanation without a request', () => {
    const fetch = vi.fn(); vi.stubGlobal('fetch', fetch)
    show()
    expect(screen.getByRole('heading', { name: 'Search client records' })).toBeInTheDocument()
    expect(screen.getByLabelText('Name of the person')).toBeInTheDocument()
    expect(screen.getByText(/All clients are synthetic/)).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })

  it('sends a trimmed authenticated request and renders backend evidence as an unconfirmed potential match', async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, body)); vi.stubGlobal('fetch', fetch)
    show('/search', async () => 'test-access-token')
    search(' Jean ')
    expect(await screen.findByText('Potential match — investigation required')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/client-matches?name=Jean', expect.objectContaining({ headers: expect.objectContaining({ Authorization: 'Bearer test-access-token' }), cache: 'no-store' }))
    expect(screen.getByText(/Sample client SYN-001/)).toBeInTheDocument()
    expect(screen.getByText('Matching information: Name, Birth year, City')).toBeInTheDocument()
    expect(screen.getByText('Fictional development obituary fixture')).toBeInTheDocument()
    expect(screen.getByText(/do not establish that a client is deceased/)).toBeInTheDocument()
  })

  it('shows no-results for an empty successful response', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, { ...body, total: 0, matches: [] })))
    show('/search?name=Zzyx')
    expect(await screen.findByText('No potential matches were found for your search criteria.')).toBeInTheDocument()
    expect(screen.queryAllByRole('listitem')).toHaveLength(0)
  })

  it('rejects missing, blank, too short and overlong names without an API request', () => {
    const fetch = vi.fn(); vi.stubGlobal('fetch', fetch)
    show()
    for (const name of ['', '  ', 'T', '123', 'x'.repeat(101)]) {
      search(name)
      expect(screen.getByRole('alert')).toHaveTextContent(name.length > 100 ? 'Search for at most 100 characters.' : 'Enter at least 2 letters to search.')
      expect(screen.getByLabelText('Name of the person')).toHaveAttribute('aria-invalid', 'true')
    }
    expect(fetch).not.toHaveBeenCalled()
  })

  it('announces loading, prevents duplicate button submission and hides stale results', async () => {
    let finish!: (value: Response) => void
    const fetch = vi.fn().mockResolvedValueOnce(json(200, body)).mockImplementationOnce(() => new Promise(resolve => { finish = resolve }))
    vi.stubGlobal('fetch', fetch)
    show('/search?name=Jean')
    await screen.findByText('Potential match — investigation required')
    search('Zzyx')
    expect(screen.getByRole('status')).toHaveTextContent('Searching potential matches')
    expect(screen.getByRole('button', { name: 'Search' })).toBeDisabled()
    expect(screen.queryByText(/Sample client SYN-001/)).not.toBeInTheDocument()
    await act(async () => finish(json(200, { ...body, total: 0, matches: [] })))
    expect(await screen.findByText('No potential matches were found for your search criteria.')).toBeInTheDocument()
  })

  it.each(['network', 'backend'])('shows recoverable %s failure without claiming no matches', async failure => {
    const fetch = failure === 'network' ? vi.fn().mockRejectedValueOnce(new TypeError('offline')) : vi.fn().mockResolvedValueOnce(json(503))
    fetch.mockResolvedValueOnce(json(200, body)); vi.stubGlobal('fetch', fetch)
    show('/search?name=Jean')
    expect(await screen.findByRole('alert')).toHaveTextContent('We couldn’t reach the matching service.')
    expect(screen.queryByText(/No potential matches/)).not.toBeInTheDocument()
    expect(screen.getByLabelText('Name of the person')).toHaveValue('Jean')
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Potential match — investigation required')).toBeInTheDocument()
  })

  it.each(['rejected', 'missing'])('asks the user to sign in again when token acquisition is %s', async failure => {
    const fetch = vi.fn(); vi.stubGlobal('fetch', fetch)
    const accessToken = vi.fn(async () => {
      if (failure === 'rejected') throw new Error('login_required')
      return undefined
    })
    show('/search?name=Jean', accessToken)
    expect(await screen.findByRole('alert')).toHaveTextContent('Sign in as an employee or manager')
    expect(fetch).not.toHaveBeenCalled()
    expect(screen.queryByText(/couldn’t reach the matching service/)).not.toBeInTheDocument()
  })

  it('counts all displayed records and uses the singular for one potential match', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, {
      ...body, noticesSearched: 502, noticeTotal: 502,
      conflicts: [{ ...match, client: { ...match.client, id: 'SYN-003' }, status: 'CONFLICTING_INFORMATION', conflictingAttributes: ['BIRTH_YEAR'] }],
    })))
    show('/search?name=Jean')
    expect(await screen.findByText(/2 records: 1 potential match .* and 1 conflicting record/)).toBeInTheDocument()
    expect(screen.getByText('Compared all 502 notices matching your search criteria.')).toBeInTheDocument()
    expect(screen.getAllByRole('listitem')).toHaveLength(2)
  })

  it('does not announce an empty result when only conflicting records are returned', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, {
      ...body, total: 0, matches: [], conflicts: [{ ...match, status: 'CONFLICTING_INFORMATION' }],
    })))
    show('/search?name=Jean')
    expect(await screen.findByText(/1 record: 0 potential matches .* and 1 conflicting record/)).toBeInTheDocument()
    expect(screen.queryByText('No potential matches were found for your search criteria.')).not.toBeInTheDocument()
  })

  it('renders backend field validation', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(400, { detail: 'Invalid name criterion.' })))
    show('/search?name=Jean')
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid name criterion.')
  })

  it.each([401, 403])('handles API access rejection %s', async status => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(status)))
    show('/search?name=Jean')
    expect(await screen.findByRole('alert')).toHaveTextContent('Sign in as an employee or manager')
  })

  it('distinguishes ambiguous and conflicting records and safely displays missing attributes', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, {
      ...body, matches: [{ ...match, status: 'AMBIGUOUS', matchingAttributes: ['NAME'], notice: { ...match.notice, birthYear: null, city: null } }],
      conflicts: [{ ...match, client: { ...match.client, id: 'SYN-003', birthYear: 1975 }, status: 'CONFLICTING_INFORMATION', conflictingAttributes: ['BIRTH_YEAR'] }],
    })))
    show('/search?name=Jean')
    expect(await screen.findByText('Ambiguous — name only; investigation required')).toBeInTheDocument()
    expect(screen.getByText('Conflicting information — excluded from potential matches')).toBeInTheDocument()
    expect(screen.getByText('Conflicting information: Birth year')).toBeInTheDocument()
    expect(screen.getByText(/Birth year: Unknown · City: Unknown/)).toBeInTheDocument()
  })

  it('keeps NTF-44 search available to staff and retains notice mode after submission', async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, { name: 'Jean', total: 1, notices: [match.notice] }))
    vi.stubGlobal('fetch', fetch)
    show()
    fireEvent.click(screen.getByRole('link', { name: 'Search public obituary notices' }))
    search('Jean')
    expect(await screen.findByRole('link', { name: 'View notice for Jean Tremblay' })).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/public/notices?name=Jean', expect.anything())
    expect(fetch).toHaveBeenCalledTimes(1)
  })

  it('refuses an unexpected response without the backend synthetic-source guarantee', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, { ...body, syntheticClients: false })))
    show('/search?name=Jean')
    expect(await screen.findByRole('alert')).toHaveTextContent('We couldn’t reach the matching service.')
  })

  it('labels ordinary stored notices without claiming collection is verified and handles missing client attributes', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, { ...body, matches: [{
      ...match, noticeSource: 'STORED_NOTICE', status: 'AMBIGUOUS', matchingAttributes: ['NAME'],
      client: { ...match.client, birthYear: null, city: null },
    }] })))
    show('/search?name=Jean')
    expect(await screen.findByText('Stored obituary notice; collection integration not verified')).toBeInTheDocument()
    expect(screen.getByText(/Sample client SYN-001 · Birth year: Unknown · City: Unknown/)).toBeInTheDocument()
  })

  it('does not revive earlier results when the same name is resubmitted after invalid criteria', async () => {
    let finish!: (value: Response) => void
    const fetch = vi.fn().mockResolvedValueOnce(json(200, body)).mockImplementationOnce(() => new Promise(resolve => { finish = resolve }))
    vi.stubGlobal('fetch', fetch)
    show('/search?name=Jean')
    await screen.findByText('Potential match — investigation required')
    search('T')
    expect(screen.getByRole('alert')).toHaveTextContent('Enter at least 2 letters')
    search('Jean')
    expect(screen.queryByText(/Sample client SYN-001/)).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Searching potential matches')
    fireEvent.submit(screen.getByRole('search'))
    expect(fetch).toHaveBeenCalledTimes(2)
    await act(async () => finish(json(200, { ...body, total: 0, matches: [] })))
    expect(await screen.findByText('No potential matches were found for your search criteria.')).toBeInTheDocument()
  })
})
