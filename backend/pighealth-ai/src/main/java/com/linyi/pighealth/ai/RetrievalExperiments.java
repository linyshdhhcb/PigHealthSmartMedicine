package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.KnowledgeSearch.*;
import com.linyi.pighealth.system.Access;

import org.springframework.boot.info.GitProperties;
import com.linyi.pighealth.ai.mapper.RetrievalExperimentsMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping({
    "/api/v1/platform/retrieval-experiments",
    "/api/v1/farms/{farm}/retrieval-experiments"
})
public class RetrievalExperiments {
    record Label(String query, UUID chunkId, List<UUID> additionalChunkIds) {
        List<UUID> expected() {
            var ids = new ArrayList<UUID>();
            ids.add(chunkId);
            if (additionalChunkIds != null) ids.addAll(additionalChunkIds);
            return ids;
        }
    }

    record Run(UUID profileId, UUID rerankProfileId, List<Label> labels, boolean synthetic) {}

    record Sample(int question, String method, int rank, UUID chunkId, Boolean supported) {}

    record Repeat(boolean synthetic, UUID compareRerankProfileId) {}

    private final Optional<GitProperties> git;
    private final Access access;
    private final RetrievalExperimentsMapper persistence;
    private final ObjectMapper mapper;
    private final ModelRegistry models;

    RetrievalExperiments(
            Access access,
            RetrievalExperimentsMapper persistence,
            ObjectMapper mapper,
            ModelRegistry models,
            Optional<GitProperties> git) {
        this.git = git;
        this.access = access;
        this.persistence = persistence;
        this.mapper = mapper;
        this.models = models;
    }

    private Access.User manager(UUID farm, boolean write) {
        if (farm == null) return access.platform();
        var scope = access.farm(farm, write);
        access.requireWeb(scope.user());
        scope.manage();
        return scope.user();
    }

    @GetMapping
    public Object list(@PathVariable(required = false) UUID farm) {
        manager(farm, false);
        return persistence.findExperiments(farm);
    }

    @GetMapping("/labels")
    public Object labels(@PathVariable(required = false) UUID farm) {
        manager(farm, false);
        return persistence.findLabels(farm);
    }

