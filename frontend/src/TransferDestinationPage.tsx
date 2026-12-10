import { useCallback, useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import type { GetAccessToken } from './auth'
import chevronDown from './assets/icons/chevron-down.svg'
import './TransferDestinationPage.css'

type Option = { value: string; label: string }
type Destination = { team: string; method: string; address: string }
type Field = keyof Destination
type FieldErrors = Partial<Record<Field, string>>

// Same values as the backend enums TransferTeam and DeliveryMethod.
const teams: Option[] = [
  { value: 'POLICY_ADMINISTRATION', label: 'Policy administration' },
  { value: 'CLAIMS', label: 'Claims' },
]
const methods: (Option & { placeholder: string })[] = [
  { value: 'SECURE_EMAIL', label: 'Secure email', placeholder: 'name@sunlife.com' },
  { value: 'SFTP', label: 'Secure file transfer (SFTP)', placeholder: 'sftp://files.sunlife.com/transfers' },
]

const emptyDestination: Destination = { team: teams[0].value, method: methods[0].value, address: '' }

function readDestination(value: unknown): Destination | null {
  if (typeof value !== 'object' || value === null) return null
  const { team, method, address } = value as Record<string, unknown>
  return typeof team === 'string' && typeof method === 'string' && typeof address === 'string'
    ? { team, method, address } : null
}

function readFieldErrors(value: unknown): FieldErrors {
  const raw = typeof value === 'object' && value !== null ? (value as Record<string, unknown>).fieldErrors : null
  if (typeof raw !== 'object' || raw === null) return {}
  const errors: FieldErrors = {}
  for (const field of ['team', 'method', 'address'] as const) {
    const message = (raw as Record<string, unknown>)[field]
    if (typeof message === 'string') errors[field] = message
  }
  return errors
}

function labelOf(options: Option[], value: string) {
  return options.find((option) => option.value === value)?.label ?? value
}

function Select({ id, label, options, value, error, onChange }: {
  id: string; label: string; options: Option[]; value: string; error?: string; onChange: (value: string) => void
}) {
  return (
    <>
      <label htmlFor={id}>{label}</label>
      <div className="destination-select">
        <span>{labelOf(options, value)}</span>
        <img src={chevronDown} alt="" width={14} height={14} />
        <select id={id} value={value} onChange={(event) => onChange(event.target.value)}
          aria-invalid={error ? true : undefined} aria-describedby={error ? `${id}-error` : undefined}>
          {options.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
        </select>
      </div>
      {error && <p className="destination-field-error" id={`${id}-error`}>{error}</p>}
    </>
  )
}

/** NTF-24: a manager chooses where confirmed-death transfers are sent. */
export default function TransferDestinationPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const id = useId()
  // Sends the signed-in user's Auth0 token, so the API can check the MANAGER role.
  const api = useCallback(async (url: string, init: RequestInit = {}) => {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    const headers = new Headers(init.headers)
    if (token) headers.set('Authorization', `Bearer ${token}`)
    return fetch(url, { ...init, headers, cache: 'no-store' })
  }, [getAccessToken])
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [saved, setSaved] = useState<Destination | null>(null)
  const [form, setForm] = useState<Destination>(emptyDestination)
  const [errors, setErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [confirmation, setConfirmation] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let active = true
    async function loadDestination() {
      try {
        const response = await api('/api/transfer-destinations/current')
        if (!active) return
        if (response.status === 404) {
          setSaved(null)
          setForm(emptyDestination)
        } else {
          const destination = response.ok ? readDestination(await response.json()) : null
          if (!destination) throw new Error('Unexpected response')
          if (!active) return
          setSaved(destination)
          setForm(destination)
        }
        setLoad('ready')
      } catch {
        if (active) setLoad('error')
      }
    }
    void loadDestination()
    return () => { active = false }
  }, [attempt, api])

  function change(field: Field, value: string) {
    setForm((current) => ({ ...current, [field]: value }))
    setConfirmation(null)
  }

  function cancel() {
    setForm(saved ?? emptyDestination)
    setErrors({})
    setFormError(null)
    setConfirmation(null)
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSaving(true)
    setFormError(null)
    setConfirmation(null)
    try {
      const response = await api('/api/transfer-destinations', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(form),
      })
      if (response.status === 201) {
        const destination = readDestination(await response.json()) ?? form
        setSaved(destination)
        setForm(destination)
        setErrors({})
        setConfirmation(`Destination saved. Transfers approved from now on go to ${labelOf(teams, destination.team)}.`)
        return
      }
      if (response.status === 400) {
        const body: unknown = await response.json().catch(() => null)
        const fieldErrors = readFieldErrors(body)
        setErrors(fieldErrors)
        if (Object.keys(fieldErrors).length === 0) setFormError('The destination was not saved. Check the details and try again.')
        return
      }
      setFormError(response.status === 403
        ? 'Only a manager can change the transfer destination.'
        : 'The destination could not be saved. Please try again.')
    } catch {
      setFormError('The destination could not be saved. Please check your connection and try again.')
    } finally {
      setSaving(false)
    }
  }

  const method = methods.find((option) => option.value === form.method) ?? methods[0]
  const addressId = `${id}-address`

  return (
    <div className="destination-page">
      <div className="destination-head">
        <h1>Transfer destination</h1>
        <p>Choose where confirmed-death transfers are sent. Only a manager can change this.</p>
      </div>

      {load === 'loading' && <p role="status">Loading the current destination…</p>}
      {load === 'error' && (
        <div className="destination-card" role="alert">
          <h2>Could not load the destination</h2>
          <p className="destination-hint">Please check your connection and try again.</p>
          <div className="destination-actions">
            <button className="destination-save" type="button" onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>
              Try again
            </button>
          </div>
        </div>
      )}
      {load === 'ready' && (
        <form className="destination-card" onSubmit={submit} noValidate aria-labelledby={`${id}-title`}>
          <h2 id={`${id}-title`}>Destination</h2>
          <Select id={`${id}-team`} label="Destination team" options={teams} value={form.team}
            error={errors.team} onChange={(value) => change('team', value)} />
          <Select id={`${id}-method`} label="Delivery method" options={methods} value={form.method}
            error={errors.method} onChange={(value) => change('method', value)} />

          <label htmlFor={addressId}>Delivery address</label>
          <div className={`destination-input${errors.address ? ' has-error' : ''}`}>
            <input id={addressId} name="address" type={form.method === 'SECURE_EMAIL' ? 'email' : 'text'}
              autoComplete="off" placeholder={method.placeholder} value={form.address}
              aria-invalid={errors.address ? true : undefined}
              aria-describedby={errors.address ? `${addressId}-error` : undefined}
              onChange={(event) => change('address', event.target.value)} />
          </div>
          {errors.address && <p className="destination-field-error" id={`${addressId}-error`}>{errors.address}</p>}
          <p className="destination-hint">Changes apply to transfers approved after you save.</p>

          {formError && <p className="destination-form-error" role="alert">{formError}</p>}
          {confirmation && <p className="destination-saved" role="status">{confirmation}</p>}
          <div className="destination-actions">
            <button className="destination-save" type="submit" disabled={saving}>
              {saving ? 'Saving…' : 'Save destination'}
            </button>
            <button className="destination-cancel" type="button" onClick={cancel} disabled={saving}>Cancel</button>
          </div>
        </form>
      )}
    </div>
  )
}
