[← Back to README](../README.md)

# Authentication

## Client registration with Auth0 (NTF-4)

A visitor opens **Create account** (`/register`), a page built like the Figma
"Start / Login – client" screen, and enters first name, last name, email, password
and an optional phone number. `POST /api/clients/register` (public) validates the
details, creates the login in Auth0 through the database connection's sign-up
endpoint (`/dbconnections/signup`, no secret needed), then saves the client account
in PostgreSQL linked to the Auth0 user ID (`auth0|...`). The visitor then signs in
on Notify's sign-in page with the email filled in (NTF-57). Signing in loads the account from
`GET /api/clients/me` (404 means signed in but not a registered client).

Missing or invalid details return HTTP 400 with a `fieldErrors` object, which the
page shows under each field; no account is created. A password Auth0 rejects or an
email already in use is shown the same way. If Auth0 cannot be reached the API
returns 503.

Roles: an Auth0 token is a **CLIENT** unless its `https://notify.local/roles` claim
(set `AUTH0_ROLES_CLAIM` to change it) lists `EMPLOYEE` or `MANAGER`. The Auth0 Action
in `auth0/actions/add-notify-roles.js` (NTF-21) puts staff roles in that claim. A claim with no known role (a typo
like `MANGER`) gives no access at all (403). A user with several roles is shown with the
highest one (MANAGER, then EMPLOYEE, then CLIENT).

If the database fails right after Auth0 created the login, the app logs
`Orphaned Auth0 user auth0|...`. Delete that user in Auth0 (User Management > Users) so
the person can register again.

Without Auth0 settings the app still starts: the page says registration is not
configured and signed-in API calls fail. To enable it, create in an Auth0 **dev** tenant:

1. An **API** with identifier e.g. `https://api.notify.local` (the audience).
   In its Settings, turn on **Allow Offline Access** (refresh tokens keep users
   signed in across page reloads).
2. A **Single Page Application**. Under Authentication > Database, the
   `Username-Password-Authentication` connection must have sign-ups enabled and be
   enabled for this application. In its URLs tab add `https://localhost:8443` and
   `http://localhost:5173` (one per entry) to Allowed Callback URLs, Allowed
   Logout URLs and Allowed Web Origins.
   The callback URL is exactly `window.location.origin` (no extra callback path).
   Logout returns to the origin for clients and to `<origin>/sign-in` for staff
   (NTF-16), so also add `http://localhost:8080/sign-in` and
   `http://localhost:5173/sign-in` to Allowed Logout URLs. For deployment add the
   actual canonical HTTPS origin to all three lists, plus `<origin>/sign-in` to
   Allowed Logout URLs. Remove the old `http://localhost:8080` entries when the team
   no longer uses them. Dashboard changes require the Auth0 ticket owner; no external
   settings are changed by NTF-7.
3. In the application's **API Access** tab, edit the API and click **Grant Access**
   for user-delegated access. Without it Auth0 answers
   `Client ... is not authorized to access resource server`.

The team's dev tenant is `notify-team1-dev.ca.auth0.com` (Canada region).
Ask Adam for access; on localhost Auth0 shows a one-time "Authorize App" consent screen.

Then set in `.env` and rebuild (`docker compose up --build -d`):

| Variable | Use |
| --- | --- |
| `AUTH0_DOMAIN` | Tenant host only, e.g. `notify-dev.ca.auth0.com` |
| `AUTH0_CLIENT_ID` | SPA client ID (public value compiled into the frontend) |
| `AUTH0_AUDIENCE` | API identifier |

For the Vite dev server, put `VITE_AUTH0_DOMAIN`, `VITE_AUTH0_CLIENT_ID` and
`VITE_AUTH0_AUDIENCE` in `frontend/.env.local`. For an IntelliJ backend, set
`AUTH0_ISSUER_URI=https://<AUTH0_DOMAIN>/` (trailing slash), `AUTH0_AUDIENCE`,
`AUTH0_DOMAIN` and `AUTH0_CLIENT_ID` (used to create Auth0 logins).
Until Auth0 is configured, requests carrying a token fail with HTTP 500 because
the placeholder issuer cannot be reached; requests without a token get 401.

## Sign-in and sign-out (NTF-21, NTF-16, NTF-57)

**Sign in** (`/sign-in`, the Figma "Start / Sign in" frame, opened from **Staff sign in**
or **Client sign in**): the person types their email and password on Notify's own page.
NTF-57 removed the redirect to Auth0 Universal Login, so the browser never shows an Auth0
page. The page sends the credentials to `POST /api/auth/sign-in` (public), and the backend
asks Auth0 for a token with the password-realm grant
(`http://auth0.com/oauth/grant-type/password-realm`, realm
`Username-Password-Authentication`). Auth0 still checks the password, runs the post-login
Action and returns the same access token with the same roles claim as before. The browser
keeps that access token in `localStorage` until it expires, and sends it as
`Authorization: Bearer` like before; `GET /api/me` returns the name and role. Employees
and managers land on their Home page, clients on the public obituaries. When the token
expires, the app returns to `/sign-in`.

If the sign-in fails, the person stays on the sign-in page with a short message and the
password field is cleared: "The email or password is incorrect." (never which one), a
blocked account, too many attempts, or sign-in unavailable. Auth0's error codes are
never shown.

**Auth0 setup for NTF-57:** in the SPA application (`AUTH0_CLIENT_ID`), open Settings >
Advanced Settings > Grant Types and turn on **Password**, then save. Without it the API
answers 503 and logs `error unauthorized_client`. The backend needs `AUTH0_DOMAIN`,
`AUTH0_CLIENT_ID` and `AUTH0_AUDIENCE` (Compose already passes them).

