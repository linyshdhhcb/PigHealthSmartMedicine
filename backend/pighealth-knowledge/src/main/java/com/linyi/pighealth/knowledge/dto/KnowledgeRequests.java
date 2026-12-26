package com.linyi.pighealth.knowledge.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class KnowledgeRequests {
    private KnowledgeRequests() {}

    public record Metadata(String topic, java.time.LocalDate validUntil) {}
    public record Base(String code, String title, String audience) {}

    public record Revision(UUID fileId, String sourceKey, String title) {}
}
