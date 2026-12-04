import { NavLink, Outlet } from 'react-router'
import bellIcon from './assets/icons/bell.svg'

export default function PublicShell({ isClient }: { isClient: boolean }) {
  return (
    <div className="public-shell">
      <header className="public-header">
        <NavLink to="/" className="public-brand" aria-label="Notify home">
          <span className="brand-mark"><img src={bellIcon} alt="" /></span>
          <span>Notify</span>
        </NavLink>
        <nav className="public-nav" aria-label="Public navigation">
          <NavLink to="/" end>Obituaries</NavLink>
          <NavLink to="/support">Support</NavLink>
          {isClient ? <>
            <NavLink to="/my-account">My account</NavLink>
            <button type="button" disabled title="Sign-out comes with sign-in (NTF-21)">Sign out</button>
          </> : <>
            <NavLink to="/sign-in">Sign in</NavLink>
            <NavLink to="/register">Register</NavLink>
          </>}
        </nav>
      </header>
      <main className="page-content public-content"><Outlet /></main>
    </div>
  )
}
