import { useCallback, useEffect, useMemo, useState } from 'react'
import App from './App'
import type { ClientAuth } from './App'
import { checkAccount, clearSession, isSessionKey, readSession, requestSignIn, saveSession } from './session'
import type { Session } from './session'

/**
 * The app with sign-in (NTF-57): clients (NTF-4) and staff (NTF-21) sign in on Notify's own page,
 * and sign out (NTF-16) back to a Notify page. Used only when Auth0 is configured.
 */
export default function SessionApp() {
  const [session, setSession] = useState<Session | null>(() => readSession())

  // NTF-16: after signing out, the browser's Back button can restore a signed-in page from the
  // back/forward cache without running any code. Reload it so the app checks the session again.
  // Signing in or out in another tab does the same here.
  useEffect(() => {
    function onPageShow(event: PageTransitionEvent) {
      if (event.persisted) window.location.reload()
    }
    function onStorage(event: StorageEvent) {
      if (isSessionKey(event.key)) window.location.reload()
    }
    window.addEventListener('pageshow', onPageShow)
    window.addEventListener('storage', onStorage)
    return () => {
      window.removeEventListener('pageshow', onPageShow)
      window.removeEventListener('storage', onStorage)
    }
  }, [])

  // Scenario 4: when the token expires, go back to Notify's sign-in page.
  useEffect(() => {
    if (!session) return
    const timer = window.setTimeout(() => {
      clearSession()
      window.location.assign('/sign-in')
    }, Math.min(Math.max(0, session.expiresAt - Date.now()), 2 ** 31 - 1))
    return () => window.clearTimeout(timer)
  }, [session])

  const getAccessToken = useCallback(async () => readSession()?.accessToken, [])

  const clientAuth = useMemo<ClientAuth>(() => ({
    getAccessToken: session ? getAccessToken : undefined,
    signIn: async (email, password) => {
      const result = await requestSignIn(email, password)
      if (!result.ok) return result.message
      // Only keep the session if Notify accepts the token; otherwise the sign-in page would wait forever.
      const accountMessage = await checkAccount(result.session.accessToken)
      if (accountMessage) return accountMessage
      saveSession(result.session)
      setSession(result.session)
      return null
    },
    // NTF-16: forget the token and reload, so no signed-in page or data stays in memory.
    signOut: (returnTo = '/') => {
      clearSession()
      window.location.replace(returnTo)
    },
  }), [session, getAccessToken])

  return <App clientAuth={clientAuth} />
}
