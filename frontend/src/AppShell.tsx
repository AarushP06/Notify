import { NavLink, Outlet, useLocation } from 'react-router'
import type { User } from './auth'
import StatusIndicator from './StatusIndicator'
import bellIcon from './assets/icons/bell.svg'
import homeEmployeeIcon from './assets/icons/home-employee.svg'
import homeManagerIcon from './assets/icons/home-manager.svg'
import investigationsIcon from './assets/icons/investigations.svg'
import reportsIcon from './assets/icons/reports.svg'
import accountsIcon from './assets/icons/accounts.svg'
import transfersIcon from './assets/icons/transfers.svg'
import statisticsIcon from './assets/icons/statistics.svg'
import supportIcon from './assets/icons/support.svg'
import signOutIcon from './assets/icons/sign-out.svg'

const pageTitles: Record<string, string> = {
  '/': 'Home',
  '/investigations': 'Investigations',
  '/reports': 'Reports',
  '/statistics': 'Statistics',
  '/accounts': 'Accounts',
  '/transfers': 'Transfers',
  '/transfers/destination': 'Transfers  /  Destination',
  '/support': 'Support',
  '/access-denied': 'Access denied',
}

function NavigationItem({ label, to, icon }: { label: string; to: string; icon: string }) {
  return (
    <NavLink to={to} end={to === '/'} className={({ isActive }) => 'nav-link' + (isActive ? ' active' : '')}>
      <img src={icon} alt="" />
      <span>{label}</span>
    </NavLink>
  )
}

function Sidebar({ user }: { user: User }) {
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
          <NavigationItem label="Home" to="/" icon={user.role === 'MANAGER' ? homeManagerIcon : homeEmployeeIcon} />
          <NavigationItem label="Investigations" to="/investigations" icon={investigationsIcon} />
          <NavigationItem label="Reports" to="/reports" icon={reportsIcon} />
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
          <span className="sign-out-tooltip" title="Sign-out comes with sign-in (NTF-21)">
            <button className="sign-out-button" type="button" disabled aria-label="Sign out, unavailable until NTF-21">
              <img src={signOutIcon} alt="" />
            </button>
          </span>
        </div>
      </div>
    </aside>
  )
}

export default function AppShell({ user }: { user: User }) {
  const { pathname } = useLocation()
  const title = pageTitles[pathname] ?? 'Page not found'
  return (
    <div className="app-shell">
      <Sidebar user={user} />
      <div className="main-column">
        <header className="top-bar"><span className="top-bar-title">{title}</span><StatusIndicator /></header>
        <main className="page-content"><Outlet /></main>
      </div>
    </div>
  )
}
