package com.linyi.pighealth.system.dto;

public final class ProfileRequests {
    private ProfileRequests() {}
    public record Edit(String displayName, String realName, String phone, String bio, String email) {
        @Override public String toString() { return "Edit[redacted]"; }
    }
    public record EmailRequest(String email) {
        @Override public String toString() { return "EmailRequest[redacted]"; }
    }
    public record EmailVerification(String email, String code) {
        @Override public String toString() { return "EmailVerification[redacted]"; }
    }
}