If the token Auth0 returns is refused by Notify (`/api/me` answers 401, for example a wrong
`AUTH0_AUDIENCE`), the sign-in page says so instead of waiting. An account refused by a
post-login Action (`api.access.deny`, e.g. a suspended account) or one that needs
multi-factor authentication gets its own message, not "unavailable".

**Security trade-offs of embedded sign-in:** the password now passes through Notify's
backend for one request, so it must only be sent over HTTPS (Caddy in Compose). It is
never stored, logged, or included in error messages (`SignInRequest.toString()` hides it,
and only Auth0's error code is logged). Auth0 also recommends the hosted login page over
the password grant; NTF-57 chose a seamless page instead.

**Lock-out protection.** So that nobody can use `/api/auth/sign-in` to lock people out, Notify
limits wrong passwords **before** calling Auth0 (`SignInAttemptLimiter`, settings
`notify.sign-in.limit.*`). Each attempt is counted as soon as it starts and given back if it
was not a wrong password, so requests sent at the same time cannot get past a limit while
Auth0 is answering. Per 15 minutes:

- at most **5 wrong passwords per email and IP address**. An attacker only pauses their own
  attempts for that email; the real person, from another address, can still sign in;
- at most **20 wrong passwords per IP address**, whatever the email, so one machine cannot spray
  passwords. Successful sign-ins do not count, so an office behind one public IP is not affected;
- **only without the confidential application below:** at most **5 wrong passwords per email**
  from all addresses together. Auth0 then sees every attempt as coming from the Notify server, and
  would block the account everywhere after 10. The cost is that anyone can pause sign-in for an
  email in Notify for 15 minutes, which is why deployments should use the confidential application.

Refused attempts get HTTP 429 with `Retry-After`. Counts are in memory and reset on restart.

Note that while the **Password** grant is on for the public SPA application, anyone can also call
Auth0's token endpoint directly with its public client ID, without going through Notify's limits.
Once the confidential application below is set up, turn the Password grant off on the SPA
application so only Notify's backend (which holds the secret) can use it.

**Real client IP (recommended for deployment):** create a **Regular Web Application** in Auth0
(confidential, Token Endpoint Auth Method "Client Secret (Post)"), enable the **Password**
grant and the `Username-Password-Authentication` connection for it, and turn on **Trust Token
Endpoint IP Header** in its Advanced Settings > OAuth. Put its client ID and secret in `.env`
as `AUTH0_SIGNIN_CLIENT_ID` and `AUTH0_SIGNIN_CLIENT_SECRET`. The backend then signs in with
that application and sends each person's IP address in the `auth0-forwarded-for` header, so
Auth0's own protection works per person again. Without these two values the SPA client is
used and only Notify's limits apply.

Staff roles come from the Auth0 user's `app_metadata.roles`, which Manage User Accounts
(NTF-3) sets, with Auth0 RBAC as a fallback (roles `EMPLOYEE` and `MANAGER` under User
Management > Roles, assigned to staff users). Deploy the post-login Action in
`auth0/actions/add-notify-roles.js` (instructions in the file). Without it every Auth0
user is a CLIENT.

**Sign out** (the icon at the end of the staff sidebar's user panel; **Sign out** in the
public header for clients) deletes the stored access token and reloads Notify: staff go
to `/sign-in` and clients to `/`, never to an Auth0 page. The password grant opens no
Auth0 browser session, so there is nothing to end on Auth0's side. Afterwards
protected pages show the public site (no token, `/api/me` answers 401), the API rejects
calls without a valid token (401/403), and pages restored by the Back button are
reloaded so they check the session again.

## Authentication cookies and HTTPS trust boundary

Sign-in (NTF-57) returns an Auth0 access token that the frontend keeps in
`localStorage` and sends as a JWT bearer header to a **stateless API**.
There is currently **no application-managed authentication session cookie**. Auth0's own cookies are on the
tenant domain and are controlled by Auth0, not by the servlet configuration.
NTF-7 must not create a dummy login cookie to claim Scenario 2 passes.

Servlet session defaults are `Secure`, `HttpOnly`, `SameSite=Lax`, `Path=/`, with
no Domain attribute and the existing 30-minute timeout. Lax supports top-level
OAuth GET callbacks; a future cross-site POST callback needs a separate review.
A test-only endpoint verifies actual embedded Tomcat Set-Cookie serialization,
without adding a production login or altering CSRF. Real signed-in cookie
verification remains **BLOCKED** on agreement with NTF-21/NTF-4 about whether an
application session is required. Existing API CSRF and role policies are preserved.

After a cookie-based authenticated flow exists, sign in with an authorized
synthetic account over HTTPS. In browser DevTools > Application/Storage > Cookies,
inspect the application cookie name (normally `JSESSIONID`) and confirm Secure,
HttpOnly and SameSite=Lax, then verify logout invalidates it. Do not copy cookie
values into evidence. SDK JavaScript helper cookies are not authentication
sessions and must not be made HttpOnly by this ticket.

Caddy replaces `Host`, strips `Forwarded` and all client `X-Forwarded-*` headers,
then supplies canonical HTTPS host/port/protocol and the connecting client IP.
Spring's forwarded-header handling is enabled **only in Compose**. Its trust
boundary relies on unpublished app ports and trusted Docker networks; do not
publish app port 8080, attach untrusted containers or expose a second proxy path.
There is no IP-based authentication between containers. Existing Spring Security
headers remain, with Referrer-Policy added. HSTS is HTTPS-only, locally `max-age=0`,
without includeSubDomains or preload.
