package com.linyi.pighealth.system.dto;

import java.util.*;

/** Typed API request models. */
public final class IdentityRequests {
    private IdentityRequests() {}

    public record Login(String login, String password, String deviceKey) {}

    public record Reset(String challenge, String newPassword) {}

    public record Context(UUID spaceId, long contextVersion) {}

    public record WechatConsent(String code, String templateId) {
        @Override public String toString() { return "WechatConsent[redacted]"; }
    }
    public record WechatLogin(String code, boolean bind, String login, String password) {}
}
