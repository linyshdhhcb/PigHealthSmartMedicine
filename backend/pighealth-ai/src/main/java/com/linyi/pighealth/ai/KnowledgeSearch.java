package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import dev.docindex.rag.Bm25;
import dev.docindex.rag.ChunkStrategy;
import dev.docindex.rag.Passage;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class KnowledgeSearch {
    public record Reader(UUID session, UUID account, UUID farm, long context, boolean publicOnly) {
        static Reader of(Access.User u, boolean publicOnly) {
            return new Reader(u.sessionId(), u.id(), u.spaceId(), u.contextVersion(), publicOnly);
        }

        UUID modelFarm() {
            return publicOnly ? null : farm;
        }
    }

    public record Query(
            String query, boolean publicOnly, UUID embeddingProfileId, UUID rerankProfileId) {}

    public record Source(
            UUID sourceId,
            UUID buildId,
            UUID revisionId,
            UUID chunkId,
            String title,
            int revision,
            int ordinal,
            String ranges,
            String retrieval) {
        Source matched(List<UUID> lexical, List<UUID> vector) {
            String channel =
                    vector.contains(chunkId)
                            ? (lexical.contains(chunkId) ? "BOTH" : "VECTOR")
                            : "BM25";
            return new Source(
                    sourceId,
                    buildId,
                    revisionId,
                    chunkId,
                    title,
                    revision,
                    ordinal,
                    ranges,
                    channel);
        }
    }

    public record Hit(String body, List<Source> sources) {}

    public record Result(List<Hit> hits, List<String> warnings) {}

    record Chunk(Source source, String body, String input, UUID embedding) {}

    private final JdbcTemplate db;
    private final ModelRegistry models;

    KnowledgeSearch(JdbcTemplate db, ModelRegistry models) {
        this.db = db;
        this.models = models;
    }

    private static final String ALLOWED = "readable_knowledge(?,?,?,?,?)";

    private List<Chunk> candidates(Reader r) {
        return db.query(
                """
                select p.source_id,p.build_id,p.revision_id,c.id,p.title,p.revision,c.ordinal,c.source_ranges::text,
                c.body,c.embedding_input,b.embedding_profile_id
                from readable_knowledge(?,?,?,?,?) p join index_build b on b.id=p.build_id
                join knowledge_chunk c on c.revision_id=p.revision_id order by p.source_id,c.ordinal
                """,
                (row, i) ->
                        new Chunk(
                                new Source(
                                        row.getObject(1, UUID.class),
                                        row.getObject(2, UUID.class),
                                        row.getObject(3, UUID.class),
                                        row.getObject(4, UUID.class),
                                        row.getString(5),
                                        row.getInt(6),
                                        row.getInt(7),
                                        row.getString(8),
                                        null),
                                row.getString(9),
                                row.getString(10),
                                row.getObject(11, UUID.class)),
                r.session,
                r.account,
                r.farm,
                r.context,
                r.publicOnly);
    }

    void check(Reader r, List<Hit> hits) {
        require(
                Boolean.TRUE.equals(
                        db.queryForObject(
                                "select exists(select from knowledge_reader(?,?,?,?))",
                                Boolean.class,
                                r.session,
                                r.account,
                                r.farm,
                                r.context)),
                403,
                "ACCESS_CHANGED");
        var ids =
                hits.stream()
                        .flatMap(h -> h.sources.stream())
                        .map(Source::buildId)
                        .distinct()
                        .toArray(UUID[]::new);
        if (ids.length == 0) return;
        int count =
                db.queryForObject(
                        "select count(*) from " + ALLOWED + " where build_id=any(?::uuid[])",
                        Integer.class,
                        r.session,
                        r.account,
                        r.farm,
                        r.context,
                        r.publicOnly,
                        ids);
        require(count == ids.length, 409, "EVIDENCE_CHANGED");
    }

    private List<UUID> nearest(Reader r, UUID model, boolean clinical, String query) {
        float[] vector = models.searchVector(model, r.modelFarm(), clinical, query);
        return db.queryForList(
                """
                select e.chunk_id from readable_knowledge(?,?,?,?,?) p join index_build b on b.id=p.build_id
                join chunk_embedding e on e.build_id=p.build_id
                where b.embedding_profile_id=? and b.dimensions=?
                order by e.embedding <=> ?::vector,e.chunk_id limit 20
                """,
                UUID.class,
                r.session,
                r.account,
                r.farm,
                r.context,
                r.publicOnly,
                model,
                vector.length,
                Arrays.toString(vector));
    }

    private static void fuse(Map<UUID, Double> scores, List<UUID> order) {
        for (int i = 0; i < order.size(); i++)
            scores.merge(order.get(i), 1.0 / (61 + i), Double::sum);
    }

    private static List<Hit> diversify(List<Hit> ranked) {
        var counts = new HashMap<UUID, Integer>();
        var out = new ArrayList<Hit>();
        for (var h : ranked) {
            UUID id = h.sources.getFirst().sourceId;
            if (counts.merge(id, 1, Integer::sum) <= 2) out.add(h);
            if (out.size() == 5) break;
        }
        return List.copyOf(out);
    }

    static List<UUID> lexical(List<Chunk> chunks, String query) {
        var passages =
                chunks.stream()
                        .map(
                                c ->
                                        new Passage(
                                                c.source.chunkId,
                                                c.source.sourceId.toString(),
                                                c.source.revision,
                                                new ChunkStrategy.Span(0, c.input.length()),
                                                c.input))
                        .toList();
        return new Bm25(passages)
                .retrieve(query, 20).stream()
                        .filter(m -> m.similarity() > 0)
                        .map(m -> m.id())
                        .toList();
    }

    private static List<Hit> pool(List<Chunk> chunks, List<UUID> lexical, List<UUID> vector) {
        var scores = new HashMap<UUID, Double>();
        fuse(scores, lexical);
        fuse(scores, vector);
        var byId = chunks.stream().collect(Collectors.toMap(c -> c.source.chunkId, c -> c));
        var unique = new LinkedHashMap<String, Hit>();
        scores.keySet().stream()
                .sorted(
                        Comparator.<UUID>comparingDouble(scores::get)
                                .reversed()
                                .thenComparing(id -> id))
                .map(byId::get)
                .filter(Objects::nonNull)
                .forEach(
                        c -> {
                            String key = c.body.strip().replaceAll("\\s+", " ");
                            unique.computeIfAbsent(key, k -> new Hit(c.body, new ArrayList<>()))
                                    .sources
                                    .add(c.source.matched(lexical, vector));
                        });
        return unique.values().stream().limit(12).toList();
    }

    static List<Hit> compare(List<Chunk> chunks, List<UUID> lexical, List<UUID> vector) {
        return diversify(pool(chunks, lexical, vector));
    }

    public Result search(Reader reader, Query input) {
        return search(reader, input, false, () -> {});
    }

    Result search(Reader reader, Query input, boolean clinical, Runnable beforeCall) {
        String query = field(input.query(), 2048);
        require(reader.publicOnly == input.publicOnly(), 403, "MODEL_SCOPE");
        check(reader, List.of());
        var chunks = candidates(reader);
        if (chunks.isEmpty()) return new Result(List.of(), List.of());
        var warnings = new ArrayList<String>();
        var lexical = lexical(chunks, query);
        List<UUID> vector = List.of();
        UUID embed = input.embeddingProfileId();
        if (embed != null) {
            if (chunks.stream().noneMatch(c -> embed.equals(c.embedding)))
                warnings.add("NO_MATCHING_INDEX");
            else {
                beforeCall.run();
                check(reader, List.of());
                try {
                    vector = nearest(reader, embed, clinical, query);
                    if (chunks.stream().anyMatch(c -> !embed.equals(c.embedding)))
                        warnings.add("PARTIAL_INDEX");
                } catch (ApiError ex) {
                    if ("ACCESS_CHANGED".equals(ex.getMessage())) throw ex;
                    warnings.add("EMBEDDING_UNAVAILABLE");
                }
            }
        }
        List<Hit> pool = pool(chunks, lexical, vector);
        if (input.rerankProfileId() != null && !pool.isEmpty()) {
            beforeCall.run();
            check(reader, pool);
            try {
                var rank =
                        models.rerank(
                                input.rerankProfileId(),
                                reader.modelFarm(),
                                clinical,
                                query,
                                pool.stream().map(Hit::body).toList());
                var original = pool;
                pool = rank.stream().map(m -> original.get(m.index())).toList();
            } catch (ApiError ex) {
                warnings.add("RERANK_UNAVAILABLE");
            }
        }
        var selected = diversify(pool);
        check(reader, selected);
        return new Result(selected, List.copyOf(warnings));
    }
}
