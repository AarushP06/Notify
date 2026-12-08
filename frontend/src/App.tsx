import { BrowserRouter, Navigate, NavLink, Outlet, Route, Routes } from 'react-router'
import AppShell from './AppShell'
import PublicShell from './PublicShell'
import TransferDestinationPage from './TransferDestinationPage'
import SupportTicketPage from './SupportTicketPage'
import { useCurrentUser } from './auth'
import type { GetAccessToken, User } from './auth'

function PlaceholderPage({ title }: { title: string }) {
  return <div className="page-stack"><h1>{title}</h1><div className="content-card"><p>Coming soon</p></div></div>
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

/** NTF-4: client sign-in with Auth0. Absent when Auth0 is not configured. */
export type ClientAuth = {
  getAccessToken?: GetAccessToken
  signIn: () => void
  signOut: () => void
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

function ManagerOnly({ user }: { user: User }) {
  return user.role === 'MANAGER' ? <Outlet /> : <Navigate to="/access-denied" replace />
}

function AppRoutes({ user, clientAuth }: { user: User | null; clientAuth?: ClientAuth }) {
  if (!user || user.role === 'CLIENT') {
    return (
      <Routes>
        <Route element={<PublicShell isClient={user?.role === 'CLIENT'} clientAuth={clientAuth} />}>
          <Route index element={<PlaceholderPage title="Obituaries" />} />
          <Route path="browse" element={<PlaceholderPage title="Browse notices" />} />
          <Route path="newspapers" element={<PlaceholderPage title="Newspapers" />} />
          <Route path="how-it-works" element={<PlaceholderPage title="How it works" />} />
          <Route path="help" element={<PlaceholderPage title="Help" />} />
          <Route path="support/new" element={user?.role === 'CLIENT'
            ? <SupportTicketPage getAccessToken={clientAuth?.getAccessToken} />
            : <MessagePage title="Client sign in required" message="Sign in as a client to submit a support ticket." />} />
          <Route path="notices/:id" element={<PlaceholderPage title="Notice details" />} />
          <Route path="sign-in" element={<PlaceholderPage title="Sign in" />} />
          {['investigations', 'reports', 'statistics', 'support', 'accounts', 'transfers', 'transfers/destination'].map((path) =>
            <Route key={path} path={path} element={<Navigate to="/" replace />} />)}
          <Route path="*" element={<MessagePage title="Page not found" message="We couldn't find the page you're looking for." />} />
        </Route>
      </Routes>
    )
  }

  return (
    <Routes>
      <Route element={<AppShell user={user} />}>
        <Route index element={<PlaceholderPage title="Home" />} />
        <Route path="investigations" element={<PlaceholderPage title="Investigations" />} />
        <Route path="reports" element={<PlaceholderPage title="Reports" />} />
        <Route path="statistics" element={<PlaceholderPage title="Statistics" />} />
        <Route path="support" element={<PlaceholderPage title="Support" />} />
        <Route path="support/new" element={<Navigate to="/access-denied" replace />} />
        <Route element={<ManagerOnly user={user} />}>
          <Route path="accounts" element={<PlaceholderPage title="Accounts" />} />
          <Route path="transfers" element={<TransfersPage />} />
          <Route path="transfers/destination" element={<TransferDestinationPage />} />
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
