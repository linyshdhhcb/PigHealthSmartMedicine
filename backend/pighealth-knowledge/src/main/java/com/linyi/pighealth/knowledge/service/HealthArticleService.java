package com.linyi.pighealth.knowledge.service;

import com.linyi.pighealth.knowledge.dto.ArticleRequests.Edit;
import com.linyi.pighealth.knowledge.entity.HealthArticleEntity;
import com.linyi.pighealth.knowledge.mapper.HealthArticleMapper;
import com.linyi.pighealth.knowledge.vo.ArticleViews.*;
import com.linyi.pighealth.system.security.Access;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.linyi.pighealth.knowledge.mapper.ArticleImageMapper;
import com.linyi.pighealth.knowledge.storage.ArticleImage;
import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;
import org.springframework.web.multipart.MultipartFile;
import java.util.Set;
import java.util.UUID;

import static com.linyi.pighealth.system.exception.ApiError.*;

@Service
@Transactional
public class HealthArticleService {
    private static final Set<String> CATEGORIES = Set.of("疾病防控","饲养管理","生物安全","营养健康","兽医科普","其他");
    private static final Set<String> STATUSES = Set.of("DRAFT","PUBLISHED","WITHDRAWN","ARCHIVED");
    private final HealthArticleMapper mapper;
    private final Access access;

    private final ArticleImageMapper images;
    private final KnowledgeStorage storage;

    public HealthArticleService(HealthArticleMapper mapper, Access access, ArticleImageMapper images, KnowledgeStorage storage) {
        this.mapper = mapper;
        this.access = access;
        this.images = images;
        this.storage = storage;
    }

    public Page platformList(String query, String category, String status, int page, int size) {
        access.platform();
        return list(false, query, category, status, page, size);
    }

    public Page farmList(UUID farm, String query, String category, int page, int size) {
        access.farm(farm, false);
        return list(true, query, category, "", page, size);
    }

    private Page list(boolean publishedOnly, String query, String category, String status, int page, int size) {
        require(query.length() <= 120 && (category.isEmpty() || CATEGORIES.contains(category))
                && (status.isEmpty() || STATUSES.contains(status)) && page >= 1 && page <= 100000 && size >= 1 && size <= 100,
                422, "INVALID_REQUEST");
        String q = query.strip();
        return new Page(mapper.list(publishedOnly, status, q, category, size, (page - 1) * size)
                .stream().map(Summary::from).toList(), mapper.count(publishedOnly, status, q, category));
    }

    public Detail platformDetail(UUID id) {
        access.platform();
        return detail(id, false);
    }

    public Detail farmDetail(UUID farm, UUID id) {
        access.farm(farm, false);
        return detail(id, true);
    }

    private Detail detail(UUID id, boolean publishedOnly) {
        var article = mapper.find(id, publishedOnly);
        require(article != null, 404, "NOT_FOUND");
        return Detail.from(article);
    }

    private Edit validate(Edit input) {
        require(input != null && CATEGORIES.contains(input.category() == null ? "" : input.category()),
                422, "DOMAIN_VALIDATION");
        return new Edit(field(input.title(), 120), input.category(), field(input.summary(), 300),
                field(input.body(), 30000), field(input.source(), 300), input.coverImageId());
    }

    public UUID create(Edit input) {
        var actor = access.platform();
        var edit = validate(input);
        return access.command(actor, null, commandInput(edit), "新建科普文章", () -> {
            validateImages(edit, actor.id(), null);
            var id = UUID.randomUUID();
            require(mapper.insert(id, edit, actor.id()) == 1, 409, "DATA_CONFLICT");
            return id;
        });
    }

    public UUID edit(UUID id, Edit input) {
        var actor = access.platform();
        var edit = validate(input);
        long version = access.version();
        return access.command(actor, null, new EditCommand(commandInput(edit), version), "编辑科普文章", () -> {
            var article = lock(id, version);
            require(Set.of("DRAFT", "WITHDRAWN").contains(article.getStatus()), 409, "ARTICLE_STATE");
            validateImages(edit, actor.id(), article);
            require(mapper.edit(id, edit, actor.id(), version) == 1, 409, "VERSION_MISMATCH");
            return id;
        });
    }

