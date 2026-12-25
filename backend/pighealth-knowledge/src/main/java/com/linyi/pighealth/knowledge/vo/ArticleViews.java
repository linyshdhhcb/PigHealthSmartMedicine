package com.linyi.pighealth.knowledge.vo;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import com.linyi.pighealth.knowledge.entity.HealthArticleEntity;

public final class ArticleViews {
    private ArticleViews() {}
    public record Summary(UUID id, String title, String category, String summary, String source,
                          String status, OffsetDateTime updatedAt, OffsetDateTime publishedAt, long rowVersion, UUID coverImageId) {
        public static Summary from(HealthArticleEntity article) {
            return new Summary(article.getId(), article.getTitle(), article.getCategory(), article.getSummary(),
                    article.getSource(), article.getStatus(), article.getUpdatedAt(), article.getPublishedAt(), article.getRowVersion(), article.getCoverImageId());
        }
    }
    public record Detail(UUID id, String title, String category, String summary, String body, String source,
                         String status, OffsetDateTime updatedAt, OffsetDateTime publishedAt, long rowVersion, UUID coverImageId, List<UUID> imageIds) {
        public static Detail from(HealthArticleEntity article) {
            return new Detail(article.getId(), article.getTitle(), article.getCategory(), article.getSummary(), article.getBody(),
                    article.getSource(), article.getStatus(), article.getUpdatedAt(), article.getPublishedAt(), article.getRowVersion(), article.getCoverImageId(), com.linyi.pighealth.knowledge.service.ArticleImageRefs.body(article.getBody()));
        }
    }
    public record Page(List<Summary> items, long total) {}
}
