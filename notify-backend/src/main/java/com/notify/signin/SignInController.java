package com.notify.signin;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-57: {@code POST /api/auth/sign-in} with {@code {"email", "password"}} returns the Auth0 access
 * token, so users sign in on Notify's own page. Errors are short, non-technical messages that never
 * say whether the email or the password was wrong, and never include Auth0 error codes.
 */
@RestController
@RequestMapping("/api/auth")
class SignInController {

    private final Auth0SignInGateway gateway;

    SignInController(Auth0SignInGateway gateway) {
        this.gateway = gateway;
    }

    @PostMapping("/sign-in")
    ResponseEntity<SignInResponse> signIn(@Valid @RequestBody SignInRequest request) {
        SignInResponse token = gateway.signIn(request.email().trim(), request.password());
        // The token must not be kept by the browser or a proxy cache.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(token);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ProblemDetail missingDetails() {
        return problem(HttpStatus.BAD_REQUEST, "Enter your email and password.");
    }

    @ExceptionHandler(SignInException.class)
    ProblemDetail failed(SignInException exception) {
        return switch (exception.reason()) {
            case WRONG_CREDENTIALS -> problem(HttpStatus.UNAUTHORIZED, "The email or password is incorrect.");
            case BLOCKED -> problem(HttpStatus.FORBIDDEN, "This account is blocked. Contact your manager to restore access.");
            case TOO_MANY_ATTEMPTS -> problem(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many sign-in attempts. Please wait a few minutes and try again.");
            case UNAVAILABLE -> problem(HttpStatus.SERVICE_UNAVAILABLE,
                    "Sign-in is unavailable right now. Please try again in a few minutes.");
        };
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle("Sign-in failed");
        return problem;
    }
}
