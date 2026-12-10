package com.chubb.policy.api;

import com.chubb.policy.application.PolicyNotFoundException;
import com.chubb.policy.claims.api.MissingIdentityException;
import com.chubb.policy.claims.application.BusinessRuleException;
import com.chubb.policy.claims.application.ClaimConcurrencyException;
import com.chubb.policy.claims.application.ClaimNotFoundException;
import com.chubb.policy.claims.application.PolicyNotEligibleException;
import com.chubb.policy.claims.workflow.StageAccessDeniedException;
import com.chubb.policy.claims.workflow.WorkflowViolationException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Maps domain exceptions to RFC 7807 problem responses. Every body carries a stable {@code code}
 * the UI can switch on, plus a human-readable {@code detail}.
 *
 * <pre>
 * 400 VALIDATION_FAILED          malformed request / bean validation
 * 401 IDENTITY_REQUIRED          missing or invalid X-User-* headers
 * 403 STAGE_ACCESS_DENIED        role does not own the stage, authority limit, four-eyes
 * 404 *_NOT_FOUND
 * 409 workflow code / STALE_VERSION   illegal transition for current status, or concurrent edit
 * 422 POLICY_NOT_ELIGIBLE / business rule code
 * </pre>
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler({PolicyNotFoundException.class, ClaimNotFoundException.class})
    ProblemDetail notFound(RuntimeException ex) {
        return problem(HttpStatus.NOT_FOUND, ex instanceof ClaimNotFoundException ? "CLAIM_NOT_FOUND" : "POLICY_NOT_FOUND",
                ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException ex) {
        Map<String, String> fields = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(f -> f.getField(), f -> String.valueOf(f.getDefaultMessage()), (a, b) -> a));
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed");
        pd.setProperty("fieldErrors", fields);
        return pd;
    }

    @ExceptionHandler({IllegalArgumentException.class, ConstraintViolationException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail badRequest(Exception ex) {
        String detail = ex instanceof HttpMessageNotReadableException
                ? "Malformed JSON or invalid enum/date value" : ex.getMessage();
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", detail);
    }

    @ExceptionHandler(MissingIdentityException.class)
    ProblemDetail unauthenticated(MissingIdentityException ex) {
        return problem(HttpStatus.UNAUTHORIZED, "IDENTITY_REQUIRED", ex.getMessage());
    }

    @ExceptionHandler(StageAccessDeniedException.class)
    ProblemDetail forbidden(StageAccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "STAGE_ACCESS_DENIED", ex.getMessage());
    }

    @ExceptionHandler(WorkflowViolationException.class)
    ProblemDetail workflow(WorkflowViolationException ex) {
        return problem(HttpStatus.CONFLICT, ex.code(), ex.getMessage());
    }

    @ExceptionHandler({ClaimConcurrencyException.class, ObjectOptimisticLockingFailureException.class})
    ProblemDetail stale(RuntimeException ex) {
        String detail = ex instanceof ClaimConcurrencyException ? ex.getMessage()
                : "The claim was modified concurrently. Reload and retry.";
        return problem(HttpStatus.CONFLICT, "STALE_VERSION", detail);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataConflict(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, "DATA_CONFLICT",
                "The change conflicts with existing data (for example another open claim for the same policy and loss date)");
    }

    @ExceptionHandler(PolicyNotEligibleException.class)
    ProblemDetail notEligible(PolicyNotEligibleException ex) {
        ProblemDetail pd = problem(HttpStatus.UNPROCESSABLE_ENTITY, "POLICY_NOT_ELIGIBLE",
                "The policy is not eligible for this claim");
        pd.setProperty("violations", ex.violations());
        return pd;
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail businessRule(BusinessRuleException ex) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail internal(Exception ex) {
        log.error("Unhandled exception", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(status.getReasonPhrase());
        pd.setProperty("code", code);
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }
}
