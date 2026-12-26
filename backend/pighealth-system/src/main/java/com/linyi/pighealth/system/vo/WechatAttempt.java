package com.linyi.pighealth.system.vo;

import java.util.UUID;
public record WechatAttempt(UUID binding, UUID notification, String envelope) {
    @Override public String toString() { return "WechatAttempt[redacted]"; }
}
