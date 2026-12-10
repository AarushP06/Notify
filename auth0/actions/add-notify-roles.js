/**
 * NTF-21: Auth0 post-login Action "Add Notify roles".
 *
 * Copies the user's Auth0 roles (User Management > Roles: EMPLOYEE, MANAGER) into the access token
 * claim the Notify API reads (notify.auth0.roles-claim, default https://notify.local/roles).
 *
 * The claim is only added when the user has at least one role. The API treats a token WITHOUT the
 * claim as a CLIENT, but a token whose claim lists no known role (including an empty list) gets no
 * role at all (403), so clients must not receive an empty claim.
 *
 * Deploy: Auth0 Dashboard > Actions > Library > Create Action > "Login / Post Login", paste this
 * file, Deploy, then add it to the Login flow (Actions > Triggers > post-login).
 * This file is the reviewed source; Auth0 does not read it from the repository.
 */
const ROLES_CLAIM = 'https://notify.local/roles'

exports.onExecutePostLogin = async (event, api) => {
  const roles = (event.authorization && event.authorization.roles) || []
  if (roles.length > 0) {
    api.accessToken.setCustomClaim(ROLES_CLAIM, roles)
  }
}
