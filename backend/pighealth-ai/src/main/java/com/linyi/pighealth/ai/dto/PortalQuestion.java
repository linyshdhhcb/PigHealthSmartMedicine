package com.linyi.pighealth.ai.dto;

/** The portal cannot select a farm, conversation, data source or model. */
public record PortalQuestion(String question) {
    @Override public String toString() { return "PortalQuestion[redacted]"; }
}
