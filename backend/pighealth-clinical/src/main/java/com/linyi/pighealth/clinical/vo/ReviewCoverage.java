package com.linyi.pighealth.clinical.vo;

/** Staffing signals only. Never include prescription IDs, patients or personnel. */
public record ReviewCoverage(String house, String pen, long pending, boolean candidateAvailable) {}
