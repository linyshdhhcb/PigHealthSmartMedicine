package com.linyi.pighealth.medicine.vo;

import java.util.UUID;
import java.math.BigDecimal;

/** Typed inventory query projection; not a writable persistence entity. */
public class MedicineLotVO {
    private String recallReason;
    public String getRecallReason() { return recallReason; }
    public void setRecallReason(String value) { recallReason = value; }
    private UUID id;
    private UUID medicineRevisionId;
    private String title;
    private String code;
    private Integer revision;
    private String catalogStatus;
    private Boolean valid;
    private String lotNo;
    private String unit;
    private java.sql.Date expiresOn;
    private BigDecimal balance;
    private Long rowVersion;
    private java.sql.Timestamp createdAt;

    private UUID medicineEntryId;
    private String expiryStatus;
    private Boolean usable;
    public UUID getMedicineEntryId(){return medicineEntryId;}
    public void setMedicineEntryId(UUID v){medicineEntryId=v;}
    public String getExpiryStatus(){return expiryStatus;}
    public void setExpiryStatus(String v){expiryStatus=v;}
    public Boolean getUsable(){return usable;}
    public void setUsable(Boolean v){usable=v;}
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getMedicineRevisionId() { return medicineRevisionId; }
    public void setMedicineRevisionId(UUID medicineRevisionId) { this.medicineRevisionId = medicineRevisionId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public String getCatalogStatus() { return catalogStatus; }
    public void setCatalogStatus(String catalogStatus) { this.catalogStatus = catalogStatus; }

    public Boolean getValid() { return valid; }
    public void setValid(Boolean valid) { this.valid = valid; }

    public String getLotNo() { return lotNo; }
    public void setLotNo(String lotNo) { this.lotNo = lotNo; }

    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }

    public java.sql.Date getExpiresOn() { return expiresOn; }
    public void setExpiresOn(java.sql.Date expiresOn) { this.expiresOn = expiresOn; }

    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long rowVersion) { this.rowVersion = rowVersion; }

    public java.sql.Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(java.sql.Timestamp createdAt) { this.createdAt = createdAt; }
}
