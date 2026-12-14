import { useId, useState } from 'react'
import type { FormEvent } from 'react'
import { NavLink } from 'react-router'
import bell from './assets/figma/bell.svg'
import { takeSignInEmail } from './session'
import './SignInPage.css'

type SignInPageProps = {
  /**
   * NTF-57: signs in with the email and password typed here. Resolves to null when signed in, or a
   * message to show. Absent when Auth0 is not configured.
   */
  signIn?: (email: string, password: string) => Promise<string | null>
}

// A simple shape check only; Auth0 decides whether the account exists.
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

type FieldErrors = { email?: string; password?: string }
const MISSING_PASSWORD_MESSAGE = 'Enter your password.'

/**
 * NTF-21 "Sign in" page, built from the Figma "Start / Sign in" frame (Prototype page, node 321:3218,
 * component "Sign-in (interactive)") and its error state (node 401:14126).
 *
 * NTF-57: the email and password are typed here and checked by Auth0 through Notify's backend, so the
 * browser never leaves Notify. The password is only kept in this form until it is sent.
 */
export default function SignInPage({ signIn }: SignInPageProps) {
  const idPrefix = useId()
  const emailId = `${idPrefix}-email`
  const passwordId = `${idPrefix}-password`
  const messageId = `${idPrefix}-message`
  const [email, setEmail] = useState(takeSignInEmail)
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [error, setError] = useState<string | null>(null)
  const [signingIn, setSigningIn] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!signIn || signingIn) return
    const trimmed = email.trim()
    const errors: FieldErrors = {}
    if (!trimmed) errors.email = 'Enter your email.'
    else if (!EMAIL_PATTERN.test(trimmed)) errors.email = 'Enter a valid email address, like name@company.com.'
    if (!password) errors.password = MISSING_PASSWORD_MESSAGE
    setFieldErrors(errors)
    setError(null)
    if (errors.email || errors.password) return

    setSigningIn(true)
    const failure = await signIn(trimmed, password).catch(() => 'We could not sign you in. Please try again.')
    if (failure) {
      // Scenario 2: stay here and let the user try again, without keeping the wrong password.
      setPassword('')
      setError(failure)
      setSigningIn(false)
    }
  }

  const message = fieldErrors.email ?? fieldErrors.password ?? error ??
    (signIn ? null : 'Sign-in is not configured on this server yet.')

  return (
    <div className="sign-in-page">
      <header className="sign-in-header">
        <NavLink to="/" className="sign-in-brand" aria-label="Notify home">
          <span className="sign-in-brand-mark"><img src={bell} alt="" width={16} height={16} /></span>
          <span>Notify</span>
        </NavLink>
      </header>

      <main className="sign-in-body">
        <div className="sign-in-content">
          <section className="sign-in-welcome" aria-labelledby={`${idPrefix}-welcome`}>
            <span className="sign-in-mark"><img src={bell} alt="" width={32} height={32} /></span>
            <div className="sign-in-welcome-text">
              <h1 id={`${idPrefix}-welcome`}>Welcome to Notify</h1>
              <p>Sign in to access your Notify workspace.</p>
            </div>
            <NavLink to="/" className="sign-in-public-link">
              <span>Search public obituary notices</span><span aria-hidden="true">→</span>
            </NavLink>
          </section>

          <form className="sign-in-card" onSubmit={(event) => void submit(event)} noValidate aria-labelledby={`${idPrefix}-title`}>
            <h2 id={`${idPrefix}-title`}>Sign in</h2>
            <div className="sign-in-field">
              <label htmlFor={emailId}>Email</label>
              <input
                id={emailId}
                className={`sign-in-input${fieldErrors.email ? ' has-error' : ''}`}
                name="email"
                type="email"
                autoComplete="username"
                placeholder="name@company.com"
                value={email}
                aria-invalid={fieldErrors.email ? true : undefined}
                aria-describedby={message ? messageId : undefined}
                onChange={(event) => {
                  setEmail(event.target.value)
                  if (fieldErrors.email) setFieldErrors(({ password: passwordError }) => ({ password: passwordError }))
                }}
              />
            </div>

            <div className="sign-in-field">
              <label htmlFor={passwordId}>Password</label>
              <input
                id={passwordId}
                className={`sign-in-input${fieldErrors.password ? ' has-error' : ''}`}
                name="password"
                type="password"
                autoComplete="current-password"
                value={password}
                aria-invalid={fieldErrors.password ? true : undefined}
                aria-describedby={message ? messageId : undefined}
                onChange={(event) => {
                  setPassword(event.target.value)
                  if (fieldErrors.password) setFieldErrors(({ email: emailError }) => ({ email: emailError }))
                }}
              />
            </div>

            {message && <p className="sign-in-error" id={messageId} role="alert">{message}</p>}

            <button className="sign-in-submit" type="submit" disabled={!signIn || signingIn} aria-busy={signingIn}>
              {signingIn ? 'Signing in…' : 'Sign in'}
            </button>
          </form>
        </div>
      </main>
    </div>
  )
}
