package com.linyi.pighealth.knowledge.service;

import java.util.*;
import java.util.regex.Pattern;
import static com.linyi.pighealth.system.exception.ApiError.*;

public final class ArticleImageRefs {
    private ArticleImageRefs() {}
    private static final Pattern REF = Pattern.compile("!\\[[^\\]\\r\\n]{0,240}\\]\\(article-image:([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\\)");
    public static List<UUID> body(String value) {
        var result = new LinkedHashSet<UUID>();
        var match = REF.matcher(value == null ? "" : value);
        while(match.find()) result.add(UUID.fromString(match.group(1)));
        return List.copyOf(result);
    }
    public static Set<UUID> checked(String value, UUID cover) {
        require(!REF.matcher(value).replaceAll("").contains("!["),422,"ARTICLE_IMAGE_REFERENCE_INVALID");
        var refs = new LinkedHashSet<>(body(value));
        if (cover != null) refs.add(cover);
        require(refs.size() <= 20,422,"ARTICLE_IMAGE_LIMIT");
        return refs;
    }
}
