import { useCallback, useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import bellIcon from './assets/icons/bell.svg'
import searchIcon from './assets/icons/search.svg'
import type { ClientAuth } from './App'
import { supportFetch } from './supportApi'
import './SupportTickets.css'

/** NTF-43: how many of the client's tickets have a reply (or closing) they have not seen. */
function useUnreadSupportTickets(isClient: boolean, clientAuth?: ClientAuth) {
  const { pathname } = useLocation()
  const [unread, setUnread] = useState(0)
  const [refreshes, setRefreshes] = useState(0)
  const getAccessToken = clientAuth?.getAccessToken
  useEffect(() => {
    if (!isClient) return
    let active = true
    supportFetch('/api/clients/me/support-tickets', getAccessToken)
      .then(async (response) => {
        const body: unknown = response.ok ? await response.json() : null
        const count = typeof body === 'object' && body !== null ? (body as Record<string, unknown>).unreadCount : null
        if (active && typeof count === 'number') setUnread(count)
      })
      .catch(() => { /* The badge is a convenience; the tickets page shows any error. */ })
    return () => { active = false }
  }, [isClient, getAccessToken, pathname, refreshes])
  const refresh = useCallback(() => setRefreshes((value) => value + 1), [])
  return { unread: isClient ? unread : 0, refresh }
}

export default function PublicShell({ isClient, clientAuth }: { isClient: boolean; clientAuth?: ClientAuth }) {
  const support = useUnreadSupportTickets(isClient, clientAuth)
  return (
    <div className="public-shell">
      <header className="public-header">
        <div className="public-header-inner">
          <NavLink to="/" className="public-brand" aria-label="Notify home">
            <span className="brand-mark"><img src={bellIcon} alt="" /></span>
            <span>Notify</span>
          </NavLink>
          <div className="public-header-actions">
            <NavLink to="/search" className="public-search" aria-label="Search notices"><img src={searchIcon} alt="" /></NavLink>
            <span className="public-language" aria-label="Language: English"><strong>EN</strong><span> / </span>FR</span>
            {clientAuth && !isClient && (
              <>
                {/* /register is its own page (outside the router), so use a plain link. */}
                <a href="/register" className="public-account-link">Create account</a>
                <NavLink to="/sign-in" className="public-account-link">Client sign in</NavLink>
              </>
            )}
            {clientAuth && isClient && (
              <button type="button" className="public-account-link" onClick={() => clientAuth.signOut()}>Sign out</button>
            )}
            {!isClient && <NavLink to="/sign-in" className="public-sign-in">Staff sign in</NavLink>}
          </div>
        </div>
        <nav className="public-nav" aria-label="Public navigation">
          <div className="public-nav-inner">
            <NavLink to="/" end>Find a notice</NavLink>
            <NavLink to="/browse">Browse notices</NavLink>
            <NavLink to="/newspapers">Newspapers</NavLink>
            <NavLink to="/how-it-works">How it works</NavLink>
            <NavLink to="/help">Help</NavLink>
            {isClient && <NavLink to="/support/new">Submit a support ticket</NavLink>}
            {isClient && (
              <NavLink to="/support/tickets" aria-label={support.unread > 0
                ? `My support tickets, ${support.unread} with a new reply` : 'My support tickets'}>
                My support tickets
                {support.unread > 0 && <span className="ticket-badge" aria-hidden="true">{support.unread}</span>}
              </NavLink>
            )}
          </div>
        </nav>
      </header>

      <div className="public-banner">
        <div className="public-banner-inner">
          <p>Public notices from Quebec newspapers, updated every day</p>
          <NavLink to="/how-it-works">How notices are collected →</NavLink>
        </div>
      </div>

      <main className="public-content"><Outlet context={{ refreshSupportBadge: support.refresh }} /></main>

      <footer className="public-footer">
        <div className="public-footer-inner">
          <div className="public-footer-main">
            <div className="public-footer-brand">
              <div className="public-brand"><span className="brand-mark"><img src={bellIcon} alt="" /></span><span>Notify</span></div>
              <p>A free way to find public obituary notices published in Quebec.</p>
            </div>
            <div className="public-footer-links"><h2>Find notices</h2><NavLink to="/">Find a notice</NavLink><NavLink to="/browse">Browse notices</NavLink><NavLink to="/newspapers">Newspapers</NavLink></div>
            <div className="public-footer-links"><h2>Help</h2><NavLink to="/help">Help</NavLink><NavLink to="/how-it-works">How it works</NavLink></div>
            <div className="public-footer-links"><h2>About</h2><NavLink to="/how-it-works">About Notify</NavLink></div>
          </div>
          <div className="public-footer-bottom">
            <span>© 2026 Notify. Notices are published by their original sources.</span>
            <span>English · Français</span>
          </div>
        </div>
      </footer>
    </div>
  )
}
