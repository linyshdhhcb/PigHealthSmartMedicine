package com.linyi.pighealth.system;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

public class ApiError extends RuntimeException {
    final int status;
    final String code;

    public ApiError(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public static final class ExpiredUpload extends ApiError {
        private final java.util.UUID file;

        ExpiredUpload(java.util.UUID file) {
            super(410, "UPLOAD_EXPIRED");
            this.file = file;
        }

        java.util.UUID file() {
            return file;
        }
    }

    public static final class ClaimConflict extends ApiError {
        private final String vet;

        public ClaimConflict(String vet) {
            super(412, "TRIAGE_CLAIMED");
            this.vet = vet;
        }

        String vet() {
            return vet;
        }
    }

    public static void require(boolean ok, int status, String code) {
        if (!ok) throw new ApiError(status, code);
    }

    public static String field(String input, int max) {
        require(
                input != null && !input.isBlank() && input.length() <= max,
                422,
                "DOMAIN_VALIDATION");
        return input.strip();
    }

    public static String code(String input) {
        String value = field(input, 32).toUpperCase(java.util.Locale.ROOT);
        require(value.matches("[A-Z0-9_-]{1,32}"), 422, "INVALID_CODE");
        return value;
    }
}

@RestControllerAdvice
class ApiErrors {
    private final FailureAudit audit;

    ApiErrors(FailureAudit audit) {
        this.audit = audit;
    }

    @ExceptionHandler({
        ApiError.class,
        DataIntegrityViolationException.class,
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<ProblemDetail> problem(Exception e, HttpServletRequest request) {
        ApiError error =
                e instanceof ApiError a
                        ? a
                        : e instanceof DataIntegrityViolationException
                                ? new ApiError(409, "DATA_CONFLICT")
                                : new ApiError(400, "INVALID_REQUEST");
        audit.record(request, error.status, error.code);
        var body = ProblemDetail.forStatus(error.status);
        body.setProperty("code", error.code);
        if (error instanceof ApiError.ClaimConflict conflict)
            body.setProperty("vet", conflict.vet());
        if (error instanceof ApiError.ExpiredUpload expired)
            body.setProperty("expiredFileId", expired.file());
        body.setProperty("requestId", request.getAttribute("requestId"));
        return ResponseEntity.status(error.status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }
}
