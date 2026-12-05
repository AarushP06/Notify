import { Auth0Provider } from '@auth0/auth0-react'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import Auth0App from './Auth0App'
import { readAuth0Config } from './auth0Config'
import RegisterPage, { RegisterPageWithAuth0 } from './RegisterPage'
import './index.css'

const auth0 = readAuth0Config()
const isRegisterPage = window.location.pathname === '/register'

let page = auth0 ? <Auth0App /> : <App />
if (isRegisterPage) page = auth0 ? <RegisterPageWithAuth0 /> : <RegisterPage />

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {auth0 ? (
      <Auth0Provider
        domain={auth0.domain}
        clientId={auth0.clientId}
        authorizationParams={{ redirect_uri: window.location.origin, audience: auth0.audience }}
        // Keep the login across page reloads. Browsers block the hidden iframe Auth0 would
        // otherwise use, so use rotating refresh tokens (Auth0's recommendation for SPAs).
        useRefreshTokens
        cacheLocation="localstorage"
      >
        {page}
      </Auth0Provider>
    ) : page}
  </StrictMode>,
)
