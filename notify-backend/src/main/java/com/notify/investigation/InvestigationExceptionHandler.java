package com.notify.investigation;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Short messages for investigation actions; validation errors leave the case unchanged. */
@RestControllerAdvice(assignableTypes = InvestigationController.class)
class InvestigationExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalid(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        var problem = problem(HttpStatus.BAD_REQUEST, "Some details are missing or invalid.");
        problem.setProperty("fieldErrors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable() {
        return problem(HttpStatus.BAD_REQUEST, "Choose an outcome and write a closing note.");
    }

    @ExceptionHandler({InvestigationService.InvestigationNotFoundException.class,
            MethodArgumentTypeMismatchException.class})
    ProblemDetail notFound() {
        return problem(HttpStatus.NOT_FOUND, "This investigation does not exist.");
    }

    @ExceptionHandler(InvestigationService.OutcomeNotSupportedException.class)
    ProblemDetail outcomeNotSupported() {
        // NTF-41 (US-03.4) adds closing as client alive.
        return problem(HttpStatus.BAD_REQUEST, "Only closing as death confirmed is available for now.");
    }

    // US-03.3 Scenario 2: the investigation stays open and the message asks for evidence first.
    @ExceptionHandler(ReviewRecord.EvidenceRequiredException.class)
    ProblemDetail evidenceRequired() {
        var problem = problem(HttpStatus.CONFLICT,
                "Add evidence to this investigation before closing it as death confirmed.");
        problem.setProperty("code", "EVIDENCE_REQUIRED");
        return problem;
    }

    @ExceptionHandler(ReviewRecord.MatchDismissedException.class)
    ProblemDetail matchDismissed() {
        var problem = problem(HttpStatus.CONFLICT,
                "This match was dismissed as a different person, so the death cannot be confirmed.");
        problem.setProperty("code", "MATCH_DISMISSED");
        return problem;
    }

    // UC-10 exception 1.1: the case was already resolved.
    @ExceptionHandler(ReviewRecord.AlreadyClosedException.class)
    ProblemDetail alreadyClosed() {
        var problem = problem(HttpStatus.CONFLICT, "This investigation is already closed.");
        problem.setProperty("code", "ALREADY_CLOSED");
        return problem;
    }

    @ExceptionHandler(InvestigationEvidenceService.CaseClosedException.class)
    ProblemDetail evidenceClosed() {
        var problem = problem(HttpStatus.CONFLICT,
                "This case is closed. Evidence and notes can no longer be added.");
        problem.setProperty("code", "CASE_CLOSED");
        return problem;
    }

    @ExceptionHandler(InvestigationEvidenceService.InvalidEvidenceException.class)
    ProblemDetail invalidEvidence(InvestigationEvidenceService.InvalidEvidenceException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ProblemDetail changedMeanwhile() {
        var problem = problem(HttpStatus.CONFLICT,
                "Someone else changed this investigation. Reload it and try again.");
        problem.setProperty("code", "CHANGED");
        return problem;
    }

    // UC-10 exception 3.2: saving fails; the form keeps what was entered.
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail unavailable() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE,
                "The investigation could not be saved. Please try again later.");
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle("Investigation not closed");
        return problem;
    }
}
