package com.linyi.pighealth.system.exception;


import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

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

        public ExpiredUpload(java.util.UUID file) {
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
