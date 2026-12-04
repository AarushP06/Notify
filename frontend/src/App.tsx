import { BrowserRouter, Navigate, NavLink, Outlet, Route, Routes } from 'react-router'
import AppShell from './AppShell'
import PublicShell from './PublicShell'
import { useCurrentUser } from './auth'
import type { User } from './auth'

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

function ManagerOnly({ user }: { user: User }) {
  return user.role === 'MANAGER' ? <Outlet /> : <Navigate to="/access-denied" replace />
}

function AppRoutes({ user }: { user: User | null }) {
  if (!user || user.role === 'CLIENT') {
    return (
      <Routes>
        <Route element={<PublicShell isClient={user?.role === 'CLIENT'} />}>
          <Route index element={<PlaceholderPage title="Obituaries" />} />
          <Route path="obituaries/:id" element={<PlaceholderPage title="Obituary details" />} />
          <Route path="support" element={<PlaceholderPage title="Support" />} />
          {user ? <Route path="my-account" element={<PlaceholderPage title="My account" />} /> : <>
            <Route path="sign-in" element={<PlaceholderPage title="Sign in" />} />
            <Route path="register" element={<PlaceholderPage title="Register" />} />
          </>}
          <Route path="*" element={<Navigate to="/" replace />} />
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
        <Route element={<ManagerOnly user={user} />}>
          <Route path="accounts" element={<PlaceholderPage title="Users" />} />
          <Route path="transfers" element={<PlaceholderPage title="Transfers" />} />
        </Route>
        <Route path="access-denied" element={<MessagePage title="Access denied" message="You don't have permission to view this page." />} />
        <Route path="*" element={<MessagePage title="Page not found" message="We couldn't find the page you're looking for." />} />
      </Route>
    </Routes>
  )
}

export default function App() {
  const { state, retry } = useCurrentUser()
  if (state.kind === 'loading') return <div className="standalone-page"><p role="status">Loading your account…</p></div>
  if (state.kind === 'error') return <div className="standalone-page"><div className="message-card"><h1>Could not load your account</h1><p>Please check your connection and try again.</p><button className="primary-button" type="button" onClick={retry}>Try again</button></div></div>
  return <BrowserRouter><AppRoutes user={state.kind === 'sign-in' ? null : state.user} /></BrowserRouter>
}
