package com.linyi.pighealth.system.vo;

import static com.linyi.pighealth.system.security.Access.*;
import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.*;
import java.util.*;

/** Typed response models; never expose persistence entities directly. */
public final class GovernanceResponses {
    private GovernanceResponses() {}

    public record Issue(UUID id, String challenge) {}
}
