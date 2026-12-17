package com.notify.transfer;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Short messages for the Prepare transfer button and the Transfers page. Nothing is saved with any of them. */
@RestControllerAdvice(assignableTypes = TransferPackageController.class)
class TransferPackageExceptionHandler {

    @ExceptionHandler(TransferPackageService.CaseNotFoundException.class)
    ProblemDetail caseNotFound() {
        return problem(HttpStatus.NOT_FOUND, "This investigation does not exist.");
    }

    @ExceptionHandler({TransferPackageService.TransferNotFoundException.class,
            MethodArgumentTypeMismatchException.class})
    ProblemDetail notFound() {
        return problem(HttpStatus.NOT_FOUND, "This transfer does not exist.");
    }

    // US-04.1 Scenario 2: no package, and the message says the death must be confirmed first.
    @ExceptionHandler(TransferPackageService.DeathNotConfirmedException.class)
    ProblemDetail deathNotConfirmed() {
        var problem = problem(HttpStatus.CONFLICT,
                "The death must be confirmed before a transfer can be prepared. "
                        + "Close the investigation as death confirmed first.");
        problem.setProperty("code", "DEATH_NOT_CONFIRMED");
        return problem;
    }

    // Also when two requests for the same case meet the unique constraint.
    @ExceptionHandler({TransferPackageService.AlreadyPreparedException.class,
            DataIntegrityViolationException.class})
    ProblemDetail alreadyPrepared() {
        var problem = problem(HttpStatus.CONFLICT, "A transfer package was already prepared for this case.");
        problem.setProperty("code", "ALREADY_PREPARED");
        return problem;
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail unavailable() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE,
                "The transfer could not be prepared. Please try again later.");
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle("Transfer not prepared");
        return problem;
    }
}
