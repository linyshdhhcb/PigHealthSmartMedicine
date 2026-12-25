package com.linyi.pighealth.system.dto;

public final class ProfileRequests {
    private ProfileRequests() {}
    public record Edit(String displayName, String realName, String phone, String bio, String email) {}
    public record EmailRequest(String email) {}
    public record EmailVerification(String email, String code) {}
}
