import { useCallback, useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import type { GetAccessToken } from './auth'
import './AccountsPage.css'

type StaffRole = 'EMPLOYEE' | 'MANAGER'
type Language = 'EN' | 'FR'
type Permission = 'CLOSE_CASES' | 'GENERATE_REPORTS' | 'APPROVE_TRANSFERS'

export type Account = {
  id: string
  fullName: string
  email: string
  role: StaffRole
  language: Language
  permissions: Permission[]
  status: 'ACTIVE' | 'SUSPENDED'
}

type Activity = { action: string; details: string | null; performedBy: string; occurredAt: string }

type FormValues = { fullName: string; email: string; role: StaffRole | ''; language: Language; permissions: Permission[] }
type Field = 'fullName' | 'email' | 'role' | 'language'
type FieldErrors = Partial<Record<Field, string>>

const roleLabels: Record<StaffRole, string> = { EMPLOYEE: 'Employee', MANAGER: 'Manager' }
const permissionLabels: Record<Permission, string> = {
  CLOSE_CASES: 'Close cases',
  GENERATE_REPORTS: 'Generate reports',
  APPROVE_TRANSFERS: 'Approve transfers',
}
const actionLabels: Record<string, string> = {
  ACCOUNT_CREATED: 'Account created',
  ACCOUNT_UPDATED: 'Account updated',
  ROLE_CHANGED: 'Role changed',
}
const emptyForm: FormValues = { fullName: '', email: '', role: '', language: 'EN', permissions: [] }
// Same rule as the server: something@domain.tld, no spaces.
const emailPattern = /^[^@\s]+@[^@\s]+\.[^@\s]+$/

/** Checks done in the browser before sending (E1); the server checks the same rules again. */
function validate(values: FormValues): FieldErrors {
  const errors: FieldErrors = {}
  if (!values.fullName.trim()) errors.fullName = 'Enter the full name.'
  if (!values.email.trim()) errors.email = 'Enter the work email.'
  else if (!emailPattern.test(values.email.trim())) errors.email = 'Enter a valid email, like name@sunlife.com.'
  if (!values.role) errors.role = 'Choose a role.'
  return errors
}

function readFieldErrors(value: unknown): FieldErrors {
  if (typeof value !== 'object' || value === null) return {}
  const raw = (value as Record<string, unknown>).fieldErrors
  if (typeof raw !== 'object' || raw === null) return {}
  const errors: FieldErrors = {}
  for (const name of ['fullName', 'email', 'role', 'language'] as const) {
    const message = (raw as Record<string, unknown>)[name]
    if (typeof message === 'string') errors[name] = message
  }
  return errors
}

function useApi(getAccessToken?: GetAccessToken) {
  return useCallback(async (url: string, init: RequestInit = {}) => {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    const headers = new Headers(init.headers)
    if (token) headers.set('Authorization', `Bearer ${token}`)
    if (init.body) headers.set('Content-Type', 'application/json')
    return fetch(url, { ...init, headers, cache: 'no-store' })
  }, [getAccessToken])
}

type Panel = { mode: 'create' } | { mode: 'edit'; account: Account }

/** NTF-3 (US-01.6): Manage User Accounts. Managers create staff accounts and change them. */
export default function AccountsPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const api = useApi(getAccessToken)
  const [accounts, setAccounts] = useState<Account[] | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [panel, setPanel] = useState<Panel | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const response = await api('/api/accounts')
      if (!response.ok) throw new Error('Unable to load accounts')
      setAccounts(await response.json() as Account[])
      setLoadError(false)
    } catch {
      setLoadError(true)
    }
  }, [api])

  useEffect(() => {
    // Loading the list from the API on open is the effect's purpose.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void load()
  }, [load])

  function saved(account: Account, mode: Panel['mode'], roleChanged: boolean) {
    setPanel(null)
    setNotice(mode === 'create'
      ? `Account created for ${account.fullName} as ${roleLabels[account.role]}. They will get an email to set their password.`
      : roleChanged
        ? `Changes saved. ${account.fullName} is now ${roleLabels[account.role]}; the new role applies at their next sign-in.`
        : `Changes saved for ${account.fullName}.`)
    void load()
  }

  return (
    <div className="page-stack accounts-page">
      <div className="accounts-header">
        <div>
          <h1>Accounts</h1>
          <p className="accounts-subtitle">Create staff accounts and choose what each person can do.</p>
        </div>
        <button className="primary-button" type="button" onClick={() => { setNotice(null); setPanel({ mode: 'create' }) }}>
          Create account
        </button>
      </div>

      {notice && <p className="accounts-notice" role="status">{notice}</p>}

      <div className="accounts-layout">
        <div className="content-card accounts-card">
          {loadError && (
            <div className="accounts-banner" role="alert">
              Accounts could not be loaded. <button type="button" className="accounts-link" onClick={() => void load()}>Try again</button>
            </div>
          )}
          {!loadError && accounts === null && <p role="status">Loading accounts…</p>}
          {accounts !== null && accounts.length === 0 && <p>No accounts yet. Select Create account to add the first one.</p>}
          {accounts !== null && accounts.length > 0 && (
            <table className="accounts-table">
              <thead>
                <tr><th scope="col">Name</th><th scope="col">Email</th><th scope="col">Role</th><th scope="col">Status</th><th scope="col">Permissions</th><th scope="col"><span className="visually-hidden">Actions</span></th></tr>
              </thead>
              <tbody>
                {accounts.map((account) => (
                  <tr key={account.id} className={panel?.mode === 'edit' && panel.account.id === account.id ? 'selected' : undefined}>
                    <td>{account.fullName}</td>
                    <td>{account.email}</td>
                    <td><span className={`role-badge role-${account.role.toLowerCase()}`}>{roleLabels[account.role]}</span></td>
                    <td><span className={`status-badge status-${account.status.toLowerCase()}`}>{account.status === 'ACTIVE' ? 'Active' : 'Suspended'}</span></td>
                    <td>{account.permissions.length === 0 ? '—' : account.permissions.map((p) => permissionLabels[p]).join(', ')}</td>
                    <td>
                      <button type="button" className="secondary-button" aria-label={`Edit ${account.fullName}`}
                        onClick={() => { setNotice(null); setPanel({ mode: 'edit', account }) }}>
                        Edit
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        {panel && (
          <AccountForm
            key={panel.mode === 'edit' ? panel.account.id : 'create'}
            panel={panel}
            api={api}
            onCancel={() => setPanel(null)}
            onSaved={saved}
          />
        )}
      </div>
    </div>
  )
}

type Api = ReturnType<typeof useApi>

function AccountForm({ panel, api, onCancel, onSaved }: {
  panel: Panel
  api: Api
  onCancel: () => void
  onSaved: (account: Account, mode: Panel['mode'], roleChanged: boolean) => void
}) {
  const idPrefix = useId()
  const editing = panel.mode === 'edit' ? panel.account : null
  const [values, setValues] = useState<FormValues>(editing
    ? { fullName: editing.fullName, email: editing.email, role: editing.role, language: editing.language, permissions: editing.permissions }
    : emptyForm)
  const [errors, setErrors] = useState<FieldErrors>({})
  const [banner, setBanner] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [history, setHistory] = useState<Activity[] | null>(null)

  useEffect(() => {
    if (!editing) return
    let active = true
    void api(`/api/accounts/${editing.id}/activity`)
      .then((response) => response.ok ? response.json() as Promise<Activity[]> : [])
      .catch(() => [])
      .then((entries) => { if (active) setHistory(entries) })
    return () => { active = false }
  }, [api, editing])

  const title = editing ? 'Edit account' : 'Create account'

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setBanner(null)
    const localErrors = validate(values)
    setErrors(localErrors)
    if (Object.keys(localErrors).length > 0) return

    setSaving(true)
    try {
      const response = await api(editing ? `/api/accounts/${editing.id}` : '/api/accounts', {
        method: editing ? 'PUT' : 'POST',
        body: JSON.stringify({ ...values, fullName: values.fullName.trim(), email: values.email.trim() }),
      })
      if (response.ok) {
        const account = await response.json() as Account
        onSaved(account, panel.mode, editing !== null && editing.role !== account.role)
        return
      }
      if (response.status === 400 || response.status === 409) {
        const fieldErrors = readFieldErrors(await response.json().catch(() => null))
        setErrors(fieldErrors)
        if (Object.keys(fieldErrors).length === 0) setBanner('Some details are missing or invalid.')
        return
      }
      setBanner(response.status === 503
        ? 'The account could not be saved. Nothing was changed. Please try again later.'
        : 'The account could not be saved. Please try again.')
    } catch {
      setBanner('The account could not be saved. Please check your connection and try again.')
    } finally {
      setSaving(false)
    }
  }

  function textField(name: 'fullName' | 'email', label: string, type: string, placeholder?: string) {
    const inputId = `${idPrefix}-${name}`
    const error = errors[name]
    return (
      <div className="account-field">
        <label htmlFor={inputId}>{label}</label>
        <input id={inputId} name={name} type={type} placeholder={placeholder} value={values[name]}
          aria-invalid={error ? true : undefined} aria-describedby={error ? `${inputId}-error` : undefined}
          onChange={(event) => setValues((current) => ({ ...current, [name]: event.target.value }))} />
        {error && <p className="account-field-error" id={`${inputId}-error`}>{error}</p>}
      </div>
    )
  }

  return (
    <aside className="content-card account-panel" aria-labelledby={`${idPrefix}-title`}>
      <form onSubmit={submit} noValidate>
        <h2 id={`${idPrefix}-title`}>{title}</h2>
        {!editing && <p className="account-panel-note">The person gets an email to set their password.</p>}
        {editing && <p className="account-panel-note">A new role applies the next time the person signs in.</p>}

        {banner && <div className="accounts-banner" role="alert">{banner}</div>}

        {textField('fullName', 'Full name', 'text')}
        {textField('email', 'Work email', 'email', 'name@sunlife.com')}

        <div className="account-field">
          <label htmlFor={`${idPrefix}-role`}>Role</label>
          <select id={`${idPrefix}-role`} value={values.role}
            aria-invalid={errors.role ? true : undefined}
            aria-describedby={errors.role ? `${idPrefix}-role-error` : undefined}
            onChange={(event) => setValues((current) => ({ ...current, role: event.target.value as StaffRole | '' }))}>
            <option value="">Choose a role</option>
            <option value="EMPLOYEE">Employee</option>
            <option value="MANAGER">Manager</option>
          </select>
          {errors.role && <p className="account-field-error" id={`${idPrefix}-role-error`}>{errors.role}</p>}
        </div>

        <div className="account-field">
          <label htmlFor={`${idPrefix}-language`}>Language</label>
          <select id={`${idPrefix}-language`} value={values.language}
            onChange={(event) => setValues((current) => ({ ...current, language: event.target.value as Language }))}>
            <option value="EN">English</option>
            <option value="FR">Français</option>
          </select>
        </div>

        <fieldset className="account-permissions">
          <legend>Permissions</legend>
          {(Object.keys(permissionLabels) as Permission[]).map((permission) => (
            <label key={permission}>
              <input type="checkbox" checked={values.permissions.includes(permission)}
                onChange={(event) => setValues((current) => ({
                  ...current,
                  permissions: event.target.checked
                    ? [...current.permissions, permission]
                    : current.permissions.filter((p) => p !== permission),
                }))} />
              {permissionLabels[permission]}
            </label>
          ))}
        </fieldset>

        <div className="account-panel-actions">
          <button className="secondary-button" type="button" onClick={onCancel}>Cancel</button>
          <button className="primary-button" type="submit" disabled={saving}>
            {saving ? 'Saving…' : editing ? 'Save changes' : 'Create account'}
          </button>
        </div>
      </form>

      {editing && (
        <section className="account-history" aria-label="Activity history">
          <h3>Activity history</h3>
          {history === null && <p>Loading…</p>}
          {history !== null && history.length === 0 && <p>No activity yet.</p>}
          {history !== null && history.length > 0 && (
            <ul>
              {history.map((entry, index) => (
                <li key={index}>
                  <strong>{actionLabels[entry.action] ?? entry.action}</strong>
                  {entry.details && <span>{entry.details}</span>}
                  <small>{new Date(entry.occurredAt).toLocaleString()} · {entry.performedBy}</small>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </aside>
  )
}
