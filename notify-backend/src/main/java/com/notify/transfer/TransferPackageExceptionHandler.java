package com.notify.transfer;

import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Short messages for the Prepare transfer button and the Transfers page (NTF-38), and for Approve and
 * Reject (NTF-33). Nothing is saved with any of them.
 */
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

    // Also when two requests for the same case meet the unique index (prepare() turns that into this one).
    @ExceptionHandler(TransferPackageService.AlreadyPreparedException.class)
    ProblemDetail alreadyPrepared() {
        var problem = problem(HttpStatus.CONFLICT, "A transfer package was already prepared for this case.");
        problem.setProperty("code", "ALREADY_PREPARED");
        return problem;
    }

    // NTF-33: another manager decided first, or the button was clicked twice.
    @ExceptionHandler(TransferPackage.AlreadyDecidedException.class)
    ProblemDetail alreadyDecided(TransferPackage.AlreadyDecidedException exception) {
        var problem = problem(HttpStatus.CONFLICT, exception.status() == TransferPackage.Status.APPROVED
                ? "This transfer was already approved." : "This transfer was already rejected.");
        problem.setProperty("code", "ALREADY_DECIDED");
        problem.setProperty("status", exception.status());
        return problem;
    }

    // NTF-33: a manager who prepared the package cannot approve it; another manager reviews it.
    @ExceptionHandler(TransferPackageService.OwnTransferException.class)
    ProblemDetail ownTransfer() {
        var problem = problem(HttpStatus.CONFLICT, "Another manager must review this transfer.");
        problem.setProperty("code", "OWN_TRANSFER");
        return problem;
    }

    // NTF-33 Scenario 2: a rejection needs a reason.
    @ExceptionHandler(TransferPackageService.InvalidReasonException.class)
    ProblemDetail invalidReason(TransferPackageService.InvalidReasonException exception) {
        var problem = problem(HttpStatus.BAD_REQUEST, exception.getMessage());
        problem.setProperty("fieldErrors", Map.of("reason", exception.getMessage()));
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable() {
        return problem(HttpStatus.BAD_REQUEST, "The request could not be read.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail unavailable() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE,
                "The transfer could not be saved. Please try again later.");
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle("Transfer not changed");
        return problem;
    }
}
