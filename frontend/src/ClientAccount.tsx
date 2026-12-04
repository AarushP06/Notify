import { useAuth0 } from '@auth0/auth0-react'
import { useEffect, useState } from 'react'
import type { ReactNode } from 'react'

type Account = { id: number; firstName: string; lastName: string; phoneNumber: string | null }
type Profile =
  | { kind: 'loading' }
  | { kind: 'missing' }
  | { kind: 'registered'; account: Account }
  | { kind: 'error' }
  | { kind: 'expired' }

/** Auth0 could not provide an access token (session ended or refresh token missing): sign in again. */
class SessionExpiredError extends Error {}

function isAccount(value: unknown): value is Account {
  if (typeof value !== 'object' || value === null) return false
  const candidate = value as Record<string, unknown>
  return typeof candidate.id === 'number' && typeof candidate.firstName === 'string' &&
    typeof candidate.lastName === 'string'
}

function Card({ children }: { children: ReactNode }) {
  return (
    <section className="connection-card client-card" aria-labelledby="client-heading">
      <div className="card-heading">
        <span className="section-number" aria-hidden="true">02</span>
        <h2 id="client-heading">Client account</h2>
      </div>
      {children}
    </section>
  )
}

/** Shown when the Auth0 environment variables are missing (e.g. a teammate without Auth0 setup). */
export function ClientAccountUnavailable() {
  return (
    <Card>
      <div className="client-body">
        <h3>Registration is not configured</h3>
        <p>Set the VITE_AUTH0_* variables to enable client registration and sign-in.</p>
      </div>
    </Card>
  )
}

/**
 * NTF-4: the visitor's client account. New visitors register on /register (Figma design);
 * signed-in clients see their account.
 */
export function ClientAccount() {
  const { isLoading, isAuthenticated, user, loginWithRedirect, logout, getAccessTokenSilently } = useAuth0()
  const [profile, setProfile] = useState<Profile>({ kind: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    if (!isAuthenticated) return
    let active = true
    async function loadProfile() {
      try {
        let token: string | undefined
        try {
          token = await getAccessTokenSilently()
        } catch {
          token = undefined
        }
        if (!token) throw new SessionExpiredError('Auth0 session expired')
        const response = await fetch('/api/clients/me', {
          cache: 'no-store',
          headers: { Authorization: `Bearer ${token}` },
        })
        if (response.status === 404) {
          if (active) setProfile({ kind: 'missing' })
          return
        }
        const data: unknown = response.ok ? await response.json() : null
        if (!isAccount(data)) throw new Error('Unexpected profile response')
        if (active) setProfile({ kind: 'registered', account: data })
      } catch (error) {
        if (active) setProfile({ kind: error instanceof SessionExpiredError ? 'expired' : 'error' })
      }
    }
    void loadProfile()
    return () => { active = false }
  }, [isAuthenticated, getAccessTokenSilently, attempt])

  function reload() {
    setProfile({ kind: 'loading' })
    setAttempt((value) => value + 1)
  }

  function signOut() {
    void logout({ logoutParams: { returnTo: window.location.origin } })
  }

  if (isLoading) {
    return <Card><p className="client-body" role="status">Checking your sign-in…</p></Card>
  }

  if (!isAuthenticated) {
    return (
      <Card>
        <div className="client-body">
          <h3>New to NOTIFY?</h3>
          <p>Create your client account to use NOTIFY with your own sign-in.</p>
        </div>
        <div className="button-row">
          <a className="button-link" href="/register">Create account</a>
          <button type="button" className="secondary-button" onClick={() => void loginWithRedirect()}>
            Sign in
          </button>
        </div>
      </Card>
    )
  }

  if (profile.kind === 'loading') {
    return <Card><p className="client-body" role="status">Loading your account…</p></Card>
  }

  if (profile.kind === 'expired') {
    return (
      <Card>
        <div className="client-body" role="alert">
          <h3>Your session has ended</h3>
          <p>Please sign in again to continue.</p>
        </div>
        <button type="button" onClick={() => void loginWithRedirect()}>Sign in again</button>
      </Card>
    )
  }

  if (profile.kind === 'error') {
    return (
      <Card>
        <div className="client-body" role="alert">
          <h3>We could not load your account</h3>
          <p>Please check your connection and try again.</p>
        </div>
        <button type="button" onClick={reload}>Try again</button>
      </Card>
    )
  }

  if (profile.kind === 'missing') {
    return (
      <Card>
        <div className="client-body">
          <h3>No client account for this sign-in</h3>
          <p>{user?.email ? `${user.email} is not registered as a client. ` : ''}Create your client account to continue.</p>
        </div>
        <div className="button-row">
          <a className="button-link" href="/register">Create account</a>
          <button type="button" className="secondary-button" onClick={signOut}>Sign out</button>
        </div>
      </Card>
    )
  }

  return (
    <Card>
      <div className="client-body">
        <h3>Welcome, {profile.account.firstName}</h3>
        <p>Your client account is ready{user?.email ? ` and signed in as ${user.email}` : ''}.</p>
      </div>
      <button type="button" className="secondary-button" onClick={signOut}>Sign out</button>
    </Card>
  )
}
