package com.linyi.pighealth.system.dto;

import static com.linyi.pighealth.system.security.Access.*;
import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.*;
import java.util.*;

/** Typed API request models. */
public final class GovernanceRequests {
    private GovernanceRequests() {}

    public record Farm(String code, String name, String timezone, String targetIdentity) {}

    public record Invite(
            String targetIdentity,
            List<Binding> bindings,
            OffsetDateTime validTo,
            boolean vetVerified) {}
}
