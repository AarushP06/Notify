import { afterEach, describe, expect, it, vi } from 'vitest'
import { checkAccount, clearSession, readSession, requestSignIn, saveSession } from './session'

const generatedPassword = `Aa1${crypto.randomUUID()}`
const token1 = `t-${crypto.randomUUID()}`

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

afterEach(() => window.localStorage.clear())

describe('NTF-57 session storage', () => {
  it('keeps the access token until it expires, and never the password', () => {
    saveSession({ accessToken: token1, expiresAt: 2_000 })

    expect(readSession(1_000)).toEqual({ accessToken: token1, expiresAt: 2_000 })
    expect(JSON.stringify({ ...window.localStorage })).not.toContain('password')
    expect(readSession(2_000)).toBeNull()
    // An expired session is removed.
    expect(readSession(0)).toBeNull()
  })

  it('ignores missing or damaged data', () => {
    expect(readSession()).toBeNull()
    window.localStorage.setItem('notify.session', '{not json')
    expect(readSession()).toBeNull()
    window.localStorage.setItem('notify.session', JSON.stringify({ accessToken: 5 }))
    expect(readSession()).toBeNull()
  })

  it('forgets the session on sign-out', () => {
    saveSession({ accessToken: token1, expiresAt: Date.now() + 60_000 })
    clearSession()
    expect(readSession()).toBeNull()
  })
})

describe('NTF-57 checkAccount', () => {
  it('accepts a token that Notify accepts', async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, { name: 'Marie Dubois', role: 'EMPLOYEE' }))
    vi.stubGlobal('fetch', fetch)

    expect(await checkAccount(token1)).toBeNull()
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.objectContaining({
      headers: { Authorization: `Bearer ${token1}` },
    }))
  })

  it('explains when Notify refuses the token, or cannot be reached', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(401, {})))
    expect(await checkAccount(token1)).toBe(
      'Your sign-in worked, but Notify could not open your account. Contact your manager if this keeps happening.')

    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    expect(await checkAccount(token1)).toBe('Sign-in is unavailable right now. Please try again in a few minutes.')
  })
})

describe('NTF-57 requestSignIn', () => {
  it('posts the credentials to Notify and returns a session that expires with the token', async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, { accessToken: token1, expiresIn: 600 }))
    vi.stubGlobal('fetch', fetch)

    const result = await requestSignIn('marie.dubois@sunlife.com', generatedPassword, () => 1_000)

    expect(result).toEqual({ ok: true, session: { accessToken: token1, expiresAt: 601_000 } })
    const [url, init] = fetch.mock.calls[0]
    expect(url).toBe('/api/auth/sign-in')
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body)).toEqual({ email: 'marie.dubois@sunlife.com', password: generatedPassword })
  })

  it('says the email or password is incorrect without saying which', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(401, { detail: 'anything' })))
    expect(await requestSignIn('a@example.test', generatedPassword))
      .toEqual({ ok: false, message: 'The email or password is incorrect.' })
  })

  it('shows the backend message for other refusals', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(429, { detail: 'Too many sign-in attempts.' })))
    expect(await requestSignIn('a@example.test', generatedPassword))
      .toEqual({ ok: false, message: 'Too many sign-in attempts.' })
  })

  it('reports an outage or a lost connection in plain words', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html>Bad gateway</html>', { status: 502 })))
    expect(await requestSignIn('a@example.test', generatedPassword))
      .toEqual({ ok: false, message: 'Sign-in is unavailable right now. Please try again in a few minutes.' })

    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    expect(await requestSignIn('a@example.test', generatedPassword))
      .toEqual({ ok: false, message: 'We could not reach Notify. Check your connection and try again.' })
  })
})
