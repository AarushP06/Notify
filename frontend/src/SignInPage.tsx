import { useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import { NavLink } from 'react-router'
import bell from './assets/figma/bell.svg'
import './SignInPage.css'

type SignInPageProps = {
  /** Starts Auth0 Universal Login, pre-filled with the email. Absent when Auth0 is not configured. */
  signIn?: (email: string) => void
  /** Why the last Auth0 sign-in failed or was cancelled, shown above the button. */
  error?: string | null
}

// A simple shape check only; Auth0 decides whether the account exists.
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/**
 * NTF-21 "Sign in" page, built from the Figma "Start / Sign in" frame (Prototype page, node 321:3218,
 * component "Sign-in (interactive)") and its error state (node 401:14126).
 *
 * The password is never typed on this page: the button continues to Auth0 Universal Login with the
 * email pre-filled (login_hint), so Notify never handles or stores passwords.
 */
export default function SignInPage({ signIn, error }: SignInPageProps) {
  const idPrefix = useId()
  const emailId = `${idPrefix}-email`
  const [email, setEmail] = useState('')
  const [emailError, setEmailError] = useState<string | null>(null)
  const [redirecting, setRedirecting] = useState(false)

  // Coming back from Auth0 with the browser's Back button (a cancelled sign-in) can restore this page
  // from the back/forward cache with the button still disabled. Re-enable it.
  useEffect(() => {
    function onPageShow(event: PageTransitionEvent) {
      if (event.persisted) setRedirecting(false)
    }
    window.addEventListener('pageshow', onPageShow)
    return () => window.removeEventListener('pageshow', onPageShow)
  }, [])

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!signIn || redirecting) return
    const trimmed = email.trim()
    if (!trimmed) {
      setEmailError('Enter your email.')
      return
    }
    if (!EMAIL_PATTERN.test(trimmed)) {
      setEmailError('Enter a valid email address, like name@company.com.')
      return
    }
    setEmailError(null)
    setRedirecting(true)
    signIn(trimmed)
  }

  const message = emailError ?? error ?? (signIn ? null : 'Sign-in is not configured on this server yet.')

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

          <form className="sign-in-card" onSubmit={submit} noValidate aria-labelledby={`${idPrefix}-title`}>
            <h2 id={`${idPrefix}-title`}>Sign in</h2>
            <div className="sign-in-field">
              <label htmlFor={emailId}>Email</label>
              <input
                id={emailId}
                className={`sign-in-input${emailError ? ' has-error' : ''}`}
                name="email"
                type="email"
                autoComplete="username"
                placeholder="name@company.com"
                value={email}
                aria-invalid={emailError ? true : undefined}
                aria-describedby={message ? `${idPrefix}-message` : `${idPrefix}-hint`}
                onChange={(event) => {
                  setEmail(event.target.value)
                  if (emailError) setEmailError(null)
                }}
              />
              <p className="sign-in-hint" id={`${idPrefix}-hint`}>
                You'll enter your password on the secure Auth0 sign-in page.
              </p>
            </div>

            {message && <p className="sign-in-error" id={`${idPrefix}-message`} role="alert">{message}</p>}

            <button className="sign-in-submit" type="submit" disabled={!signIn || redirecting} aria-busy={redirecting}>
              {redirecting ? 'Redirecting to sign in…' : 'Sign in'}
            </button>
          </form>
        </div>
      </main>
    </div>
  )
}
