import { BrowserRouter, Navigate, NavLink, Outlet, Route, Routes, useLocation } from 'react-router'
import AccountsPage from './AccountsPage'
import AppShell from './AppShell'
import NoticePage from './NoticePage'
import NoticeSearchPage from './NoticeSearchPage'
import PublicShell from './PublicShell'
import SignInPage from './SignInPage'
import StatisticsPage from './StatisticsPage'
import TeamWorkloadPage from './TeamWorkloadPage'
import TransferDestinationPage from './TransferDestinationPage'
import SupportTicketPage from './SupportTicketPage'
import { useCurrentUser } from './auth'
import type { GetAccessToken, User } from './auth'
import './HomePage.css'

function PlaceholderPage({ title }: { title: string }) {
  return <div className="page-stack"><h1>{title}</h1><div className="content-card"><p>Coming soon</p></div></div>
}

function HomePage({ user }: { user: User }) {
  return <div className="page-stack home-page">
    <header className="home-page-header">
      <h1>{user.role === 'MANAGER' ? `Welcome back, ${user.name.trim().split(/\s+/)[0]}` : 'Home'}</h1>
      {user.role === 'MANAGER' && <NavLink className="home-workload-link" to="/workload">Team workload</NavLink>}
    </header>
    <div className="content-card"><p>Coming soon</p></div>
  </div>
}

function MessagePage({ title, message }: { title: string; message: string }) {
  return (
    <div className="message-card">
      <h1>{title}</h1>
      <p>{message}</p>
      <NavLink className="primary-button" to="/">Back to home</NavLink>
    </div>
  )
}

/**
 * Sign-in through Auth0: clients (NTF-4) and staff (NTF-21). Absent when Auth0 is not configured.
 */
export type ClientAuth = {
  getAccessToken?: GetAccessToken
  /** Opens Auth0 Universal Login, pre-filled with the email when given. */
  signIn: (email?: string) => void
  /** NTF-16: ends the Auth0 session and returns to `returnTo` (an app path, default "/"). */
  signOut: (returnTo?: string) => void
  /** NTF-21: why the last Auth0 sign-in failed or was cancelled; null when it did not. */
  signInError?: string | null
}

function TransfersPage() {
  return (
    <div className="page-stack">
      <h1>Transfers</h1>
      <div className="content-card">
        <p>Coming soon</p>
        <p><NavLink to="/transfers/destination">Set the transfer destination</NavLink></p>
      </div>
    </div>
  )
}

function ManagerOnly({ user, redirectTo = '/access-denied' }: { user: User; redirectTo?: string }) {
  return user.role === 'MANAGER' ? <Outlet /> : <Navigate to={redirectTo} replace />
}

function AppRoutes({ user, clientAuth }: { user: User | null; clientAuth?: ClientAuth }) {
  const { search } = useLocation()
  if (!user || user.role === 'CLIENT') {
    // NTF-21: Auth0 returns failed or cancelled sign-ins to "/?error=..."; show them on the
    // sign-in page. Only while the error is in the URL, so "/" still opens the public site later.
    const signInFailed = !user && Boolean(clientAuth?.signInError) && new URLSearchParams(search).has('error')
    return (
      <Routes>
        {/* NTF-21: the Figma "Start / Sign in" page has its own header, outside the public shell.
            A signed-in client has nothing to sign in to, so goes home. */}
        <Route path="sign-in" element={user
          ? <Navigate to="/" replace />
          : <SignInPage signIn={clientAuth?.signIn} error={clientAuth?.signInError} />} />
        <Route element={<PublicShell isClient={user?.role === 'CLIENT'} clientAuth={clientAuth} />}>
          <Route index element={signInFailed ? <Navigate to="/sign-in" replace /> : <PlaceholderPage title="Obituaries" />} />
          <Route path="browse" element={<PlaceholderPage title="Browse notices" />} />
          <Route path="newspapers" element={<PlaceholderPage title="Newspapers" />} />
          <Route path="how-it-works" element={<PlaceholderPage title="How it works" />} />
          <Route path="help" element={<PlaceholderPage title="Help" />} />
          <Route path="support/new" element={user?.role === 'CLIENT'
            ? <SupportTicketPage getAccessToken={clientAuth?.getAccessToken} />
            : <MessagePage title="Client sign in required" message="Sign in as a client to submit a support ticket." />} />
          <Route path="notices/:id" element={<PlaceholderPage title="Notice details" />} />
          {/* NTF-44: search collected notices by name, and open the full notice. */}
          <Route path="search" element={<NoticeSearchPage />} />
          <Route path="notices/:id" element={<NoticePage />} />
          {['investigations', 'reports', 'statistics', 'support', 'accounts', 'transfers', 'transfers/destination'].map((path) =>
            <Route key={path} path={path} element={<Navigate to="/" replace />} />)}
          <Route path="*" element={<MessagePage title="Page not found" message="We couldn't find the page you're looking for." />} />
        </Route>
      </Routes>
    )
  }

  return (
    <Routes>
      {/* NTF-21: staff are already signed in. */}
      <Route path="sign-in" element={<Navigate to="/" replace />} />
      <Route element={<AppShell user={user} onSignOut={clientAuth ? () => clientAuth.signOut('/sign-in') : undefined} />}>
        <Route index element={<HomePage user={user} />} />
        <Route path="investigations" element={<PlaceholderPage title="Investigations" />} />
        {/* NTF-44: employees search the same collected notices to start an investigation. */}
        <Route path="search" element={<NoticeSearchPage />} />
        <Route path="notices/:id" element={<NoticePage />} />
        <Route path="reports" element={<PlaceholderPage title="Reports" />} />
        <Route path="statistics" element={<StatisticsPage user={user} getAccessToken={clientAuth?.getAccessToken} />} />
        <Route element={<ManagerOnly user={user} redirectTo="/statistics" />}>
          <Route path="workload" element={<TeamWorkloadPage getAccessToken={clientAuth?.getAccessToken} />} />
        </Route>
        <Route path="support" element={<PlaceholderPage title="Support" />} />
        <Route path="support/new" element={<Navigate to="/access-denied" replace />} />
        <Route element={<ManagerOnly user={user} />}>
          <Route path="accounts" element={<AccountsPage getAccessToken={clientAuth?.getAccessToken} />} />
          <Route path="transfers" element={<TransfersPage />} />
          <Route path="transfers/destination" element={<TransferDestinationPage getAccessToken={clientAuth?.getAccessToken} />} />
        </Route>
        <Route path="access-denied" element={<MessagePage title="Access denied" message="You don't have permission to view this page." />} />
        <Route path="*" element={<MessagePage title="Page not found" message="We couldn't find the page you're looking for." />} />
      </Route>
    </Routes>
  )
}

export default function App({ clientAuth }: { clientAuth?: ClientAuth }) {
  const { state, retry } = useCurrentUser(clientAuth?.getAccessToken)
  if (state.kind === 'loading') return <div className="standalone-page"><p role="status">Loading your account…</p></div>
  if (state.kind === 'error') return <div className="standalone-page"><div className="message-card"><h1>Could not load your account</h1><p>Please check your connection and try again.</p><button className="primary-button" type="button" onClick={retry}>Try again</button></div></div>
  return <BrowserRouter><AppRoutes user={state.kind === 'sign-in' ? null : state.user} clientAuth={clientAuth} /></BrowserRouter>
}
