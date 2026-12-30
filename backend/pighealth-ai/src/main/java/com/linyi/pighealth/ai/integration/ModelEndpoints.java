package com.linyi.pighealth.ai.integration;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.fasterxml.jackson.databind.*;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.*;

/** Only deployment-approved destinations receive credentials. The browser never supplies a URL. */
@Component
public class ModelEndpoints {
    public record Route(String ref, String purpose, URI uri, boolean needsKey) {}

    private final Map<String, Route> routes = new LinkedHashMap<>();
    private final Environment env;

    public ModelEndpoints(Environment env, ObjectMapper mapper) {
        this.env = env;
        try {
            JsonNode configured =
                    mapper.readerFor(JsonNode.class)
                            .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                            .readValue(env.getProperty("PIGHEALTH_MODEL_ENDPOINTS", "{}"));
            if (!configured.isObject()) throw new IllegalArgumentException();
            configured
                    .fields()
                    .forEachRemaining(
                            e -> {
                                String ref = e.getKey();
                                if (!ref.matches("[A-Z][A-Z0-9_]{0,39}"))
                                    throw new IllegalArgumentException();
                                var entry = e.getValue();
                                var purposes = List.of("CHAT", "EMBEDDING", "RERANK");
                                if (!entry.isObject()
                                        || purposes.stream().noneMatch(entry::has)
                                        || (entry.has("keyRequired")
                                                && !entry.get("keyRequired").isBoolean()))
                                    throw new IllegalArgumentException();
                                entry.fieldNames()
                                        .forEachRemaining(
                                                name -> {
                                                    if (!purposes.contains(name)
                                                            && !name.equals("keyRequired"))
                                                        throw new IllegalArgumentException();
                                                });
                                for (String purpose : purposes) {
                                    var field = entry.path(purpose);
                                    if (field.isMissingNode()) continue;
                                    if (!field.isTextual()) throw new IllegalArgumentException();
                                    var uri = URI.create(field.textValue());
                                    var host = uri.getHost();
                                    boolean loopback =
                                            Set.of("localhost", "127.0.0.1", "[::1]")
                                                    .contains(host);
                                    if (host == null
                                            || uri.getPort() == 0
                                            || uri.getPort() > 65535
                                            || uri.getRawUserInfo() != null
                                            || uri.getRawQuery() != null
                                            || uri.getRawFragment() != null
                                            || !("https".equals(uri.getScheme())
                                                    || ("http".equals(uri.getScheme())
                                                            && loopback)))
                                        throw new IllegalArgumentException();
                                    routes.put(
                                            ref + "/" + purpose,
                                            new Route(
                                                    ref,
                                                    purpose,
                                                    uri,
                                                    entry.path("keyRequired").asBoolean(true)));
                                }
                            });
        } catch (Exception ignored) {
            throw new IllegalStateException("Invalid PIGHEALTH_MODEL_ENDPOINTS configuration");
        }
    }

    public Route resolve(String ref, String purpose) {
        Route route = routes.get(ref + "/" + purpose);
        if (route == null) throw new ApiError(422, "ENDPOINT_UNKNOWN");
        return route;
    }

    public String key(Route route) {
        if (!route.needsKey()) return "";
        return env.getProperty("PIGHEALTH_MODEL_" + route.ref() + "_KEY", "").strip();
    }

    public boolean configured(Route route) {
        return !route.needsKey() || !key(route).isEmpty();
    }

    private int setting(String key, int fallback, int maximum) {
        int value = env.getProperty("PIGHEALTH_MODEL_" + key, Integer.class, fallback);
        if (value < 1 || value > maximum) throw new IllegalStateException("Invalid model " + key);
        return value;
    }

    public List<Map<String, Object>> options() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Route r : routes.values()) {
            boolean preset = r.ref().equals(env.getProperty("PIGHEALTH_MODEL_DEFAULT_REF", ""));
            rows.add(
                    Map.of(
                            "ref",
                            r.ref(),
                            "purpose",
                            r.purpose(),
                            "url",
                            r.uri().toString(),
                            "keyRequired",
                            r.needsKey(),
                            "configured",
                            configured(r),
                            "defaultName", preset ? env.getProperty("PIGHEALTH_MODEL_" + r.purpose() + "_NAME", "") : "",
                            "defaultDimensions", preset ? setting("DIMENSIONS", 1024, 16000) : 1024,
                            "defaultTimeout", preset ? setting("TIMEOUT_SECONDS", 30, 120) : 30));
        }
        return rows;
    }
}
