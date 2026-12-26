package com.linyi.pighealth.ai.service;

import com.linyi.pighealth.ai.dto.ModelRequests.Profile;
import com.linyi.pighealth.ai.vo.ModelResponses.Ranked;

import com.linyi.pighealth.ai.integration.ModelEndpoints;
import com.linyi.pighealth.ai.integration.ModelTransport;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.linyi.pighealth.knowledge.service.KnowledgeModels;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;

import com.linyi.pighealth.ai.mapper.ModelRegistryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Consumer;

@Service
public class ModelRegistry implements KnowledgeModels {


    private final Access access;
    private final ModelRegistryMapper mapper;
    private final ModelEndpoints endpoints;
    private final ModelTransport transport;

    public ModelRegistry(
            Access access, ModelRegistryMapper mapper, ModelEndpoints endpoints, ModelTransport transport) {
        this.access = access;
        this.mapper = mapper;
        this.endpoints = endpoints;
        this.transport = transport;
    }

    private Map<String, Object> one(UUID id, boolean lock) {
        return mapper.findProfile(id, lock).stream()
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
        var rows = mapper.findProfiles();
        rows.forEach(p -> p.put("configured", ready(p)));
        return rows;
    }

    @Transactional
    public Object availableProfiles(UUID farm) {
        access.farm(farm, false);
        var rows =
                mapper.findAvailableProfiles(farm);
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
        return mapper.findCalls(id);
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
                    mapper.lockCode(code);
                    require(
                            mapper.purposeUnchanged(code, purpose),
                            409,
                            "PURPOSE_MISMATCH");
                    return mapper.insertProfile(code, field(input.title(), 100), purpose, ref, target.uri().toString(), field(input.modelName(), 160), field(input.modelRevision(), 100), scope, input.farmId(), input.dimensions(), input.maxInputChars(), input.timeoutSeconds(), user.id());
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
                                mapper.markProbe(outcome.equals("OK"), id);
                            } else {
                                boolean enable = action.equals("enable");
                                if (enable)
                                    require(
                                            ready(p) && p.get("verifiedAt") != null,
                                            409,
                                            "PROBE_REQUIRED");
                                mapper.setEnabled(enable, id);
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

    /** Never infer a portal model from the caller's selected workspace. */
    public Optional<UUID> publicChatProfile() {
        return mapper.findPublicChats().stream()
                .filter(this::ready).map(p -> (UUID) p.get("id")).findFirst();
    }

    public int chatInputLimit(UUID profile, UUID farm, boolean clinical) {
        return (int) selected(profile, "CHAT", farm, clinical).get("maxInputChars");
    }

    public String chat(UUID profile, UUID farm, boolean clinical, String prompt) {
        return invoke(selected(profile, "CHAT", farm, clinical), "CHAT", List.of(prompt), null)
                .message;
    }

    public String streamPublicChat(UUID profile, String prompt, Consumer<String> onContent) {
        var model = selected(profile, "CHAT", null, false);
        require(model.get("verifiedAt") != null, 409, "PROBE_REQUIRED");
        return invoke(model, "CHAT", List.of(prompt), null, Objects.requireNonNull(onContent)).message;
    }

    public float[] searchVector(UUID profile, UUID farm, boolean clinical, String text) {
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

    @org.springframework.beans.factory.annotation.Value("${PIGHEALTH_MODEL_RATES:}")
    private String rates = "";

    public String rewrite(UUID profile, UUID farm, String prompt) {
        return invoke(selected(profile, "CHAT", farm, false), "REWRITE", List.of(prompt), null).message;
    }

    private record Output(String message, List<float[]> vectors, List<Ranked> ranked) {}

    private Output invoke(
            Map<String, Object> p, String operation, List<String> texts, String query) {
        return invoke(p, operation, texts, query, null);
    }

    private Output invoke(
            Map<String, Object> p, String operation, List<String> texts, String query, Consumer<String> onContent) {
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
                payload.put("stream", onContent != null);
                if (onContent != null) payload.put("stream_options", Map.of("include_usage", true));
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
        JsonNode node = null;
        try {
            int timeout = (int) p.get("timeoutSeconds");
            node = onContent == null ? transport.send(route(p), timeout, payload)
                    : transport.stream(route(p), timeout, payload, content -> {
                        try {
                            onContent.accept(content);
                        } catch (RuntimeException interrupted) {
                            // Callback failures must not be mistaken for provider errors or logged verbatim.
                            throw new ConsumerStopped(interrupted);
                        }
                    });
            require(node != null && node.isObject() && !node.hasNonNull("error"),
                    502, "MODEL_INVALID_RESPONSE");
            return parse(purpose, node, texts.size(), (Integer) p.get("dimensions"));
        } catch (ConsumerStopped stopped) {
            result = "MODEL_INTERRUPTED";
            throw (RuntimeException) stopped.getCause();
        } catch (ApiError e) {
            result = e.getMessage();
            throw e;
        } finally {
            var usage = ProviderUsage.read(node, purpose, (UUID)p.get("id"), rates);
            mapper.insertModelCall((UUID) p.get("id"), (UUID) p.get("farmId"), operation, result, (System.nanoTime() - start) / 1000000, size,
                    usage.prompt(), usage.completion(), usage.cost());
        }
    }

    private static final class ConsumerStopped extends RuntimeException {
        ConsumerStopped(RuntimeException cause) {
            super(null, cause, false, false);
        }
    }

    private Output parse(String purpose, JsonNode node, int count, Integer dimensions) {
        if (purpose.equals("CHAT")) {
            var choices = node.path("choices");
            require(
                    choices.isArray() && !choices.isEmpty(),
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
