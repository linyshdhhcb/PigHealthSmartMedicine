package com.linyi.pighealth.medicine.vo;

import java.util.UUID;

/** Typed inventory query projection; not a writable persistence entity. */
public class MedicineOptionVO {
    private UUID id;
    private UUID entryId;
    private String title;
    private String code;
    private Integer revision;
    private Boolean valid;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getEntryId() { return entryId; }
    public void setEntryId(UUID entryId) { this.entryId = entryId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public Integer getRevision() { return revision; }
    public void setRevision(Integer revision) { this.revision = revision; }

    public Boolean getValid() { return valid; }
    public void setValid(Boolean valid) { this.valid = valid; }
}
