package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.*;
import com.linyi.pighealth.system.ApiError;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.*;

/** Only deployment-approved destinations receive credentials. The browser never supplies a URL. */
@Component
class ModelEndpoints {
    record Route(String ref, String purpose, URI uri, boolean needsKey) {}

    private final Map<String, Route> routes = new LinkedHashMap<>();
    private final Environment env;

    ModelEndpoints(Environment env, ObjectMapper mapper) {
        this.env = env;
        try {
            var configured = mapper.readTree(env.getProperty("PIGHEALTH_MODEL_ENDPOINTS", "{}"));
            if (!configured.isObject()) throw new IllegalArgumentException();
            configured
                    .fields()
                    .forEachRemaining(
                            e -> {
                                String ref = e.getKey();
                                if (!ref.matches("[A-Z][A-Z0-9_]{0,39}"))
                                    throw new IllegalArgumentException();
                                var entry = e.getValue();
                                for (String purpose : List.of("CHAT", "EMBEDDING", "RERANK")) {
                                    var field = entry.path(purpose);
                                    if (field.isMissingNode()) continue;
                                    var uri = URI.create(field.asText());
                                    var host = uri.getHost();
                                    boolean loopback =
                                            Set.of("localhost", "127.0.0.1", "[::1]")
                                                    .contains(host);
                                    if (host == null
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

    Route resolve(String ref, String purpose) {
        Route route = routes.get(ref + "/" + purpose);
        if (route == null) throw new ApiError(422, "ENDPOINT_UNKNOWN");
        return route;
    }

    String key(Route route) {
        if (!route.needsKey()) return "";
        return env.getProperty("PIGHEALTH_MODEL_" + route.ref() + "_KEY", "").strip();
    }

    boolean configured(Route route) {
        return !route.needsKey() || !key(route).isEmpty();
    }

    List<Map<String, Object>> options() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Route r : routes.values())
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
                            configured(r)));
        return rows;
    }
}
