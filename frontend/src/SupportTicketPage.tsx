import { useEffect, useId, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import type { GetAccessToken } from './auth'
import './SupportTicketPage.css'

type Fields = { subject: string; description: string }
type Errors = Partial<Fields>
const limits = { subject: 200, description: 5000 }
const labels = { subject: 'Subject', description: 'Description' }

export default function SupportTicketPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const id = useId()
  const pending = useRef(false)
  const formRef = useRef<HTMLFormElement>(null)
  const [form, setForm] = useState<Fields>({ subject: '', description: '' })
  const [errors, setErrors] = useState<Errors>({})
  const [saving, setSaving] = useState(false)
  const [failure, setFailure] = useState('')
  const [ticketNumber, setTicketNumber] = useState('')

  useEffect(() => {
    if (saving) return
    const field = (['subject', 'description'] as const).find(key => errors[key])
    if (field) formRef.current?.querySelector<HTMLElement>(`[name="${field}"]`)?.focus()
  }, [errors, saving])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending.current) return
    setFailure('')
    setTicketNumber('')
    const next: Errors = {}
    for (const field of ['subject', 'description'] as const) {
      if (!form[field].trim()) next[field] = `${labels[field]} is required.`
      else if (form[field].length > limits[field]) next[field] = `${labels[field]} must be ${limits[field]} characters or fewer.`
    }
    setErrors(next)
    if (Object.keys(next).length) return
    pending.current = true
    setSaving(true)
    try {
      const token = getAccessToken ? await getAccessToken() : undefined
      // Auth0 failures must not silently fall back to an anonymous submission.
      if (getAccessToken && !token) throw new Error('Sign in required')
      const response = await fetch('/api/support-tickets', {
        method: 'POST', cache: 'no-store',
        headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
        body: JSON.stringify(form),
      })
      const body = await response.json().catch(() => null)
      if (response.status === 201 && typeof body?.ticketNumber === 'string' && /^SUP-\d{6,}$/.test(body.ticketNumber)) {
        setTicketNumber(body.ticketNumber)
        setForm({ subject: '', description: '' })
        return
      }
      if (response.status === 400 && body?.fieldErrors) {
        const fieldErrors: Errors = {}
        for (const field of ['subject', 'description'] as const) {
          if (typeof body.fieldErrors[field] === 'string') fieldErrors[field] = body.fieldErrors[field]
        }
        if (Object.keys(fieldErrors).length) { setErrors(fieldErrors); return }
      }
      setFailure(response.status === 401 ? 'Please sign in again before submitting your ticket.'
        : response.status === 403 ? 'A registered client account is required to submit a ticket.'
          : 'Submission failed. Please try again.')
    } catch {
      setFailure('Submission failed. Please check your connection and sign-in status, then try again.')
    } finally {
      pending.current = false
      setSaving(false)
    }
  }

  return (
    <div className="page-stack support-page">
      <h1 id={`${id}-title`}>Submit a support ticket</h1>
      <p>Tell us about the problem you need help with. Both fields are required.</p>
      <form ref={formRef} className="support-form content-card" onSubmit={submit} noValidate
        aria-labelledby={`${id}-title`} aria-busy={saving}>
        {(['subject', 'description'] as const).map(field => {
          const props = {
            id: `${id}-${field}`, name: field, value: form[field], required: true,
            maxLength: limits[field], disabled: saving,
            'aria-invalid': errors[field] ? true as const : undefined,
            'aria-describedby': `${id}-${field}-hint${errors[field] ? ` ${id}-${field}-error` : ''}`,
            onChange: (event: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
              setForm(current => ({ ...current, [field]: event.target.value }))
              setErrors(current => ({ ...current, [field]: undefined }))
              setTicketNumber('')
            },
          }
          return <div className="support-field" key={field}>
            <label htmlFor={props.id}>{labels[field]} <span aria-hidden="true">*</span></label>
            {field === 'subject' ? <input {...props} type="text" /> : <textarea {...props} rows={7} />}
            <p id={`${id}-${field}-hint`}>Maximum {limits[field]} characters.</p>
            {errors[field] && <p className="support-error" id={`${id}-${field}-error`} role="alert">{errors[field]}</p>}
          </div>
        })}
        {failure && <p className="support-error" role="alert">{failure}</p>}
        <button className="primary-button" type="submit" disabled={saving}>{saving ? 'Submitting…' : 'Submit ticket'}</button>
      </form>
      <div role="status" aria-live="polite">
        {saving && <p>Submitting…</p>}
        {ticketNumber && <div className="support-confirmation"><h2>Ticket submitted successfully</h2><p>Ticket number: <strong>{ticketNumber}</strong></p>
          {/* NTF-43: the support team's reply appears in the client's tickets. */}
          <p>Our reply will appear in <a href="/support/tickets">My support tickets</a>.</p></div>}
      </div>
    </div>
  )
}
