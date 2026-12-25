package com.linyi.pighealth.system.dto;

import com.linyi.pighealth.system.service.GovernanceService.*;
import java.util.UUID;

/** Typed API request models. */
public final class GovernanceControllerRequests {
    private GovernanceControllerRequests() {}

    public record Input(String login, String targetIdentity, String reason, String invitationToken) {}

    public record Admin(UUID targetAccountId, String reason) {}
}
