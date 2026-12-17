import { BrowserRouter, Navigate, NavLink, Outlet, Route, Routes } from 'react-router'
import SearchReportPage from './SearchReportPage'
import AccountsPage from './AccountsPage'
import AssessMatchPage from './AssessMatchPage'
import AppShell from './AppShell'
import CollectionSchedulePage from './CollectionSchedulePage'
import NoticePage from './NoticePage'
import InvestigationPage from './InvestigationPage'
import InvestigationsPage from './InvestigationsPage'
import TransfersPage from './TransfersPage'
import NoticeSearchPage from './NoticeSearchPage'
import PublicShell from './PublicShell'
import SignInPage from './SignInPage'
import StatisticsPage from './StatisticsPage'
import TeamWorkloadPage from './TeamWorkloadPage'
import TransferDestinationPage from './TransferDestinationPage'
import SupportTicketPage from './SupportTicketPage'
import SupportInboxPage, { SupportTicketManagerPage } from './SupportInboxPage'
import ClientSupportTicketsPage, { ClientSupportTicketPage } from './ClientSupportTicketsPage'
import { useCurrentUser } from './auth'
import type { GetAccessToken, User } from './auth'
import './HomePage.css'
import NotificationsPanel from './NotificationsPanel'

function PlaceholderPage({ title }: { title: string }) {
  return <div className="page-stack"><h1>{title}</h1><div className="content-card"><p>Coming soon</p></div></div>
}

function HomePage({ user, getAccessToken }: { user: User; getAccessToken?: GetAccessToken }) {
  return <div className="page-stack home-page">
    <header className="home-page-header">
      <h1>{user.role === 'MANAGER' ? `Welcome back, ${user.name.trim().split(/\s+/)[0]}` : 'Home'}</h1>
      {user.role === 'MANAGER' && <NavLink className="home-workload-link" to="/workload">Team workload</NavLink>}
    </header>
    {/* NTF-33: e.g. a manager approved or rejected a transfer this person prepared. */}
    <NotificationsPanel getAccessToken={getAccessToken} />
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
 * Sign-in for clients (NTF-4) and staff (NTF-21), on Notify's own page (NTF-57).
 * Absent when Auth0 is not configured.
 */
export type ClientAuth = {
  getAccessToken?: GetAccessToken
  /** Signs in with these credentials. Resolves to null when signed in, or a message to show. */
  signIn: (email: string, password: string) => Promise<string | null>
  /** NTF-16: ends the session and returns to `returnTo` (an app path, default "/"). */
  signOut: (returnTo?: string) => void
}

function ManagerOnly({ user, redirectTo = '/access-denied' }: { user: User; redirectTo?: string }) {
  return user.role === 'MANAGER' ? <Outlet /> : <Navigate to={redirectTo} replace />
}

function AppRoutes({ user, clientAuth }: { user: User | null; clientAuth?: ClientAuth }) {
  if (!user || user.role === 'CLIENT') {
    return (
      <Routes>
        {/* NTF-21: the Figma "Start / Sign in" page has its own header, outside the public shell.
            A signed-in client has nothing to sign in to, so goes home. */}
        <Route path="sign-in" element={user
          ? <Navigate to="/" replace />
          : <SignInPage signIn={clientAuth?.signIn} />} />
        <Route element={<PublicShell isClient={user?.role === 'CLIENT'} clientAuth={clientAuth} />}>
          <Route index element={<PlaceholderPage title="Obituaries" />} />
          <Route path="browse" element={<PlaceholderPage title="Browse notices" />} />
          <Route path="newspapers" element={<PlaceholderPage title="Newspapers" />} />
          <Route path="how-it-works" element={<PlaceholderPage title="How it works" />} />
          <Route path="help" element={<PlaceholderPage title="Help" />} />
          <Route path="support/new" element={user?.role === 'CLIENT'
            ? <SupportTicketPage getAccessToken={clientAuth?.getAccessToken} />
            : <MessagePage title="Client sign in required" message="Sign in as a client to submit a support ticket." />} />
          {/* NTF-43: a client's own tickets and the support team's replies. */}
          <Route path="support" element={<Navigate to={user?.role === 'CLIENT' ? '/support/tickets' : '/'} replace />} />
          <Route path="support/tickets" element={user?.role === 'CLIENT'
            ? <ClientSupportTicketsPage getAccessToken={clientAuth?.getAccessToken} />
            : <MessagePage title="Client sign in required" message="Sign in as a client to see your support tickets." />} />
          <Route path="support/tickets/:id" element={user?.role === 'CLIENT'
            ? <ClientSupportTicketPage getAccessToken={clientAuth?.getAccessToken} />
            : <MessagePage title="Client sign in required" message="Sign in as a client to see your support tickets." />} />
          <Route path="notices/:id" element={<PlaceholderPage title="Notice details" />} />
          {/* NTF-44: search collected notices by name, and open the full notice. */}
          <Route path="search" element={<NoticeSearchPage />} />
          <Route path="notices/:id" element={<NoticePage />} />
          <Route path="investigations/matches/:id" element={<MessagePage title="Access denied" message="You don't have permission to view this page." />} />
          {['investigations', 'reports', 'statistics', 'accounts', 'transfers', 'transfers/destination', 'collection'].map((path) =>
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
        <Route index element={<HomePage user={user} getAccessToken={clientAuth?.getAccessToken} />} />
        {/* The list of cases; each row links to Assess match (NTF-46) and the case details (NTF-40). */}
        <Route path="investigations" element={<InvestigationsPage getAccessToken={clientAuth?.getAccessToken} />} />
        <Route path="investigations/matches/:id" element={<AssessMatchPage getAccessToken={clientAuth?.getAccessToken} />} />
        {/* NTF-40: close a case (an NTF-46 candidate match, by its ID). */}
        <Route path="investigations/:id" element={<InvestigationPage getAccessToken={clientAuth?.getAccessToken} />} />
        {/* NTF-44: employees search the same collected notices to start an investigation. */}
        <Route path="notices/:id" element={<NoticePage />} />
        <Route path="reports" element={<SearchReportPage getAccessToken={clientAuth?.getAccessToken} />} />
        <Route path="search" element={<NoticeSearchPage staff getAccessToken={clientAuth?.getAccessToken} />} />
        {/* NTF-48: employees set the daily time notices are collected, and see the recorded runs. */}
        <Route path="collection" element={<CollectionSchedulePage getAccessToken={clientAuth?.getAccessToken} />} />
        <Route path="statistics" element={<StatisticsPage user={user} getAccessToken={clientAuth?.getAccessToken} />} />
        <Route element={<ManagerOnly user={user} redirectTo="/statistics" />}>
          <Route path="workload" element={<TeamWorkloadPage getAccessToken={clientAuth?.getAccessToken} />} />
        </Route>
        {/* NTF-43: managers answer and close client support tickets. */}
        <Route path="support" element={user.role === 'MANAGER'
          ? <SupportInboxPage getAccessToken={clientAuth?.getAccessToken} />
          : <MessagePage title="Support" message="Client support tickets are answered by managers." />} />
        <Route path="support/new" element={<Navigate to="/access-denied" replace />} />
        <Route element={<ManagerOnly user={user} />}>
          <Route path="support/tickets/:id" element={<SupportTicketManagerPage getAccessToken={clientAuth?.getAccessToken} />} />
        </Route>
        <Route element={<ManagerOnly user={user} />}>
          <Route path="accounts" element={<AccountsPage getAccessToken={clientAuth?.getAccessToken} />} />
          <Route path="transfers" element={<TransfersPage getAccessToken={clientAuth?.getAccessToken} />} />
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
