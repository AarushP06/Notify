package com.notify.signin;

import java.time.Duration;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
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
 *
 * <p>Attempts are limited per IP address and per email ({@link SignInAttemptLimiter}) before they reach
 * Auth0, so this public endpoint cannot be used to lock people out.
 */
@RestController
@RequestMapping("/api/auth")
class SignInController {

    private static final String TOO_MANY_ATTEMPTS = "Too many sign-in attempts. Please wait a few minutes and try again.";

    private final Auth0SignInGateway gateway;
    private final SignInAttemptLimiter limiter;

    SignInController(Auth0SignInGateway gateway, SignInAttemptLimiter limiter) {
        this.gateway = gateway;
        this.limiter = limiter;
    }

    @PostMapping("/sign-in")
    ResponseEntity<?> signIn(@Valid @RequestBody SignInRequest request, HttpServletRequest http) {
        String email = request.email().trim();
        // Behind Caddy (Compose), Spring's forwarded-header handling makes this the person's real IP.
        String clientIp = http.getRemoteAddr();

        Optional<Duration> wait = limiter.tryAttempt(clientIp, email);
        if (wait.isPresent()) {
            long seconds = Math.max(1, wait.get().toSeconds());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                    .body(problem(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_ATTEMPTS));
        }

        SignInResponse token;
        try {
            token = gateway.signIn(email, request.password(), clientIp);
        } catch (SignInException exception) {
            if (exception.reason() == SignInException.Reason.WRONG_CREDENTIALS) limiter.recordFailure(email);
            throw exception;
        }
        limiter.recordSuccess(email);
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
            case DENIED -> problem(HttpStatus.FORBIDDEN,
                    "This account can't sign in to Notify right now. Contact your manager.");
            case MFA_REQUIRED -> problem(HttpStatus.FORBIDDEN,
                    "This account needs an extra sign-in step that Notify doesn't support yet. Contact your manager.");
            case TOO_MANY_ATTEMPTS -> problem(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_ATTEMPTS);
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
