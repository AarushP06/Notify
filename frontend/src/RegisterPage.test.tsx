import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import RegisterPage from './RegisterPage'

const generatedPassword = `Aa1${crypto.randomUUID()}`

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function fill(label: RegExp | string, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

function fillValidDetails() {
  fill('First name', 'Alex')
  fill('Last name', 'Tremblay')
  fill('Email', 'alex@example.test')
  fill('Password', generatedPassword)
}

describe('Create your client account page', () => {
  it('shows the Figma layout content and form fields', () => {
    render(<RegisterPage />)
    expect(screen.getByRole('heading', { name: 'Create your client account' })).toBeInTheDocument()
    expect(screen.getByText('Look up public obituary notices.')).toBeInTheDocument()
    for (const label of ['First name', 'Last name', 'Email', 'Password']) {
      expect(screen.getByLabelText(label)).toBeInTheDocument()
    }
    expect(screen.getByLabelText(/Phone number/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Back/ })).toHaveAttribute('href', '/')
  })

  it('shows and hides the password', () => {
    render(<RegisterPage />)
    const password = screen.getByLabelText('Password')
    expect(password).toHaveAttribute('type', 'password')
    fireEvent.click(screen.getByRole('button', { name: 'Show' }))
    expect(password).toHaveAttribute('type', 'text')
    fireEvent.click(screen.getByRole('button', { name: 'Hide' }))
    expect(password).toHaveAttribute('type', 'password')
  })
})

describe('Scenario 1: successful registration', () => {
  it('creates the account and lets the visitor sign in', async () => {
    const fetch = vi.fn().mockResolvedValue(json(201, { id: 1, firstName: 'Alex', lastName: 'Tremblay', phoneNumber: null }))
    vi.stubGlobal('fetch', fetch)
    const signIn = vi.fn()
    render(<RegisterPage signIn={signIn} />)

    fillValidDetails()
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))

    expect(await screen.findByRole('heading', { name: 'Your account is ready' })).toBeInTheDocument()
    const [url, init] = fetch.mock.calls[0]
    expect(url).toBe('/api/clients/register')
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body)).toEqual({
      firstName: 'Alex', lastName: 'Tremblay', email: 'alex@example.test', password: generatedPassword, phoneNumber: '',
    })

    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(signIn).toHaveBeenCalledWith('alex@example.test')
  })
})

describe('Scenario 2: invalid details', () => {
  it('shows each field to correct and creates no account', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(400, {
      title: 'Invalid registration details',
      fieldErrors: { firstName: 'Enter your first name.', email: 'Enter a valid email, like name@example.com.' },
    })))
    render(<RegisterPage />)

    fill('Email', 'not-an-email')
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Please correct the highlighted fields.')
    const firstName = screen.getByLabelText('First name')
    expect(firstName).toHaveAttribute('aria-invalid', 'true')
    expect(firstName).toHaveAccessibleDescription('Enter your first name.')
    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Enter a valid email, like name@example.com.')
    expect(screen.getByLabelText('Email')).toHaveValue('not-an-email')
    expect(screen.getByLabelText('Last name')).not.toHaveAttribute('aria-invalid')
    expect(screen.queryByRole('heading', { name: 'Your account is ready' })).not.toBeInTheDocument()
  })

  it('explains when registration is unavailable', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(503, { title: 'Registration unavailable' })))
    render(<RegisterPage />)
    fillValidDetails()
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Registration is unavailable right now')
    expect(screen.getByRole('button', { name: 'Create account' })).toBeEnabled()
  })

  it('handles a network failure without losing the form', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    render(<RegisterPage />)
    fillValidDetails()
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('check your connection')
    expect(screen.getByLabelText('First name')).toHaveValue('Alex')
  })
})
