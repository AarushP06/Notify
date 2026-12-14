package com.notify.signin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** NTF-57: the credentials typed on Notify's sign-in page. */
public record SignInRequest(
        @NotBlank @Size(max = 254) String email,
        @NotBlank @Size(max = 128) String password) {

    /** Never print the password, for example if this request ends up in a log line. */
    @Override
    public String toString() {
        return "SignInRequest[email=" + email + ", password=****]";
    }
}
