import { useAuth0 } from '@auth0/auth0-react'
import { useId, useState } from 'react'
import type { FormEvent } from 'react'
import arrowLeft from './assets/figma/arrow-left.svg'
import bell from './assets/figma/bell.svg'
import check from './assets/figma/check.svg'
import './RegisterPage.css'

type Field = 'firstName' | 'lastName' | 'email' | 'password' | 'phoneNumber'
type FieldErrors = Partial<Record<Field, string>>

const fields: { name: Field; label: string; type: string; autoComplete: string; placeholder?: string; optional?: boolean; hint?: string }[] = [
  { name: 'firstName', label: 'First name', type: 'text', autoComplete: 'given-name' },
  { name: 'lastName', label: 'Last name', type: 'text', autoComplete: 'family-name' },
  { name: 'email', label: 'Email', type: 'email', autoComplete: 'email', placeholder: 'name@example.com' },
  {
    name: 'password', label: 'Password', type: 'password', autoComplete: 'new-password',
    placeholder: 'Create a password', hint: 'At least 8 characters, with uppercase, lowercase and a number.',
  },
  { name: 'phoneNumber', label: 'Phone number', type: 'tel', autoComplete: 'tel', optional: true },
]

function readFieldErrors(value: unknown): FieldErrors {
  if (typeof value !== 'object' || value === null) return {}
  const raw = (value as Record<string, unknown>).fieldErrors
  if (typeof raw !== 'object' || raw === null) return {}
  const errors: FieldErrors = {}
  for (const { name } of fields) {
    const message = (raw as Record<string, unknown>)[name]
    if (typeof message === 'string') errors[name] = message
  }
  return errors
}

type RegisterPageProps = {
  /** Opens Auth0 sign-in, pre-filled with the email when given. Absent when Auth0 is not configured. */
  signIn?: (email?: string) => void
}

/**
 * NTF-4: "Create your client account". Layout follows the Figma "Start / Login – client" screen.
 * The backend creates the Auth0 login and the Notify client account; the visitor then signs in.
 */
export default function RegisterPage({ signIn }: RegisterPageProps) {
  const idPrefix = useId()
  const [values, setValues] = useState<Record<Field, string>>({
    firstName: '', lastName: '', email: '', password: '', phoneNumber: '',
  })
  const [errors, setErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [showPassword, setShowPassword] = useState(false)
  const [registeredEmail, setRegisteredEmail] = useState<string | null>(null)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    setFormError(null)
    try {
      const response = await fetch('/api/clients/register', {
        method: 'POST',
        cache: 'no-store',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(values),
      })
      if (response.status === 201) {
        setErrors({})
        setRegisteredEmail(values.email.trim())
        return
      }
      if (response.status === 400) {
        const fieldErrors = readFieldErrors(await response.json().catch(() => null))
        setErrors(fieldErrors)
        setFormError(Object.keys(fieldErrors).length > 0
          ? 'Please correct the highlighted fields.'
          : 'Some details are missing or invalid.')
        return
      }
      setFormError(response.status === 503
        ? 'Registration is unavailable right now. Please try again later.'
        : 'We could not create your account. Please try again.')
    } catch {
      setFormError('We could not create your account. Please check your connection and try again.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="register-page">
      <aside className="register-aside">
        <a className="register-brand" href="/" aria-label="Notify home">
          <span className="register-brand-mark"><img src={bell} alt="" width={16} height={16} /></span>
          <span className="register-brand-name">Notify</span>
        </a>
        <div className="register-aside-spacer" />
        <h2>Look up public obituary notices.</h2>
        <ul className="register-points">
          <li><img src={check} alt="" width={16} height={16} />Search notices by name and city</li>
          <li><img src={check} alt="" width={16} height={16} />See where and when a notice was published</li>
          <li><img src={check} alt="" width={16} height={16} />Contact support if something looks wrong</li>
        </ul>
        <p className="register-aside-footer">Sun Life Financial · NOTIFY</p>
      </aside>

      <main className="register-main">
        {registeredEmail ? (
          <section className="register-form" aria-labelledby={`${idPrefix}-done`}>
            <h1 id={`${idPrefix}-done`}>Your account is ready</h1>
            <p className="register-subtitle" role="status">
              Sign in with {registeredEmail} to start using Notify.
            </p>
            <button className="register-submit" type="button" onClick={() => signIn?.(registeredEmail)} disabled={!signIn}>
              Sign in
            </button>
            <a className="register-back" href="/">
              <img src={arrowLeft} alt="" width={14} height={14} />Back to Notify
            </a>
          </section>
        ) : (
          <form className="register-form" onSubmit={submit} noValidate aria-labelledby={`${idPrefix}-title`}>
            <a className="register-back" href="/">
              <img src={arrowLeft} alt="" width={14} height={14} />Back
            </a>
            <h1 id={`${idPrefix}-title`}>Create your client account</h1>
            <p className="register-subtitle">Register to use Notify with your own account.</p>

            {fields.map(({ name, label, type, autoComplete, placeholder, optional, hint }) => {
              const inputId = `${idPrefix}-${name}`
              const error = errors[name]
              const describedBy = [error ? `${inputId}-error` : null, hint ? `${inputId}-hint` : null]
                .filter(Boolean).join(' ') || undefined
              return (
                <div className="register-field" key={name}>
                  <label htmlFor={inputId}>
                    {label}{optional && <span className="register-optional"> (optional)</span>}
                  </label>
                  <div className={`register-input${error ? ' has-error' : ''}`}>
                    <input
                      id={inputId}
                      name={name}
                      type={name === 'password' && showPassword ? 'text' : type}
                      autoComplete={autoComplete}
                      placeholder={placeholder}
                      value={values[name]}
                      aria-invalid={error ? true : undefined}
                      aria-describedby={describedBy}
                      onChange={(event) => setValues((current) => ({ ...current, [name]: event.target.value }))}
                    />
                    {name === 'password' && (
                      <button
                        className="register-show"
                        type="button"
                        aria-controls={inputId}
                        aria-pressed={showPassword}
                        onClick={() => setShowPassword((shown) => !shown)}
                      >
                        {showPassword ? 'Hide' : 'Show'}
                      </button>
                    )}
                  </div>
                  {error && <p className="register-field-error" id={`${inputId}-error`}>{error}</p>}
                  {hint && !error && <p className="register-hint" id={`${inputId}-hint`}>{hint}</p>}
                </div>
              )
            })}

            {formError && <p className="register-form-error" role="alert">{formError}</p>}
            <button className="register-submit" type="submit" disabled={submitting}>
              {submitting ? 'Creating account…' : 'Create account'}
            </button>
            <p className="register-footnote">
              Already have an account?{' '}
              {signIn
                ? <button className="register-link" type="button" onClick={() => signIn()}>Sign in</button>
                : <a className="register-link" href="/">Sign in</a>}
            </p>
          </form>
        )}
      </main>
    </div>
  )
}

/** The register page with "Sign in" going to Auth0, pre-filled with the new account's email. */
export function RegisterPageWithAuth0() {
  const { loginWithRedirect } = useAuth0()
  return (
    <RegisterPage
      // After registering, always show the login screen: otherwise Auth0 reuses any session
      // already open in this browser (e.g. another account) instead of the new one.
      signIn={(email) => void loginWithRedirect({
        authorizationParams: email ? { login_hint: email, prompt: 'login' } : undefined,
      })}
    />
  )
}
