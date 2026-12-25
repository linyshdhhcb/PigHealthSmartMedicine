package com.linyi.pighealth.medicine.vo;

import java.math.BigDecimal;

/** Typed inventory query projection; not a writable persistence entity. */
public class OriginalStockEventVO {
    private String kind;
    private BigDecimal delta;
    private Long version;
    private Boolean reversed;

    private String sourceType;
    public String getSourceType(){return sourceType;}
    public void setSourceType(String v){sourceType=v;}
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public BigDecimal getDelta() { return delta; }
    public void setDelta(BigDecimal delta) { this.delta = delta; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public Boolean getReversed() { return reversed; }
    public void setReversed(Boolean reversed) { this.reversed = reversed; }
}
