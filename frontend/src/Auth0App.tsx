import { useAuth0 } from '@auth0/auth0-react'
import { useMemo } from 'react'
import App from './App'
import type { ClientAuth } from './App'
import { signInErrorMessage } from './signInError'

/** The app with Auth0 sign-in: clients (NTF-4) and staff (NTF-21). Used only when Auth0 is configured. */
export default function Auth0App() {
  const { isLoading, isAuthenticated, error, getAccessTokenSilently, loginWithRedirect, logout } = useAuth0()

  const clientAuth = useMemo<ClientAuth>(() => ({
    getAccessToken: isAuthenticated ? () => getAccessTokenSilently() : undefined,
    // NTF-21: Auth0 Universal Login checks the password; Notify never sees it.
    signIn: (email) => void loginWithRedirect(email ? { authorizationParams: { login_hint: email } } : undefined),
    signOut: () => void logout({ logoutParams: { returnTo: window.location.origin } }),
    signInError: isAuthenticated ? null : signInErrorMessage(error),
  }), [isAuthenticated, error, getAccessTokenSilently, loginWithRedirect, logout])

  if (isLoading) return <div className="standalone-page"><p role="status">Loading your account…</p></div>
  return <App clientAuth={clientAuth} />
}
