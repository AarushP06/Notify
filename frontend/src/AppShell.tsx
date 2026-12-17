import { useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import type { User } from './auth'
import StatusIndicator from './StatusIndicator'
import bellIcon from './assets/icons/bell.svg'
import homeEmployeeIcon from './assets/icons/home-employee.svg'
import homeManagerIcon from './assets/icons/home-manager.svg'
import investigationsIcon from './assets/icons/investigations.svg'
import reportsIcon from './assets/icons/reports.svg'
import collectionIcon from './assets/icons/collection.svg'
import accountsIcon from './assets/icons/accounts.svg'
import transfersIcon from './assets/icons/transfers.svg'
import statisticsIcon from './assets/icons/statistics.svg'
import supportIcon from './assets/icons/support.svg'
import searchIcon from './assets/icons/search.svg'
import signOutIcon from './assets/icons/sign-out.svg'

const pageTitles: Record<string, string> = {
  '/': 'Home',
  '/investigations': 'Investigations',
  '/reports': 'Reports',
  '/collection': 'Collection',
  '/statistics': 'Statistics',
  '/workload': 'Home  /  Team workload',
  '/accounts': 'Accounts',
  '/transfers': 'Transfers',
  '/transfers/destination': 'Transfers  /  Destination',
  '/support': 'Support',
  '/search': 'Search records',
  '/access-denied': 'Access denied',
}

function NavigationItem({ label, to, icon, activeOnWorkload = false, activeOnMatch = false }:
  { label: string; to: string; icon: string; activeOnWorkload?: boolean; activeOnMatch?: boolean }) {
  const { pathname } = useLocation()
  return (
    <NavLink to={to} end={to === '/'} className={({ isActive }) =>
      'nav-link' + (isActive || (activeOnWorkload && pathname === '/workload') ||
        (activeOnMatch && pathname.startsWith('/investigations/matches/')) ? ' active' : '')}>
      <img src={icon} alt="" />
      <span>{label}</span>
    </NavLink>
  )
}

/**
 * NTF-16: sign-out at the end of the user panel (Figma "Sidebar / User", which goes back to
 * "Start / Sign in"). Without Auth0 (local dev user) there is no session to end, so it stays disabled.
 */
function SignOutButton({ onSignOut }: { onSignOut?: () => void }) {
  const [signingOut, setSigningOut] = useState(false)
  if (!onSignOut) {
    return (
      <span className="sign-out-tooltip" title="Sign-out needs Auth0 (not configured)">
        <button className="sign-out-button" type="button" disabled aria-label="Sign out, unavailable without Auth0">
          <img src={signOutIcon} alt="" />
        </button>
      </span>
    )
  }
  return (
    <button
      className="sign-out-button"
      type="button"
      title="Sign out"
      aria-label="Sign out"
      disabled={signingOut}
      onClick={() => {
        // One click is enough: sign-out deletes the stored token and reloads Notify (NTF-57).
        setSigningOut(true)
        onSignOut()
      }}
    >
      <img src={signOutIcon} alt="" />
    </button>
  )
}

function Sidebar({ user, onSignOut }: { user: User; onSignOut?: () => void }) {
  const initials = user.name.trim().split(/\s+/).slice(0, 2).map((part) => part[0].toUpperCase()).join('')
  return (
    <aside className="sidebar">
      <NavLink to="/" className="brand" aria-label="Notify home">
        <span className="brand-mark"><img src={bellIcon} alt="" /></span>
        <span>Notify</span>
      </NavLink>

      <nav className="sidebar-nav" aria-label="Main navigation">
        <div className="nav-group">
          <div className="nav-heading">WORK</div>
          <NavigationItem label="Home" to="/" activeOnWorkload icon={user.role === 'MANAGER' ? homeManagerIcon : homeEmployeeIcon} />
          <NavigationItem label="Search records" to="/search" icon={searchIcon} />
          <NavigationItem label="Investigations" to="/investigations" activeOnMatch icon={investigationsIcon} />
          <NavigationItem label="Reports" to="/reports" icon={reportsIcon} />
          <NavigationItem label="Collection" to="/collection" icon={collectionIcon} />
        </div>
        <div className="nav-group">
          <div className="nav-heading">{user.role === 'MANAGER' ? 'ADMIN' : 'INSIGHTS'}</div>
          {user.role === 'MANAGER' && <>
            <NavigationItem label="Accounts" to="/accounts" icon={accountsIcon} />
            <NavigationItem label="Transfers" to="/transfers" icon={transfersIcon} />
          </>}
          <NavigationItem label="Statistics" to="/statistics" icon={statisticsIcon} />
        </div>
      </nav>

      <div className="sidebar-bottom">
        <NavigationItem label="Support" to="/support" icon={supportIcon} />
        <div className="user-panel">
          <span className="avatar" aria-hidden="true">{initials}</span>
          <span className="user-detail"><strong>{user.name}</strong><small>{user.role === 'MANAGER' ? 'Manager' : 'Employee'}</small></span>
          <SignOutButton onSignOut={onSignOut} />
        </div>
      </div>
    </aside>
  )
}

export default function AppShell({ user, onSignOut }: { user: User; onSignOut?: () => void }) {
  const { pathname } = useLocation()
  const [matchCaseNumber, setMatchCaseNumber] = useState<number | null>(null)
  const caseTitle = matchCaseNumber === null ? '' : `Case #${matchCaseNumber}  /  `
  const title = pathname.startsWith('/investigations/matches/')
    ? `Investigations  /  ${caseTitle}Assess match`
    // NTF-40: the Close case page of one investigation.
    : pathname.startsWith('/investigations/') ? `Investigations  /  ${caseTitle}Close case`
    : pathname.startsWith('/support/tickets/') ? 'Support  /  Ticket'
    : pageTitles[pathname] ?? (pathname.startsWith('/notices/') ? 'Notice' : 'Page not found')
  return (
    <div className="app-shell">
      <Sidebar user={user} onSignOut={onSignOut} />
      <div className="main-column">
        <header className="top-bar"><span className="top-bar-title">{title}</span><StatusIndicator /></header>
        <main className="page-content"><Outlet context={{ setMatchCaseNumber }} /></main>
      </div>
    </div>
  )
}
