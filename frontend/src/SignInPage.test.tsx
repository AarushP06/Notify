import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import SignInPage from './SignInPage'
import { rememberSignInEmail } from './session'

const generatedPassword = `Aa1${crypto.randomUUID()}`

function renderPage(props: Parameters<typeof SignInPage>[0] = {}) {
  return render(<MemoryRouter><SignInPage {...props} /></MemoryRouter>)
}

function fillIn(email: string, password: string) {
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } })
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: password } })
}

afterEach(() => window.sessionStorage.clear())

describe('NTF-21 sign-in page', () => {
  it('matches the Figma "Start / Sign in" content', () => {
    renderPage({ signIn: vi.fn() })

    expect(screen.getByRole('link', { name: 'Notify home' })).toHaveAttribute('href', '/')
    expect(screen.getByRole('heading', { name: 'Welcome to Notify', level: 1 })).toBeInTheDocument()
    expect(screen.getByText('Sign in to access your Notify workspace.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Sign in', level: 2 })).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toHaveAttribute('placeholder', 'name@company.com')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
  })

  it('explains when Auth0 is not configured', () => {
    renderPage()
    expect(screen.getByRole('alert')).toHaveTextContent('Sign-in is not configured on this server yet.')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeDisabled()
  })
})

describe('NTF-57 seamless sign-in', () => {
  it('asks for the password on Notify, with no mention of Auth0', () => {
    renderPage({ signIn: vi.fn() })

    const password = screen.getByLabelText('Password')
    expect(password).toHaveAttribute('type', 'password')
    expect(password).toHaveAttribute('autocomplete', 'current-password')
    expect(screen.getByLabelText('Email')).toHaveAttribute('autocomplete', 'username')
    expect(document.body).not.toHaveTextContent(/auth0/i)
  })

  it('asks for a valid email and a password before signing in', () => {
    const signIn = vi.fn()
    renderPage({ signIn })

    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Enter your email.')
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true')

    fillIn('marie', '')
    expect(screen.getByRole('alert')).toHaveTextContent('Enter your password.')
    expect(screen.getByLabelText('Email')).not.toHaveAttribute('aria-invalid')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a valid email address')

    fillIn('marie.dubois@sunlife.com', '')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Enter your password.')
    expect(screen.getByLabelText('Password')).toHaveAttribute('aria-invalid', 'true')
    expect(signIn).not.toHaveBeenCalled()
  })

  it('signs in once with the trimmed email and the password, showing a loading state', async () => {
    const signIn = vi.fn(() => new Promise<string | null>(() => {}))
    renderPage({ signIn })

    fillIn(' marie.dubois@sunlife.com ', generatedPassword)
    fireEvent.submit(screen.getByRole('button', { name: 'Sign in' }))
    const button = await screen.findByRole('button', { name: 'Signing in…' })
    expect(button).toBeDisabled()
    expect(button).toHaveAttribute('aria-busy', 'true')
    fireEvent.submit(button)
    expect(signIn).toHaveBeenCalledExactlyOnceWith('marie.dubois@sunlife.com', generatedPassword)
  })

  it('stays on the page with the message after wrong credentials, and clears the password', async () => {
    const signIn = vi.fn().mockResolvedValue('The email or password is incorrect.')
    renderPage({ signIn })

    fillIn('marie.dubois@sunlife.com', generatedPassword)
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The email or password is incorrect.')
    expect(screen.getByLabelText('Password')).toHaveValue('')
    expect(screen.getByLabelText('Email')).toHaveValue('marie.dubois@sunlife.com')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
  })

  it('shows a general message if signing in throws', async () => {
    renderPage({ signIn: vi.fn().mockRejectedValue(new Error('network')) })

    fillIn('marie.dubois@sunlife.com', generatedPassword)
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('We could not sign you in. Please try again.')
  })

  it('fills in the email just registered (NTF-4), once', () => {
    rememberSignInEmail('alex@example.test')
    const { unmount } = renderPage({ signIn: vi.fn() })
    expect(screen.getByLabelText('Email')).toHaveValue('alex@example.test')
    unmount()

    renderPage({ signIn: vi.fn() })
    expect(screen.getByLabelText('Email')).toHaveValue('')
  })
})