    public UUID transition(UUID id, String action, String reason) {
        var actor = access.platform();
        long version = access.version();
        String note = field(reason, 240);
        return access.command(actor, null, new TransitionCommand(action, version), note, () -> {
            var article = lock(id, version);
            String status = article.getStatus();
            String next = switch (action) {
                case "publish" -> Set.of("DRAFT","WITHDRAWN").contains(status) ? "PUBLISHED" : null;
                case "withdraw" -> status.equals("PUBLISHED") ? "WITHDRAWN" : null;
                case "archive" -> Set.of("DRAFT","WITHDRAWN").contains(status) ? "ARCHIVED" : null;
                case "restore" -> status.equals("ARCHIVED") ? "DRAFT" : null;
                default -> null;
            };
            require(next != null, 409, "ARTICLE_STATE");
            if ("PUBLISHED".equals(next)) {
                for (UUID image : ArticleImageRefs.checked(article.getBody(), article.getCoverImageId())) {
                    var row = images.find(image);
                    require(row != null, 422, "ARTICLE_IMAGE_REFERENCE_INVALID");
                }
            }
            require(mapper.transition(id, next, actor.id(), version) == 1, 409, "VERSION_MISMATCH");
            return id;
        });
    }

    private void validateImages(Edit edit, UUID actor, HealthArticleEntity previous) {
        var old = new java.util.HashSet<UUID>();
        if (previous != null) {
            old.addAll(ArticleImageRefs.body(previous.getBody()));
            if (previous.getCoverImageId() != null) old.add(previous.getCoverImageId());
        }
        for (UUID id : ArticleImageRefs.checked(edit.body(), edit.coverImageId())) {
            var image = images.find(id);
            require(image != null && (actor.equals(image.getUploadedBy()) || old.contains(id)), 422, "ARTICLE_IMAGE_REFERENCE_INVALID");
        }
    }

    public record Upload(UUID imageId) {}
    public record Media(byte[] bytes, String contentType) {}
    public Upload upload(MultipartFile file) {
        var actor = access.platform();
        var normalized = ArticleImage.normalize(file);
        var digest = KnowledgeStorage.digest(normalized.bytes());
        var id = access.command(actor, null, digest + ":" + normalized.mediaType(), "上传科普图片", () -> {
            var imageId = UUID.randomUUID();
            storage.put(KnowledgeStorage.articleImageKey(imageId), normalized.bytes());
            require(images.insert(new ArticleImageMapper.Image(imageId, actor.id(), normalized.mediaType(), digest,
                    normalized.bytes().length, normalized.width(), normalized.height())) == 1, 409, "DATA_CONFLICT");
            return imageId;
        });
        return new Upload(id);
    }

    public Media platformImage(UUID id) {
        access.platform();
        return media(id);
    }

    public Media farmImage(UUID farm, UUID articleId, UUID imageId) {
        access.farm(farm, false);
        var article = mapper.find(articleId, true);
        require(article != null && (imageId.equals(article.getCoverImageId())
                || ArticleImageRefs.body(article.getBody()).contains(imageId)),404,"NOT_FOUND");
        return media(imageId);
    }

    private Media media(UUID id) {
        var row = images.find(id);
        require(row != null,404,"NOT_FOUND");
        byte[] content = storage.articleImage(id,row.getDigest());
        require(content.length == row.getByteSize(),409,"DIGEST_MISMATCH");
        return new Media(content,row.getMediaType());
    }

    private HealthArticleEntity lock(UUID id, long version) {
        var article = mapper.lock(id);
        require(article != null, 404, "NOT_FOUND");
        require(article.getRowVersion() == version, 409, "VERSION_MISMATCH");
        return article;
    }

    private static Object commandInput(Edit edit) {
        if (edit.coverImageId() != null) return edit;
        return "Edit[title=" + edit.title() + ", category=" + edit.category() + ", summary=" + edit.summary()
                + ", body=" + edit.body() + ", source=" + edit.source() + "]";
    }
    private record EditCommand(Object edit, long version) {}
    private record TransitionCommand(String action, long version) {}
}
