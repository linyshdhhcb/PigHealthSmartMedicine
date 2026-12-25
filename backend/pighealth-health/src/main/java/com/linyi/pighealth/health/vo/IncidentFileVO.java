package com.linyi.pighealth.health.vo;

import java.util.UUID;

/** Typed read projection with the existing API property names. */
public class IncidentFileVO {
    private UUID id;
    private UUID supplementId;
    private Integer sizeBytes;
    private String mediaType;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getSupplementId() { return supplementId; }
    public void setSupplementId(UUID supplementId) { this.supplementId = supplementId; }

    public Integer getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Integer sizeBytes) { this.sizeBytes = sizeBytes; }

    public String getMediaType() { return mediaType; }
    public void setMediaType(String mediaType) { this.mediaType = mediaType; }
}
