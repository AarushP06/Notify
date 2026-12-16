import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'

function response(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function mockApi(role: 'EMPLOYEE' | 'MANAGER' | 'CLIENT') {
  const names = { EMPLOYEE: 'Marie Dubois', MANAGER: 'Luc Bergeron', CLIENT: 'Casey Client' }
  const fetch = vi.fn((url: string) => {
    if (url === '/api/me') return Promise.resolve(response(200, { name: names[role], role }))
    if (url === '/api/status') return Promise.resolve(response(200, { application: 'UP', database: 'UP' }))
    if (url === '/api/accounts' && role === 'MANAGER') return Promise.resolve(response(200, []))
    if (url === '/api/workload?sort=openDesc' && role === 'MANAGER')
      return Promise.resolve(response(200, { employees: [], totalOpen: 0,
        summary: { openCases: 0, pendingTransfers: 0, unassigned: 0, olderThan7Days: 0,
          closedThisWeek: 0, closedLastWeek: 0 }, transfersByStatus: [], sample: false, lastUpdated: null }))
    return Promise.reject(new Error('Unexpected request'))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

function mockGuestApi() {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(401)))
}

beforeEach(() => window.history.replaceState({}, '', '/'))

describe('NTF-11 app shell', () => {
  it.each([
    ['EMPLOYEE', '/investigations'],
    ['MANAGER', '/investigations'],
    ['EMPLOYEE', '/investigations/matches/00000000-0000-0000-0000-000000004612'],
    ['MANAGER', '/investigations/matches/00000000-0000-0000-0000-000000004612'],
  ] as const)('shows one active Investigations link for %s at %s', async (role, path) => {
    window.history.replaceState({}, '', path)
    mockApi(role)
    render(<App />)
    const navigation = within(await screen.findByRole('navigation', { name: 'Main navigation' }))
    expect(navigation.getAllByRole('link', { name: /^Investigations$/ })).toHaveLength(1)
    expect(navigation.getByRole('link', { name: /^Investigations$/ })).toHaveClass('active')
  })

  it('sends an employee from workload to statistics', async () => {
    window.history.replaceState({}, '', '/workload')
    const fetch = mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'My statistics' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/statistics')
    expect(fetch).not.toHaveBeenCalledWith('/api/workload?sort=openDesc', expect.anything())
  })

  it('opens the manager workload route with the correct shell title', async () => {
    window.history.replaceState({}, '', '/workload')
    mockApi('MANAGER')
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Team workload' })).toBeInTheDocument()
    expect(screen.getByText('Home / Team workload')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Home' })).toHaveClass('active')
    expect(screen.getByRole('link', { name: 'Statistics' })).not.toHaveClass('active')
    expect(screen.getByRole('link', { name: 'Back' })).toHaveAttribute('href', '/')
  })

  it('shows the workload button on manager Home only', async () => {
    mockApi('MANAGER')
    const managerView = render(<App />)
    expect(await screen.findByRole('heading', { name: 'Welcome back, Luc' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Team workload' })).toHaveAttribute('href', '/workload')
    managerView.unmount()

    mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Home' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Team workload' })).not.toBeInTheDocument()
  })

  it('shows a guest the public site and Staff sign in', async () => {
    mockGuestApi()
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Obituaries' })).toBeInTheDocument()
    const nav = within(screen.getByRole('navigation', { name: 'Public navigation' }))
    expect(nav.getByRole('link', { name: 'Find a notice' })).toHaveAttribute('href', '/')
    expect(nav.getByRole('link', { name: 'Browse notices' })).toHaveAttribute('href', '/browse')
    expect(screen.getByRole('link', { name: 'Staff sign in' })).toHaveAttribute('href', '/sign-in')
    expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()
  })

  it('shows a client the same public site without a staff menu', async () => {
    mockApi('CLIENT')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Obituaries' })).toBeInTheDocument()
    const nav = within(screen.getByRole('navigation', { name: 'Public navigation' }))
    expect(nav.getByRole('link', { name: 'Find a notice' })).toBeInTheDocument()
    expect(nav.getByRole('link', { name: 'Browse notices' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Staff sign in' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'My account' })).not.toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Investigations' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Accounts' })).not.toBeInTheDocument()
  })

  it.each(['guest', 'client'] as const)('redirects a %s from staff routes to Obituaries', async (visitor) => {
    // NTF-43: a client's /support opens their own support tickets instead (see SupportInboxRouting.test.tsx).
    const paths = ['/investigations', '/reports', '/statistics', '/accounts', '/transfers']
    for (const path of visitor === 'guest' ? [...paths, '/support'] : paths) {
      window.history.replaceState({}, '', path)
      if (visitor === 'client') mockApi('CLIENT')
      else mockGuestApi()
      const view = render(<App />)

      expect(await screen.findByRole('heading', { name: 'Obituaries' })).toBeInTheDocument()
      expect(window.location.pathname).toBe('/')
      expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()
      view.unmount()
    }
  })

  it.each([
    ['/browse', 'Browse notices'],
    ['/newspapers', 'Newspapers'],
    ['/how-it-works', 'How it works'],
    ['/help', 'Help'],
  ])('opens the guest placeholder at %s', async (path, title) => {
    window.history.replaceState({}, '', path)
    mockGuestApi()
    render(<App />)
    expect(await screen.findByRole('heading', { name: title, level: 1 })).toBeInTheDocument()
  })

  it('shows Page not found inside the public shell for an unknown path', async () => {
    window.history.replaceState({}, '', '/not-a-page')
    mockGuestApi()
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
    expect(screen.getByRole('navigation', { name: 'Public navigation' })).toBeInTheDocument()
  })

  it('sends an employee from /accounts to access denied', async () => {
    window.history.replaceState({}, '', '/accounts')
    mockApi('EMPLOYEE')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/access-denied')
    expect(screen.queryByRole('link', { name: 'Accounts' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to home' })).toHaveAttribute('href', '/')
  })

  it('lets a manager open /accounts', async () => {
    window.history.replaceState({}, '', '/accounts')
    mockApi('MANAGER')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Accounts' })).toBeInTheDocument()
    expect(await screen.findByText(/No accounts yet/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Accounts' })).toHaveClass('active')
  })

  it('shows Accounts in the manager menu only', async () => {
    mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByText('Marie Dubois')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Accounts' })).not.toBeInTheDocument()
    expect(screen.getByText('INSIGHTS')).toBeInTheDocument()

    cleanup()
    mockApi('MANAGER')
    render(<App />)
    expect(await screen.findByText('Luc Bergeron')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Accounts' })).toBeInTheDocument()
    expect(screen.getByText('ADMIN')).toBeInTheDocument()
  })

  it('passes the loaded staff role into the statistics dashboard', async () => {
    window.history.replaceState({}, '', '/statistics')
    const fetch = vi.fn((url: string) => {
      if (url === '/api/me') return Promise.resolve(response(200, { name: 'Marie Dubois', role: 'EMPLOYEE' }))
      if (url === '/api/status') return Promise.resolve(response(200, { application: 'UP', database: 'UP' }))
      if (url === '/api/statistics/overview?period=30d') return Promise.resolve(response(200, {
        collectedNotices: 5, candidateMatches: 2, openInvestigations: 1,
        avgDaysToClose: 3.8, previousCollectedNotices: 3, previousCandidateMatches: 1,
        previousOpenInvestigations: 2, previousAvgDaysToClose: 4.1,
        casesAssigned: 2, casesClosed: 1, deathConfirmed: 1,
        previousCasesAssigned: 1, previousCasesClosed: 0, previousDeathConfirmed: 0,
        series: [{ startDate: '2026-12-05', date: '2026-12-05', notices: 5, matches: 2, assigned: 2, closed: 1, confirmed: 1 }],
        matchBreakdown: { transferred: 1, deathConfirmed: 0, underReview: 0, falsePositive: 0, notReviewedYet: 1 },
        funnel: { matchesAssigned: 2, reviewed: 1, deathConfirmed: 1, transferred: 1 },
        previousFunnel: { matchesAssigned: 1, reviewed: 1, deathConfirmed: 0, transferred: 0 },
        lastUpdated: '2026-12-05', hasData: true, sample: false, sourceIssue: null,
      }))
      return Promise.reject(new Error('Unexpected request'))
    })
    vi.stubGlobal('fetch', fetch)
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'My statistics' })).toBeInTheDocument()
    expect(await screen.findByText('Employee view')).toBeInTheDocument()
    expect(await within((await screen.findByRole('heading', { name: 'Cases assigned to me' })).closest('.statistics-card') as HTMLElement)
      .findByText('2')).toBeInTheDocument()
    expect(fetch.mock.calls.filter(([url]) => url === '/api/me')).toHaveLength(1)
  })

  it('offers retry after /api/me fails and recovers', async () => {
    const fetch = vi.fn()
      .mockRejectedValueOnce(new TypeError('Network error'))
      .mockResolvedValueOnce(response(200, { name: 'Marie Dubois', role: 'EMPLOYEE' }))
      .mockResolvedValue(response(200, { application: 'UP', database: 'UP' }))
    vi.stubGlobal('fetch', fetch)
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Could not load your account' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Home' })).toBeInTheDocument()
  })

  it('shows the retry state for a /api/me server error', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(500)))
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Could not load your account' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('stops waiting when /api/me times out', async () => {
    vi.useFakeTimers()
    try {
      vi.stubGlobal('fetch', vi.fn((_url: string, options: RequestInit) => new Promise((_resolve, reject) => {
        options.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')))
      })))
      render(<App />)
      await act(async () => { await vi.advanceTimersByTimeAsync(5000) })
      expect(screen.getByRole('heading', { name: 'Could not load your account' })).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('shows page not found for an unknown path', async () => {
    window.history.replaceState({}, '', '/does-not-exist')
    mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })

  it('keeps the status check, and sign-out stays disabled without Auth0', async () => {
    const fetch = mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByText('System connected')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/status', expect.objectContaining({ cache: 'no-store' }))
    expect(screen.getByRole('button', { name: /sign out/i })).toBeDisabled()
    expect(screen.getByTitle('Sign-out needs Auth0 (not configured)')).toBeInTheDocument()
  })
})

describe('NTF-4 client sign-in', () => {
  function clientAuth(token?: string) {
    return {
      getAccessToken: token ? vi.fn().mockResolvedValue(token) : undefined,
      signIn: vi.fn(),
      signOut: vi.fn(),
    }
  }

  it('offers a visitor Create account and Client sign in', async () => {
    mockGuestApi()
    const auth = clientAuth()
    render(<App clientAuth={auth} />)

    expect(await screen.findByRole('link', { name: 'Create account' })).toHaveAttribute('href', '/register')
    expect(screen.getByRole('link', { name: 'Staff sign in' })).toBeInTheDocument()
    // NTF-57: clients sign in on Notify's own sign-in page too.
    fireEvent.click(screen.getByRole('link', { name: 'Client sign in' }))
    expect(await screen.findByRole('heading', { name: 'Sign in', level: 2 })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/sign-in')
    expect(auth.signIn).not.toHaveBeenCalled()
  })

  it('loads a signed-in client with their access token and lets them sign out', async () => {
    const fetch = mockApi('CLIENT')
    const auth = clientAuth('client-token')
    render(<App clientAuth={auth} />)

    expect(await screen.findByRole('heading', { name: 'Obituaries' })).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.objectContaining({
      headers: { Authorization: 'Bearer client-token' },
    }))
    expect(screen.queryByRole('link', { name: 'Create account' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Sign out' }))
    expect(auth.signOut).toHaveBeenCalled()
  })

  it('treats an expired session as a visitor', async () => {
    const fetch = vi.fn().mockResolvedValue(response(401))
    vi.stubGlobal('fetch', fetch)
    const auth = { ...clientAuth(), getAccessToken: vi.fn().mockResolvedValue(undefined) }
    render(<App clientAuth={auth} />)

    expect(await screen.findByRole('link', { name: 'Client sign in' })).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.not.objectContaining({ headers: expect.anything() }))
  })

  it('hides client sign-in when Auth0 is not configured', async () => {
    mockGuestApi()
    render(<App />)
    expect(await screen.findByRole('link', { name: 'Staff sign in' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Create account' })).not.toBeInTheDocument()
  })
})

function staffAuth(token?: string, signInResult: string | null = null) {
  return {
    getAccessToken: token ? vi.fn().mockResolvedValue(token) : undefined,
    signIn: vi.fn().mockResolvedValue(signInResult),
    signOut: vi.fn(),
  }
}

const generatedPassword = `Aa1${crypto.randomUUID()}`

async function fillInSignIn(email: string) {
  fireEvent.change(await screen.findByLabelText('Email'), { target: { value: email } })
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: generatedPassword } })
}

describe('NTF-21 staff sign-in', () => {
  it('opens the sign-in page from Staff sign in', async () => {
    mockGuestApi()
    render(<App clientAuth={staffAuth()} />)

    fireEvent.click(await screen.findByRole('link', { name: 'Staff sign in' }))
    expect(await screen.findByRole('heading', { name: 'Welcome to Notify', level: 1 })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/sign-in')
    expect(screen.getByRole('heading', { name: 'Sign in', level: 2 })).toBeInTheDocument()
    // The Figma sign-in page has its own header, not the public site's navigation.
    expect(screen.queryByRole('navigation', { name: 'Public navigation' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: /search public obituary notices/i })).toHaveAttribute('href', '/')
  })

  it('signs in with the email and password typed on Notify', async () => {
    window.history.replaceState({}, '', '/sign-in')
    mockGuestApi()
    const auth = staffAuth()
    render(<App clientAuth={auth} />)

    await fillInSignIn(' marie.dubois@sunlife.com ')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(auth.signIn).toHaveBeenCalledExactlyOnceWith('marie.dubois@sunlife.com', generatedPassword)
  })

  it('shows an unsuccessful sign-in on the sign-in page without a session', async () => {
    window.history.replaceState({}, '', '/sign-in')
    const fetch = vi.fn().mockResolvedValue(response(401))
    vi.stubGlobal('fetch', fetch)
    render(<App clientAuth={staffAuth(undefined, 'The email or password is incorrect.')} />)

    await fillInSignIn('marie.dubois@sunlife.com')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The email or password is incorrect.')
    expect(window.location.pathname).toBe('/sign-in')
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.not.objectContaining({ headers: expect.anything() }))
    expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()

    // The public site stays reachable after a failed sign-in.
    fireEvent.click(screen.getByRole('link', { name: /search public obituary notices/i }))
    expect(await screen.findByRole('heading', { name: 'Obituaries' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/')
  })

  it.each([
    ['EMPLOYEE', 'Marie Dubois', 'Employee'],
    ['MANAGER', 'Luc Bergeron', 'Manager'],
  ] as const)('takes a signed-in %s from /sign-in to their home page', async (role, name, label) => {
    window.history.replaceState({}, '', '/sign-in')
    const fetch = mockApi(role)
    render(<App clientAuth={staffAuth('staff-token')} />)

    expect(await screen.findByRole('heading', {
      name: role === 'MANAGER' ? 'Welcome back, Luc' : 'Home', level: 1,
    })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/')
    expect(screen.getByText(name)).toBeInTheDocument()
    expect(screen.getByText(label)).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.objectContaining({
      headers: { Authorization: 'Bearer staff-token' },
    }))
  })

  it('takes a signed-in client from /sign-in to Obituaries', async () => {
    window.history.replaceState({}, '', '/sign-in')
    mockApi('CLIENT')
    render(<App clientAuth={staffAuth('client-token')} />)

    expect(await screen.findByRole('heading', { name: 'Obituaries' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/')
  })

  it('keeps manager pages from a signed-in employee', async () => {
    window.history.replaceState({}, '', '/transfers')
    mockApi('EMPLOYEE')
    render(<App clientAuth={staffAuth('employee-token')} />)

    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument()
  })
})

describe('NTF-16 sign-out', () => {
  it('signs a staff member out to the sign-in page, once', async () => {
    mockApi('EMPLOYEE')
    const auth = staffAuth('employee-token')
    render(<App clientAuth={auth} />)

    const signOut = await screen.findByRole('button', { name: 'Sign out' })
    expect(signOut).toBeEnabled()
    fireEvent.click(signOut)
    fireEvent.click(signOut)
    expect(auth.signOut).toHaveBeenCalledExactlyOnceWith('/sign-in')
    expect(signOut).toBeDisabled()
  })

  it('signs a client out to the public home page', async () => {
    mockApi('CLIENT')
    const auth = staffAuth('client-token')
    render(<App clientAuth={auth} />)

    fireEvent.click(await screen.findByRole('button', { name: 'Sign out' }))
    expect(auth.signOut).toHaveBeenCalledExactlyOnceWith()
  })

  it.each(['/', '/investigations', '/reports', '/statistics', '/support', '/accounts', '/transfers'])(
    'does not open the protected page %s once the session has ended', async (path) => {
      // After sign-out there is no token, so the API answers 401.
      window.history.replaceState({}, '', path)
      const fetch = vi.fn().mockResolvedValue(response(401))
      vi.stubGlobal('fetch', fetch)
      render(<App clientAuth={staffAuth()} />)

      expect(await screen.findByRole('link', { name: 'Staff sign in' })).toBeInTheDocument()
      expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Sign out' })).not.toBeInTheDocument()
      expect(fetch).toHaveBeenCalledWith('/api/me', expect.not.objectContaining({ headers: expect.anything() }))
    })

  it('lets the user sign in again after signing out', async () => {
    window.history.replaceState({}, '', '/sign-in')
    mockGuestApi()
    const auth = staffAuth()
    render(<App clientAuth={auth} />)

    await fillInSignIn('marie.dubois@sunlife.com')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(auth.signIn).toHaveBeenCalledWith('marie.dubois@sunlife.com', generatedPassword)
  })
})

describe('NTF-44 notice search routes', () => {
  it.each(['guest', 'employee'] as const)('opens the notice search for a %s', async (visitor) => {
    window.history.replaceState({}, '', visitor === 'employee' ? '/search?mode=notices' : '/search')
    if (visitor === 'employee') mockApi('EMPLOYEE')
    else mockGuestApi()
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Search public obituary notices' })).toBeInTheDocument()
    expect(screen.getByRole('search')).toBeInTheDocument()
    if (visitor === 'employee') expect(screen.getByRole('navigation', { name: 'Main navigation' })).toBeInTheDocument()
  })

  it('links the public header search icon to the notice search', async () => {
    mockGuestApi()
    render(<App />)
    expect(await screen.findByRole('link', { name: 'Search notices' })).toHaveAttribute('href', '/search')
  })
})


describe('NTF-45 staff search routes', () => {
  it.each(['EMPLOYEE', 'MANAGER'] as const)('opens sample matching for %s', async role => {
    window.history.replaceState({}, '', '/search')
    mockApi(role)
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Search client records' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Search records' })).toHaveAttribute('href', '/search')
    expect(screen.getByText(/All clients are synthetic/)).toBeInTheDocument()
  })
  it('does not expose sample matching controls to portal clients', async () => {
    window.history.replaceState({}, '', '/search?mode=clients')
    mockApi('CLIENT')
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Search public obituary notices' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Search client records' })).not.toBeInTheDocument()
  })
})
