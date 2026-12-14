/**
 * NTF-57: the signed-in session. Notify's own sign-in page sends the email and password to the
 * backend, which gets an Auth0 access token; the browser is never sent to an Auth0 page.
 *
 * The access token is kept in localStorage (as the Auth0 SDK did before) so a reload or a new tab
 * stays signed in until it expires. The password is never stored.
 */
export type Session = { accessToken: string; expiresAt: number }

const SESSION_KEY = 'notify.session'
/** The email to pre-fill on the sign-in page, e.g. right after registering (NTF-4). */
const SIGN_IN_EMAIL_KEY = 'notify.signInEmail'
const DEFAULT_LIFETIME_SECONDS = 3600

export function readSession(now = Date.now()): Session | null {
  try {
    const value: unknown = JSON.parse(window.localStorage.getItem(SESSION_KEY) ?? 'null')
    if (typeof value !== 'object' || value === null) return null
    const { accessToken, expiresAt } = value as Record<string, unknown>
    if (typeof accessToken !== 'string' || !accessToken || typeof expiresAt !== 'number') return null
    if (expiresAt <= now) {
      clearSession()
      return null
    }
    return { accessToken, expiresAt }
  } catch {
    return null
  }
}

export function saveSession(session: Session) {
  window.localStorage.setItem(SESSION_KEY, JSON.stringify(session))
}

export function clearSession() {
  window.localStorage.removeItem(SESSION_KEY)
}

export function isSessionKey(key: string | null) {
  return key === SESSION_KEY
}

export function rememberSignInEmail(email: string) {
  window.sessionStorage.setItem(SIGN_IN_EMAIL_KEY, email)
}

/** Returns the remembered email once, then forgets it. */
export function takeSignInEmail(): string {
  const email = window.sessionStorage.getItem(SIGN_IN_EMAIL_KEY) ?? ''
  window.sessionStorage.removeItem(SIGN_IN_EMAIL_KEY)
  return email
}

/**
 * After Auth0 accepts the credentials, checks that Notify accepts the token too (GET /api/me).
 * Returns null when it does, or a message to show on the sign-in page.
 */
export async function checkAccount(accessToken: string): Promise<string | null> {
  try {
    const response = await fetch('/api/me', {
      cache: 'no-store',
      headers: { Authorization: `Bearer ${accessToken}` },
    })
    if (response.ok) return null
    if (response.status === 401 || response.status === 403) {
      return 'Your sign-in worked, but Notify could not open your account. Contact your manager if this keeps happening.'
    }
  } catch {
    // Same message as an outage below.
  }
  return UNAVAILABLE
}

export type SignInResult = { ok: true; session: Session } | { ok: false; message: string }

const UNAVAILABLE = 'Sign-in is unavailable right now. Please try again in a few minutes.'

/** Sends the credentials to Notify's backend. Error messages come from the backend, never from Auth0. */
export async function requestSignIn(email: string, password: string, now = () => Date.now()): Promise<SignInResult> {
  let response: Response
  try {
    response = await fetch('/api/auth/sign-in', {
      method: 'POST',
      cache: 'no-store',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    })
  } catch {
    return { ok: false, message: 'We could not reach Notify. Check your connection and try again.' }
  }
  const data: unknown = await response.json().catch(() => null)
  const body = typeof data === 'object' && data !== null ? data as Record<string, unknown> : {}

  if (response.ok && typeof body.accessToken === 'string' && body.accessToken) {
    const lifetime = typeof body.expiresIn === 'number' && body.expiresIn > 0 ? body.expiresIn : DEFAULT_LIFETIME_SECONDS
    return { ok: true, session: { accessToken: body.accessToken, expiresAt: now() + lifetime * 1000 } }
  }
  if (response.status === 401) return { ok: false, message: 'The email or password is incorrect.' }
  if (response.status >= 400 && response.status < 500 && typeof body.detail === 'string') {
    return { ok: false, message: body.detail }
  }
  return { ok: false, message: UNAVAILABLE }
}