    private com.fasterxml.jackson.databind.JsonNode report(UUID farm, UUID id) {
        var json =
                persistence.findReport(id, farm);
        require(!json.isEmpty(), 404, "EXPERIMENT_UNAVAILABLE");
        try {
            return mapper.readTree(json.getFirst());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @GetMapping("/{id}")
    public Object detail(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        manager(farm, false);
        return Map.of(
                "report",
                report(farm, id),
                "samples",
                persistence.findSamples(id));
    }

    @PostMapping("/{id}/samples")
    @Transactional
    public UUID sample(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody Sample s) {
        var u = manager(farm, true);
        return access.command(
                u,
                farm,
                s,
                "引用抽检",
                () -> {
                    require(
                            s.supported != null
                                    && s.method != null
                                    && s.chunkId != null
                                    && s.rank > 0
                                    && s.question >= 0,
                            400,
                            "INVALID_SAMPLE");
                    var refs =
                            report(farm, id)
                                    .path("questions")
                                    .path(s.question)
                                    .path(s.method)
                                    .path("hits")
                                    .path(s.rank - 1)
                                    .path("sources");
                    boolean found = false;
                    for (var ref : refs)
                        if (s.chunkId.toString().equals(ref.path("chunkId").asText())) found = true;
                    require(found, 400, "INVALID_SAMPLE");
                    var ids =
                            persistence.insertSample(id, s.question, s.method, s.rank, s.chunkId, s.supported, u.id());
                    require(!ids.isEmpty(), 409, "ALREADY_SAMPLED");
                    return ids.getFirst();
                });
    }

    static Map<String, Object> metric(List<Hit> hits, List<UUID> expected, long start) {
        int rank = 0;
        var found = new HashSet<UUID>();
        for (int i = 0; i < Math.min(5, hits.size()); i++) {
            for (var source : hits.get(i).sources()) {
                if (expected.contains(source.chunkId())) {
                    found.add(source.chunkId());
                    if (rank == 0) rank = i + 1;
                }
            }
        }
        return Map.of(
                "hits",
                hits,
                "rank",
                rank,
                "matched",
                found.size(),
                "recallAt5",
                (double) found.size() / expected.size(),
                "reciprocalRank",
                rank == 0 ? 0d : 1d / rank,
                "micros",
                (System.nanoTime() - start) / 1000);
    }

    private void checkBuilds(UUID farm, UUID[] builds) {
        manager(farm, true);
        require(
                persistence.countActiveBuilds(farm, builds)
                        == builds.length,
                409,
                "EVIDENCE_CHANGED");
    }

    @PostMapping
    @Transactional
    public UUID run(@PathVariable(required = false) UUID farm, @RequestBody Run input) {
        return execute(farm, input, null, null);
    }

    @PostMapping("/{id}/repeat")
    @Transactional
    public UUID repeat(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody Repeat confirmation) {
        manager(farm, true);
        require(confirmation.synthetic(), 400, "INVALID_EXPERIMENT");
        var original = report(farm, id);
        var profile =
                persistence.findExperimentProfile(id, farm);
        var rank = original.at("/reranker/id");
        var selectedRank = rank.isTextual() ? UUID.fromString(rank.asText()) : null;
        if (confirmation.compareRerankProfileId() != null) {
            require(
                    selectedRank != null
                            && !selectedRank.equals(confirmation.compareRerankProfileId()),
                    400,
                    "INVALID_EXPERIMENT");
            selectedRank = confirmation.compareRerankProfileId();
        }
        var labels = new ArrayList<Label>();
        for (var row : original.path("questions")) {
            if (confirmation.compareRerankProfileId() != null)
                require(row.path("candidateGroups").isArray(), 409, "MISSING_CANDIDATES");
            UUID primary = UUID.fromString(row.path("expected").asText());
            var additional = new ArrayList<UUID>();
            for (var item : row.path("expectedIds")) {
                UUID target = UUID.fromString(item.asText());
                if (!target.equals(primary)) additional.add(target);
            }
            labels.add(new Label(row.path("query").asText(), primary, additional));
        }
        return execute(farm, new Run(profile, selectedRank, labels, true), id, original);
    }

    private Map<String, String> application() {
        return Map.of(
                "commit",
                git.map(GitProperties::getCommitId).orElse("unknown"),
                "dirty",
                git.map(g -> g.get("dirty")).orElse("unknown"));
    }

    private UUID execute(UUID farm, Run input, UUID baselineId, JsonNode original) {
        var u = manager(farm, true);
        require(
                input.synthetic
                        && input.profileId != null
                        && input.labels != null
                        && !input.labels.isEmpty()
                        && input.labels.size() <= 8,
                400,
                "INVALID_EXPERIMENT");
        return access.command(
                u,
                farm,
                input,
                "合成问题检索评估",
                () -> {
                    if (input.rerankProfileId != null)
                        models.validateSelection(input.rerankProfileId, "RERANK", farm, false);
                    var chunks = persistence.findChunks(farm, input.profileId).stream()
                            .map(r -> new Chunk(new Source((UUID) r.get("source_id"), (UUID) r.get("build_id"),
                                    (UUID) r.get("revision_id"), (UUID) r.get("id"), (String) r.get("title"),
                                    ((Number) r.get("revision")).intValue(), ((Number) r.get("ordinal")).intValue(),
                                    (String) r.get("ranges"), null), (String) r.get("body"),
                                    (String) r.get("embedding_input"), input.profileId)).toList();
                    var builds =
                            chunks.stream()
                                    .map(c -> c.source().buildId())
                                    .distinct()
                                    .toArray(UUID[]::new);
                    if (original != null)
                        require(
                                mapper.valueToTree(
                                                Arrays.stream(builds).map(UUID::toString).toList())
                                        .equals(original.path("builds")),
                                409,
                                "CORPUS_CHANGED");
                    var seen = new HashSet<String>();
                    var allowed = new HashSet<UUID>();
                    chunks.forEach(c -> allowed.add(c.source().chunkId()));
                    for (var l : input.labels) {
                        require(l != null && seen.add(field(l.query, 240)), 400, "INVALID_LABEL");
                        var expected = l.expected();
                        require(
                                expected.size() <= 20
                                        && new HashSet<>(expected).size() == expected.size()
                                        && allowed.containsAll(expected),
                                400,
                                "INVALID_LABEL");
                    }
                    var rows = new ArrayList<Object>();
                    for (var l : input.labels) {
                        var query = l.query.strip();
                        long start = System.nanoTime();
                        var lexical = KnowledgeSearch.lexical(chunks, query);
                        var bm =
                                metric(
                                        KnowledgeSearch.compare(chunks, lexical, List.of()),
                                        l.expected(),
                                        start);
                        start = System.nanoTime();
                        var vector = models.queryVector(input.profileId, farm, query);
                        var nearest =
                                persistence.findNearest(builds, Arrays.toString(vector));
                        require(!nearest.isEmpty(), 409, "NO_MATCHING_INDEX");
                        var dense =
                                metric(
                                        KnowledgeSearch.compare(chunks, List.of(), nearest),
                                        l.expected(),
                                        start);
                        start = System.nanoTime();
                        var hybrid =
                                metric(
                                        KnowledgeSearch.compare(chunks, lexical, nearest),
                                        l.expected(),
                                        start);
                        var row =
                                new LinkedHashMap<String, Object>(
                                        Map.of(
                                                "query",
                                                query,
                                                "expected",
                                                l.chunkId,
                                                "expectedIds",
                                                l.expected(),
                                                "BM25",
                                                bm,
                                                "VECTOR",
                                                dense,
                                                "RRF",
                                                hybrid));
                        if (input.rerankProfileId != null) {
                            checkBuilds(farm, builds);
                            start = System.nanoTime();
                            var pool = KnowledgeSearch.pool(chunks, lexical, nearest);
                            var groups =
                                    pool.stream()
                                            .map(
                                                    hit ->
                                                            hit.sources().stream()
                                                                    .map(
                                                                            source ->
                                                                                    source.chunkId()
                                                                                            .toString())
                                                                    .toList())
                                            .toList();
                            row.put("candidateGroups", groups);
                            if (original != null
                                    && !input.rerankProfileId
                                            .toString()
                                            .equals(original.at("/reranker/id").asText())) {
                                var previous = original.path("questions").get(rows.size());
                                require(
                                        mapper.valueToTree(groups)
                                                .equals(previous.path("candidateGroups")),
                                        409,
                                        "CANDIDATES_CHANGED");
                            }
                            var order =
                                    models.rerank(
                                            input.rerankProfileId,
                                            farm,
                                            false,
                                            query,
                                            pool.stream().map(Hit::body).toList());
                            var ranked =
                                    order.stream().map(item -> pool.get(item.index())).toList();
                            row.put(
                                    "RERANK",
                                    metric(KnowledgeSearch.diversify(ranked), l.expected(), start));
                        }
                        if (original != null) {
                            var prior = original.path("questions").get(rows.size());
                            var baseline = new LinkedHashMap<String, Object>();
                            for (var method : List.of("BM25", "VECTOR", "RRF", "RERANK")) {
                                var metric = prior.path(method);
                                if (!metric.has("rank")) continue;
                                int position = metric.path("rank").asInt();
                                baseline.put(
                                        method,
                                        Map.of(
                                                "rank",
                                                position,
                                                "recallAt5",
                                                metric.path("recallAt5")
                                                        .asDouble(position == 0 ? 0d : 1d),
                                                "reciprocalRank",
                                                position == 0 ? 0d : 1d / position));
                            }
                            row.put("baseline", baseline);
                        }
                        rows.add(row);
                    }
                    manager(farm, true);
                    var profile =
                            persistence.findProfile(input.profileId);
                    var reranker =
                            input.rerankProfileId == null
                                    ? Map.of()
                                    : persistence.findReranker(input.rerankProfileId);
                    String payload;
                    try {
                        payload =
                                mapper.writeValueAsString(
                                        Map.of(
                                                "application",
                                                application(),
                                                "baseline",
                                                original == null
                                                        ? Map.of()
                                                        : Map.of(
                                                                "id",
                                                                baselineId,
                                                                "application",
                                                                original.path("application"),
                                                                "reranker",
                                                                original.path("reranker")),
                                                "profile",
                                                profile,
                                                "reranker",
                                                reranker,
                                                "builds",
                                                builds,
                                                "questions",
                                                rows,
                                                "settings",
                                                "BM25 / cosine top20 · RRF k=60 1:1 · pool12 · top5"
                                                        + " · source≤2 · "
                                                        + (reranker.isEmpty()
                                                                ? "no rerank"
                                                                : "RRF + rerank"),
                                                "version",
                                                "F24-v3"));
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    checkBuilds(farm, builds);
                    return persistence.insertExperiment(farm, u.id(), input.profileId, builds, payload);
                });
    }
}
