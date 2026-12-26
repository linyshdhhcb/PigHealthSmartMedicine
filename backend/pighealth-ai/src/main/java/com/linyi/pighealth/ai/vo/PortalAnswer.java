package com.linyi.pighealth.ai.vo;

import java.util.List;

public record PortalAnswer(String answer, List<Reference> references, Mode mode) {
    public enum Mode { GENERATED, RETRIEVAL, NO_MATCH, SAFETY }

    public record Reference(String kind, String slug, String title, String key) {}
}
