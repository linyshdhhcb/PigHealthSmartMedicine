package com.linyi.pighealth.knowledge.dto;

public final class ArticleRequests {
    private ArticleRequests() {}
    public record Edit(String title, String category, String summary, String body, String source, java.util.UUID coverImageId) {}
    public record Transition(String reason) {}
}
