package com.notify.signin;

/** NTF-57: why a sign-in did not succeed. The message never contains the credentials. */
public class SignInException extends RuntimeException {

    public enum Reason { WRONG_CREDENTIALS, BLOCKED, DENIED, MFA_REQUIRED, TOO_MANY_ATTEMPTS, UNAVAILABLE }

    private final Reason reason;

    public SignInException(Reason reason) {
        super("Sign-in failed: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
