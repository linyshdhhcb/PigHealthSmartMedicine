package com.linyi.pighealth.system.exception;

import com.linyi.pighealth.system.service.FailureAudit;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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
