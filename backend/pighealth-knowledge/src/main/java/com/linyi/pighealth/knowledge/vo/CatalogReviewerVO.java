package com.linyi.pighealth.knowledge.vo;

import java.util.UUID;

/** Typed read projection with the existing API property names. */
public class CatalogReviewerVO {
    private UUID id;
    private String login;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
}
