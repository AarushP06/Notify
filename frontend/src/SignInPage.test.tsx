import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import SignInPage from './SignInPage'

function renderPage(props: Parameters<typeof SignInPage>[0] = {}) {
  return render(<MemoryRouter><SignInPage {...props} /></MemoryRouter>)
}

describe('NTF-21 sign-in page', () => {
  it('matches the Figma "Start / Sign in" content', () => {
    renderPage({ signIn: vi.fn() })

    expect(screen.getByRole('link', { name: 'Notify home' })).toHaveAttribute('href', '/')
    expect(screen.getByRole('heading', { name: 'Welcome to Notify', level: 1 })).toBeInTheDocument()
    expect(screen.getByText('Sign in to access your Notify workspace.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Sign in', level: 2 })).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toHaveAttribute('placeholder', 'name@company.com')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
    // Passwords are only ever typed on Auth0's page.
    expect(screen.queryByLabelText(/password/i)).not.toBeInTheDocument()
    expect(document.querySelector('input[type="password"]')).toBeNull()
  })

  it('asks for an email before going to Auth0', () => {
    const signIn = vi.fn()
    renderPage({ signIn })

    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Enter your email.')
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true')

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'marie' } })
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a valid email address')
    expect(signIn).not.toHaveBeenCalled()
  })

  it('shows a loading state and sends only one sign-in request', () => {
    const signIn = vi.fn()
    renderPage({ signIn })

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'marie.dubois@sunlife.com' } })
    fireEvent.submit(screen.getByRole('button', { name: 'Sign in' }))
    const button = screen.getByRole('button', { name: 'Redirecting to sign in…' })
    expect(button).toBeDisabled()
    expect(button).toHaveAttribute('aria-busy', 'true')
    fireEvent.submit(button)
    expect(signIn).toHaveBeenCalledExactlyOnceWith('marie.dubois@sunlife.com')
  })

  it('lets the user try again after cancelling on Auth0 with the Back button', () => {
    renderPage({ signIn: vi.fn() })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'marie.dubois@sunlife.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('button', { name: 'Redirecting to sign in…' })).toBeDisabled()

    act(() => {
      const event = new Event('pageshow') as PageTransitionEvent
      Object.defineProperty(event, 'persisted', { value: true })
      window.dispatchEvent(event)
    })
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
  })

  it('shows why the last Auth0 sign-in failed', () => {
    renderPage({ signIn: vi.fn(), error: 'This account is blocked. Contact your manager to restore access.' })
    expect(screen.getByRole('alert')).toHaveTextContent('This account is blocked.')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
  })

  it('explains when Auth0 is not configured', () => {
    renderPage()
    expect(screen.getByRole('alert')).toHaveTextContent('Sign-in is not configured on this server yet.')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeDisabled()
  })
})
