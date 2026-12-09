/**
 * NTF-21: Auth0 post-login Action "Add Notify roles".
 *
 * Copies the user's Auth0 roles (User Management > Roles: EMPLOYEE, MANAGER) into the access token
 * claim the Notify API reads (notify.auth0.roles-claim, default https://notify.local/roles).
 * Users with no role get an empty list and are treated as CLIENT by the API.
 *
 * Deploy: Auth0 Dashboard > Actions > Library > Create Action > "Login / Post Login", paste this
 * file, Deploy, then add it to the Login flow (Actions > Triggers > post-login).
 * This file is the reviewed source; Auth0 does not read it from the repository.
 */
const ROLES_CLAIM = 'https://notify.local/roles'

exports.onExecutePostLogin = async (event, api) => {
  const roles = (event.authorization && event.authorization.roles) || []
  api.accessToken.setCustomClaim(ROLES_CLAIM, roles)
}
