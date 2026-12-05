import { useAuth0 } from '@auth0/auth0-react'
import { useMemo } from 'react'
import App from './App'
import type { ClientAuth } from './App'

/** NTF-4: the app with client sign-in through Auth0. Used only when Auth0 is configured. */
export default function Auth0App() {
  const { isLoading, isAuthenticated, getAccessTokenSilently, loginWithRedirect, logout } = useAuth0()

  const clientAuth = useMemo<ClientAuth>(() => ({
    getAccessToken: isAuthenticated ? () => getAccessTokenSilently() : undefined,
    signIn: () => void loginWithRedirect(),
    signOut: () => void logout({ logoutParams: { returnTo: window.location.origin } }),
  }), [isAuthenticated, getAccessTokenSilently, loginWithRedirect, logout])

  if (isLoading) return <div className="standalone-page"><p role="status">Loading your account…</p></div>
  return <App clientAuth={clientAuth} />
}
