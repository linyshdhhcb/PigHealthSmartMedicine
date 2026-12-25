package com.linyi.pighealth.medicine.vo;

import java.util.UUID;
import java.math.BigDecimal;

/** Typed inventory query projection; not a writable persistence entity. */
public class MedicineEventVO {
    private UUID id;
    private String kind;
    private BigDecimal delta;
    private BigDecimal balance;
    private Long version;
    private String reason;
    private java.sql.Timestamp happenedAt;
    private String actor;
    private UUID reversedEventId;
    private Boolean reversed;

    private String sourceType;
    private UUID prescriptionId;
    private UUID sourceId;
    public String getSourceType(){return sourceType;}
    public void setSourceType(String v){sourceType=v;}
    public UUID getPrescriptionId(){return prescriptionId;}
    public void setPrescriptionId(UUID v){prescriptionId=v;}
    public UUID getSourceId(){return sourceId;}
    public void setSourceId(UUID v){sourceId=v;}
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public BigDecimal getDelta() { return delta; }
    public void setDelta(BigDecimal delta) { this.delta = delta; }

    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public java.sql.Timestamp getHappenedAt() { return happenedAt; }
    public void setHappenedAt(java.sql.Timestamp happenedAt) { this.happenedAt = happenedAt; }

    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }

    public UUID getReversedEventId() { return reversedEventId; }
    public void setReversedEventId(UUID reversedEventId) { this.reversedEventId = reversedEventId; }

    public Boolean getReversed() { return reversed; }
    public void setReversed(Boolean reversed) { this.reversed = reversed; }
}
