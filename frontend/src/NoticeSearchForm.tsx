import { useId, useState } from 'react'
import type { FormEvent } from 'react'

export default function SearchForm({ initial, autoFocus, error, busy = false, onSearch }: {
  busy?: boolean
  initial: string
  autoFocus: boolean
  error: string | null
  onSearch: (name: string) => void
}) {
  const inputId = useId()
  const [draft, setDraft] = useState(initial)
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!busy) onSearch(draft.trim())
  }
  return (
    <form className="notice-search-form" role="search" onSubmit={submit}>
      <label className="visually-hidden" htmlFor={inputId}>Name of the person</label>
      <div className={`notice-search-input${error ? ' has-error' : ''}`}>
        <input
          id={inputId}
          type="search"
          name="name"
          placeholder="Search by first or last name…"
          autoComplete="off"
          maxLength={100}
          autoFocus={autoFocus}
          value={draft}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${inputId}-error` : undefined}
          onChange={(event) => setDraft(event.target.value)}
        />
        <button type="submit" aria-label="Search" disabled={busy}>
          <svg width="18" height="18" viewBox="0 0 18 18" fill="none" aria-hidden="true" focusable="false">
            <circle cx="8" cy="8" r="5.5" stroke="currentColor" strokeWidth="1.8" />
            <path d="m12.2 12.2 3.3 3.3" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
          </svg>
        </button>
      </div>
      {error && <p className="notice-search-error" id={`${inputId}-error`} role="alert">{error}</p>}
    </form>
  )
}

