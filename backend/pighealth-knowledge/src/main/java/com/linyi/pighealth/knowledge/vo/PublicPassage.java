package com.linyi.pighealth.knowledge.vo;

import java.util.UUID;

/** Public citation and reviewed text only, without file, account or farm metadata. */
public record PublicPassage(
        UUID buildId, UUID chunkId, String title, int revision, int ordinal, String body) {}
