package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.KnowledgeSearch.*;
import com.linyi.pighealth.system.Access;

import org.springframework.boot.info.GitProperties;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final ModelRegistry models;

    RetrievalExperiments(
            Access access,
            JdbcTemplate db,
            ObjectMapper mapper,
            ModelRegistry models,
            Optional<GitProperties> git) {
        this.git = git;
        this.access = access;
        this.db = db;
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

    private static final String ACTIVE =
            " not exists(select from unnest(x.build_ids) b(id) where not exists(select from"
                + " published_knowledge p where p.build_id=b.id and p.farm_id is not distinct from"
                + " x.farm_id)) ";

    @GetMapping
    public Object list(@PathVariable(required = false) UUID farm) {
        manager(farm, false);
        return db.queryForList(
                "select x.id,x.created_at as \"createdAt\",x.profile_id as \"profileId\","
                        + ACTIVE
                        + " as active from retrieval_experiment x where x.farm_id is not distinct"
                        + " from ?::uuid order by x.created_at desc limit 50",
                farm);
    }

    @GetMapping("/labels")
    public Object labels(@PathVariable(required = false) UUID farm) {
        manager(farm, false);
        return db.queryForList(
"""
select c.id,p.title,p.revision,c.ordinal,b.embedding_profile_id as "profileId",m.title as model,m.revision as "modelVersion",left(c.body,90) as excerpt
from published_knowledge p join index_build b on b.id=p.build_id join model_profile m on m.id=b.embedding_profile_id
join knowledge_chunk c on c.revision_id=p.revision_id
where p.farm_id is not distinct from ?::uuid and m.farm_id is not distinct from ?::uuid and m.enabled
order by p.source_id,c.ordinal
""",
                farm,
                farm);
    }

    private com.fasterxml.jackson.databind.JsonNode report(UUID farm, UUID id) {
        var json =
                db.queryForList(
                        "select x.report::text from retrieval_experiment x where x.id=? and"
                                + " x.farm_id is not distinct from ?::uuid and "
                                + ACTIVE,
                        String.class,
                        id,
                        farm);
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
                db.queryForList(
                        "select question,method,rank,chunk_id as \"chunkId\",supported from"
                                + " citation_sample where experiment_id=?",
                        id));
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
                            db.queryForList(
                                    "insert into"
                                        + " citation_sample(experiment_id,question,method,rank,chunk_id,supported,actor)"
                                        + " values(?,?,?,?,?,?,?) on conflict do nothing returning"
                                        + " id",
                                    UUID.class,
                                    id,
                                    s.question,
                                    s.method,
                                    s.rank,
                                    s.chunkId,
                                    s.supported,
                                    u.id());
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
                db.queryForObject(
                                "select count(*) from published_knowledge where farm_id"
                                        + " is not distinct from ?::uuid and"
                                        + " build_id=any(?::uuid[])",
                                Integer.class,
                                farm,
                                builds)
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
                db.queryForObject(
                        "select profile_id from retrieval_experiment where id=? and farm_id is not"
                                + " distinct from ?::uuid",
                        UUID.class,
                        id,
                        farm);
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
                    var chunks =
                            db.query(
"""
select p.source_id,p.build_id,p.revision_id,c.id,p.title,p.revision,c.ordinal,c.source_ranges::text,c.body,c.embedding_input
from published_knowledge p join index_build b on b.id=p.build_id join knowledge_chunk c on c.revision_id=p.revision_id
where p.farm_id is not distinct from ?::uuid and b.embedding_profile_id=? order by p.source_id,c.ordinal
""",
                                    (r, i) ->
                                            new Chunk(
                                                    new Source(
                                                            r.getObject(1, UUID.class),
                                                            r.getObject(2, UUID.class),
                                                            r.getObject(3, UUID.class),
                                                            r.getObject(4, UUID.class),
                                                            r.getString(5),
                                                            r.getInt(6),
                                                            r.getInt(7),
                                                            r.getString(8),
                                                            null),
                                                    r.getString(9),
                                                    r.getString(10),
                                                    input.profileId),
                                    farm,
                                    input.profileId);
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
                                db.queryForList(
                                        "select chunk_id from chunk_embedding where"
                                                + " build_id=any(?::uuid[]) order by embedding <=>"
                                                + " ?::vector,chunk_id limit 20",
                                        UUID.class,
                                        builds,
                                        Arrays.toString(vector));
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
                            db.queryForMap(
                                    "select id,code,revision,model_revision as"
                                        + " \"modelRevision\",dimensions from model_profile where"
                                        + " id=?",
                                    input.profileId);
                    var reranker =
                            input.rerankProfileId == null
                                    ? Map.of()
                                    : db.queryForMap(
                                            "select id,code,revision,model_revision as"
                                                    + " \"modelRevision\" from model_profile where"
                                                    + " id=?",
                                            input.rerankProfileId);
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
                    return db.queryForObject(
                            "insert into"
                                + " retrieval_experiment(farm_id,actor,profile_id,build_ids,report)"
                                + " values(?,?,?,?,?::jsonb) returning id",
                            UUID.class,
                            farm,
                            u.id(),
                            input.profileId,
                            builds,
                            payload);
                });
    }
}
