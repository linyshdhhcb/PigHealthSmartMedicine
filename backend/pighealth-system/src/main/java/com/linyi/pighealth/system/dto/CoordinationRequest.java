package com.linyi.pighealth.system.dto;

import java.util.UUID;

public record CoordinationRequest(String reason, UUID memberId) {}
