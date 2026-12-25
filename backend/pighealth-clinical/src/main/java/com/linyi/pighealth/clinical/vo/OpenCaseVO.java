package com.linyi.pighealth.clinical.vo;

import java.util.UUID;

/** Typed read projection with the existing API property names. */
public class OpenCaseVO {
    private UUID id;
    private String caseNo;
    private java.sql.Timestamp createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getCaseNo() { return caseNo; }
    public void setCaseNo(String caseNo) { this.caseNo = caseNo; }

    public java.sql.Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(java.sql.Timestamp createdAt) { this.createdAt = createdAt; }
}
