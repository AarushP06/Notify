package com.notify.signin;

/** NTF-57: the Auth0 access token for the signed-in user, and how many seconds it is valid. */
public record SignInResponse(String accessToken, Long expiresIn) {
}
