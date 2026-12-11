import { useAuth0 } from '@auth0/auth0-react'
import { useEffect, useMemo } from 'react'
import App from './App'
import type { ClientAuth } from './App'
import { signInErrorMessage } from './signInError'

/**
 * The app with Auth0 sign-in: clients (NTF-4) and staff (NTF-21), and sign-out (NTF-16).
 * Used only when Auth0 is configured.
 */
export default function Auth0App() {
  const { isLoading, isAuthenticated, error, getAccessTokenSilently, loginWithRedirect, logout } = useAuth0()

  // NTF-16: after signing out, the browser's Back button can restore a signed-in page from the
  // back/forward cache without running any code. Reload it so the app checks the session again.
  useEffect(() => {
    function onPageShow(event: PageTransitionEvent) {
      if (event.persisted) window.location.reload()
    }
    window.addEventListener('pageshow', onPageShow)
    return () => window.removeEventListener('pageshow', onPageShow)
  }, [])

  const clientAuth = useMemo<ClientAuth>(() => ({
    getAccessToken: isAuthenticated ? () => getAccessTokenSilently() : undefined,
    // NTF-21: Auth0 Universal Login checks the password; Notify never sees it.
    // prompt: 'login' always asks for the password, even if Auth0 remembers a previous sign-in.
    signIn: (email) => void loginWithRedirect({
      authorizationParams: email ? { login_hint: email, prompt: 'login' } : { prompt: 'login' },
    }),
    // NTF-16: logout() clears the tokens cached in localStorage and ends the Auth0 session, then
    // Auth0 returns to this app. Every returnTo URL must be in Auth0's "Allowed Logout URLs".
    signOut: (returnTo = '/') => void logout({ logoutParams: { returnTo: window.location.origin + returnTo } }),
    signInError: isAuthenticated ? null : signInErrorMessage(error),
  }), [isAuthenticated, error, getAccessTokenSilently, loginWithRedirect, logout])

  if (isLoading) return <div className="standalone-page"><p role="status">Loading your account…</p></div>
  return <App clientAuth={clientAuth} />
}
