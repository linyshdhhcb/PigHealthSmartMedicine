package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.linyi.pighealth.knowledge.KnowledgeModels;
import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class ModelRegistry implements KnowledgeModels {
    record Profile(
            String code,
            String title,
            String purpose,
            String endpointRef,
            String modelName,
            String modelRevision,
            String permittedScope,
            UUID farmId,
            Integer dimensions,
            int maxInputChars,
            int timeoutSeconds) {}

    public record Ranked(int index, double score) {}

    private final Access access;
    private final JdbcTemplate db;
    private final ModelEndpoints endpoints;
    private final ModelTransport transport;

    ModelRegistry(
            Access access, JdbcTemplate db, ModelEndpoints endpoints, ModelTransport transport) {
        this.access = access;
        this.db = db;
        this.endpoints = endpoints;
        this.transport = transport;
    }

    private static final String SELECT =
            """
            select id,code,title,purpose,revision,endpoint_ref as "endpointRef",endpoint_url as "endpointUrl",
            model_name as "modelName",model_revision as "modelRevision",permitted_scope as "permittedScope",
            farm_id as "farmId",dimensions,max_input_chars as "maxInputChars",timeout_seconds as "timeoutSeconds",
            enabled,verified_at as "verifiedAt",row_version as "rowVersion" from model_profile
            """;

    private Map<String, Object> one(UUID id, boolean lock) {
        return db.queryForList(SELECT + " where id=?" + (lock ? " for update" : ""), id).stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    private ModelEndpoints.Route route(Map<String, Object> p) {
        var target = endpoints.resolve((String) p.get("endpointRef"), (String) p.get("purpose"));
        require(
                target.uri().toString().equals(p.get("endpointUrl"))
                        && endpoints.configured(target),
                409,
                "ENDPOINT_UNAVAILABLE");
        return target;
    }

    private boolean ready(Map<String, Object> p) {
        try {
            route(p);
            return true;
        } catch (ApiError ignored) {
            return false;
        }
    }

    @Transactional
    public Object endpoints() {
        access.platform();
        return endpoints.options();
    }

    @Transactional
    public Object profiles() {
        access.platform();
        var rows = db.queryForList(SELECT + " order by purpose,code,revision desc");
        rows.forEach(p -> p.put("configured", ready(p)));
        return rows;
    }

    @Transactional
    public Object availableProfiles(UUID farm) {
        access.farm(farm, false);
        var rows =
                db.queryForList(
                        SELECT
                                + " where enabled and (farm_id is null or farm_id=?) order by"
                                + " purpose,code,revision desc",
                        farm);
        rows.removeIf(p -> !ready(p));
        for (var row : rows)
            row.keySet()
                    .retainAll(
                            Set.of(
                                    "id",
                                    "title",
                                    "purpose",
                                    "revision",
                                    "dimensions",
                                    "permittedScope",
                                    "modelRevision"));
        return rows;
    }

    @Transactional
    public Object calls(UUID id) {
        access.platform();
        return db.queryForList(
                """
                select operation,outcome,duration_ms as "durationMs",input_chars as "inputChars",created_at as "createdAt"
                from model_call where profile_id=? order by created_at desc limit 50
                """,
                id);
    }

    @Transactional
    public UUID register(Profile input) {
        var user = access.platform();
        return access.command(
                user,
                null,
                input,
                null,
                () -> {
                    String purpose = code(input.purpose()),
                            ref = field(input.endpointRef(), 40),
                            code = code(input.code());
                    var target = endpoints.resolve(ref, purpose);
                    var scope = code(input.permittedScope());
                    require(
                            Set.of("PUBLIC", "FARM", "CLINICAL").contains(scope)
                                    && scope.equals("PUBLIC") == (input.farmId() == null),
                            422,
                            "INVALID_SCOPE");
                    require(
                            input.timeoutSeconds() > 0
                                    && input.timeoutSeconds() <= 120
                                    && input.maxInputChars() >= 64
                                    && input.maxInputChars() <= 500000,
                            422,
                            "INVALID_LIMIT");
                    require(
                            purpose.equals("EMBEDDING")
                                    ? input.dimensions() != null
                                            && input.dimensions() > 0
                                            && input.dimensions() <= 16000
                                    : input.dimensions() == null,
                            422,
                            "INVALID_DIMENSIONS");
                    db.queryForList("select pg_advisory_xact_lock(8344,hashtext(?))", code);
                    require(
                            db.queryForObject(
                                    "select not exists(select from model_profile where code=? and"
                                            + " purpose<>?)",
                                    Boolean.class,
                                    code,
                                    purpose),
                            409,
                            "PURPOSE_MISMATCH");
                    return db.queryForObject(
                            """
                            insert into model_profile(code,revision,title,purpose,endpoint_ref,endpoint_url,model_name,model_revision,permitted_scope,farm_id,
                            dimensions,max_input_chars,timeout_seconds,created_by)
                            values(?,(select coalesce(max(revision),0)+1 from model_profile where code=?),?,?,?,?,?,?,?,?,?,?,?,?) returning id
                            """,
                            UUID.class,
                            code,
                            code,
                            field(input.title(), 100),
                            purpose,
                            ref,
                            target.uri().toString(),
                            field(input.modelName(), 160),
                            field(input.modelRevision(), 100),
                            scope,
                            input.farmId(),
                            input.dimensions(),
                            input.maxInputChars(),
                            input.timeoutSeconds(),
                            user.id());
                });
    }

    @Transactional
    public Object change(UUID id, String action) {
        var user = access.platform();
        var result =
                access.command(
                        user,
                        null,
                        id,
                        null,
                        () -> {
                            var p = one(id, true);
                            require(
                                    access.version() == (long) p.get("rowVersion"),
                                    412,
                                    "VERSION_MISMATCH");
                            if (action.equals("probe")) {
                                String purpose = (String) p.get("purpose");
                                String outcome = "OK";
                                try {
                                    invoke(
                                            p,
                                            "PROBE",
                                            purpose.equals("CHAT")
                                                    ? List.of("sample")
                                                    : List.of("sample", "second"),
                                            purpose.equals("RERANK") ? "sample" : null);
                                } catch (ApiError e) {
                                    outcome = e.getMessage();
                                }
                                db.update(
                                        """
                                        update model_profile set verified_at=case when ? then clock_timestamp() end,
                                        enabled=enabled and ?,row_version=row_version+1 where id=?
                                        """,
                                        outcome.equals("OK"),
                                        outcome.equals("OK"),
                                        id);
                            } else {
                                boolean enable = action.equals("enable");
                                if (enable)
                                    require(
                                            ready(p) && p.get("verifiedAt") != null,
                                            409,
                                            "PROBE_REQUIRED");
                                db.update(
                                        "update model_profile set"
                                                + " enabled=?,row_version=row_version+1 where id=?",
                                        enable,
                                        id);
                            }
                            return id;
                        });
        var updated = one(result, false);
        updated.put("configured", ready(updated));
        return updated;
    }

    private Map<String, Object> authorized(UUID id, String purpose, UUID farm, boolean clinical) {
        var p = one(id, false);
        require(
                purpose.equals(p.get("purpose")) && (boolean) p.get("enabled") && ready(p),
                409,
                "PROFILE_DISABLED");
        require(
                Objects.equals(farm, p.get("farmId"))
                        && (!clinical || "CLINICAL".equals(p.get("permittedScope"))),
                403,
                "MODEL_SCOPE");
        return p;
    }

    @Override
    public boolean available(UUID profile, UUID farm) {
        try {
            authorized(profile, "EMBEDDING", farm, false);
            return true;
        } catch (ApiError ex) {
            return false;
        }
    }

    @Override
    public List<float[]> embed(UUID profile, UUID farm, List<String> texts) {
        return invoke(authorized(profile, "EMBEDDING", farm, false), "INDEX", texts, null).vectors;
    }

    public void validateSelection(UUID id, String purpose, UUID farm, boolean clinical) {
        if (id != null) selected(id, purpose, farm, clinical);
    }

    private Map<String, Object> selected(UUID id, String purpose, UUID farm, boolean clinical) {
        var p = authorized(id, purpose, farm, clinical);
        require(
                p.get("permittedScope")
                        .equals(clinical ? "CLINICAL" : farm == null ? "PUBLIC" : "FARM"),
                403,
                "MODEL_SCOPE");
        return p;
    }

    public String chat(UUID profile, UUID farm, boolean clinical, String prompt) {
        return invoke(selected(profile, "CHAT", farm, clinical), "CHAT", List.of(prompt), null)
                .message;
    }

    float[] searchVector(UUID profile, UUID farm, boolean clinical, String text) {
        return invoke(selected(profile, "EMBEDDING", farm, clinical), "QUERY", List.of(text), null)
                .vectors
                .getFirst();
    }

    public float[] queryVector(UUID profile, UUID farm, String text) {
        return invoke(authorized(profile, "EMBEDDING", farm, false), "QUERY", List.of(text), null)
                .vectors
                .getFirst();
    }

    public List<Ranked> rerank(
            UUID profile, UUID farm, boolean clinical, String query, List<String> documents) {
        return invoke(
                        selected(profile, "RERANK", farm, clinical),
                        "RERANK",
                        documents,
                        field(query, 4096))
                .ranked;
    }

    private record Output(String message, List<float[]> vectors, List<Ranked> ranked) {}

    private Output invoke(
            Map<String, Object> p, String operation, List<String> texts, String query) {
        require(
                !texts.isEmpty()
                        && texts.size() <= 128
                        && texts.stream().noneMatch(String::isBlank),
                422,
                "INVALID_INPUT");
        int size =
                texts.stream().mapToInt(String::length).sum()
                        + (query == null ? 0 : query.length());
        require(size <= (int) p.get("maxInputChars"), 422, "MODEL_INPUT_LIMIT");
        String purpose = (String) p.get("purpose");
        var payload = new LinkedHashMap<String, Object>();
        payload.put("model", p.get("modelName"));
        switch (purpose) {
            case "CHAT" -> {
                payload.put(
                        "messages", List.of(Map.of("role", "user", "content", texts.getFirst())));
                payload.put("stream", false);
            }
            case "EMBEDDING" -> payload.put("input", texts);
            case "RERANK" -> {
                payload.put("query", query);
                payload.put("documents", texts);
                payload.put("top_n", texts.size());
            }
            default -> throw new ApiError(422, "INVALID_PURPOSE");
        }
        long start = System.nanoTime();
        String result = "OK";
        try {
            var node = transport.send(route(p), (int) p.get("timeoutSeconds"), payload);
            require(node != null && node.isObject(), 502, "MODEL_INVALID_RESPONSE");
            return parse(purpose, node, texts.size(), (Integer) p.get("dimensions"));
        } catch (ApiError e) {
            result = e.getMessage();
            throw e;
        } finally {
            db.update(
                    "insert into"
                        + " model_call(profile_id,farm_id,operation,outcome,duration_ms,input_chars)"
                        + " values(?,?,?,?,?,?)",
                    p.get("id"),
                    p.get("farmId"),
                    operation,
                    result,
                    (System.nanoTime() - start) / 1000000,
                    size);
        }
    }

    private Output parse(String purpose, JsonNode node, int count, Integer dimensions) {
        if (purpose.equals("CHAT")) {
            var choices = node.path("choices");
            require(
                    choices.isArray() && !choices.isEmpty() && !node.hasNonNull("error"),
                    502,
                    "MODEL_INVALID_RESPONSE");
            var choice = choices.get(0);
            var reply = choice.path("message");
            var finish = choice.path("finish_reason");
            require(
                    !"content_filter".equals(finish.textValue()) && !reply.hasNonNull("refusal"),
                    502,
                    "MODEL_FILTERED");
            // Some compatible endpoints omit finish_reason for a complete non-streaming reply.
            require(
                    (finish.isMissingNode() || "stop".equals(finish.textValue()))
                            && !reply.hasNonNull("function_call")
                            && (!reply.hasNonNull("tool_calls")
                                    || (reply.path("tool_calls").isArray()
                                            && reply.path("tool_calls").isEmpty())),
                    502,
                    "MODEL_INCOMPLETE");
            var message = reply.path("content");
            require(
                    message.isTextual() && !message.asText().isBlank(),
                    502,
                    "MODEL_INVALID_RESPONSE");
            return new Output(message.asText(), List.of(), List.of());
        }
        boolean rerank = purpose.equals("RERANK");
        var items = node.path(rerank ? "results" : "data");
        require(items.isArray() && items.size() == count, 502, "MODEL_INVALID_RESPONSE");
        var seen = new HashSet<Integer>();
        var ranked = new ArrayList<Ranked>();
        float[][] vectors = new float[count][];
        for (var item : items) {
            int index = item.path("index").asInt(-1);
            require(
                    item.path("index").isIntegralNumber()
                            && item.path("index").canConvertToInt()
                            && index >= 0
                            && index < count
                            && seen.add(index),
                    502,
                    "MODEL_INVALID_RESPONSE");
            if (rerank) {
                var score = item.path("relevance_score");
                require(
                        score.isNumber() && Double.isFinite(score.asDouble()),
                        502,
                        "MODEL_INVALID_RESPONSE");
                ranked.add(new Ranked(index, score.asDouble()));
            } else {
                var vector = item.path("embedding");
                require(vector.isArray() && vector.size() == dimensions, 502, "INVALID_DIMENSIONS");
                var data = new float[dimensions];
                double norm = 0;
                for (int i = 0; i < dimensions; i++) {
                    float value = vector.get(i).floatValue();
                    require(
                            vector.get(i).isNumber() && Float.isFinite(value),
                            502,
                            "INVALID_VECTOR");
                    data[i] = value;
                    norm += (double) value * value;
                }
                require(norm > 0, 502, "INVALID_VECTOR");
                for (int i = 0; i < dimensions; i++) data[i] = (float) (data[i] / Math.sqrt(norm));
                vectors[index] = data;
            }
        }
        ranked.sort(Comparator.comparingDouble(Ranked::score).reversed());
        return new Output(null, rerank ? List.of() : Arrays.asList(vectors), ranked);
    }
}
