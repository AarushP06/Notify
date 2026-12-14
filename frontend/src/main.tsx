import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import { readAuth0Config } from './auth0Config'
import RegisterPage, { RegisterPageWithSignIn } from './RegisterPage'
import SessionApp from './SessionApp'
import './index.css'

// NTF-57: sign-in happens on Notify's own page through the backend, so the browser never loads Auth0.
// The Auth0 settings only say whether real sign-in is configured (otherwise: local development).
const signInConfigured = readAuth0Config() !== null
const isRegisterPage = window.location.pathname === '/register'

let page = signInConfigured ? <SessionApp /> : <App />
if (isRegisterPage) page = signInConfigured ? <RegisterPageWithSignIn /> : <RegisterPage />

createRoot(document.getElementById('root')!).render(<StrictMode>{page}</StrictMode>)
