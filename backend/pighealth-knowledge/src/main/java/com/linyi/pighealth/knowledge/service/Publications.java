package com.linyi.pighealth.knowledge.service;

import com.linyi.pighealth.knowledge.dto.PublicationRequests.Change;
import com.linyi.pighealth.knowledge.dto.PublicationRequests.Probe;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.beans.factory.ObjectProvider;
import com.linyi.pighealth.knowledge.mapper.PublicationsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class Publications {


    private final KnowledgeService library;
    private final Access access;
    private final PublicationsMapper persistence;
    private final ObjectMapper mapper;
    private final ProbeRanking ranking;
    private final ObjectProvider<KnowledgeModels> models;

    public Publications(
            KnowledgeService library,
            Access access,
            PublicationsMapper persistence,
            ObjectMapper mapper,
            ObjectProvider<KnowledgeModels> models, ProbeRanking ranking) {
        this.ranking = ranking;
        this.library = library;
        this.access = access;
        this.persistence = persistence;
        this.mapper = mapper;
        this.models = models;
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    private Map<String, Object> validReview(List<Map<String, Object>> rows) {
        var review = oneRows(rows);
        require(Boolean.TRUE.equals(review.get("within_validity")), 409, "INVALID_TRANSITION");
        return review;
    }

    public Object history(UUID farm, UUID source) {
        library.manager(farm, false);
        return persistence.findHistory(source, farm);
    }

    public Object test(UUID farm, Probe input) {
        var actor = library.manager(farm, true);
        String query = field(input.query(), 240);
        if (input.revisionId() == null) return live(farm, query, true);
        UUID build =
                access.command(
                        actor,
                        farm,
                        input,
                        null,
                        () -> {
                            var snapshot = oneRows(persistence.findReviewSnapshot(farm, input.revisionId()));
                            UUID source = (UUID) snapshot.get("source_id");
                            oneRows(persistence.lockSource(source));
                            oneRows(persistence.lockRevision(input.revisionId()));
                            snapshot = validReview(persistence.findReviewedSnapshot(farm, input.revisionId()));
                            require(
                                    (long) snapshot.get("row_version") == access.version(),
                                    412,
                                    "VERSION_MISMATCH");
                            var chunks =
                                    persistence.findVerifiedChunks(input.revisionId());
                            int count =
                                    persistence.countManifestChunks(input.revisionId());
                            require(count > 0 && chunks.size() == count, 409, "BUILD_INVALID");
                            require(
                                    input.expectedOrdinal() != null
                                            && input.expectedOrdinal() >= 0
                                            && input.expectedOrdinal() < count,
                                    422,
                                    "INVALID_ORDINAL");
                            UUID profile = input.embeddingProfileId();
                            UUID id =
                                    persistence.insertBuild(source, input.revisionId(), (UUID) snapshot.get("review_id"), profile == null ? "keyword-v1" : "hybrid-v1", count, actor.id(), profile);
                            String vector =
                                    profile == null
                                            ? null
                                            : index(
                                                    farm,
                                                    id,
                                                    profile,
                                                    input.revisionId(),
                                                    query,
                                                    chunks);
                            var matches =
                                    persistence.findProbeMatches(query, vector, id, input.revisionId());
                            boolean passed =
                                    matches.stream()
                                            .anyMatch(
                                                    m ->
                                                            input.expectedOrdinal()
                                                                            .equals(
                                                                                    m.get(
                                                                                            "ordinal"))
                                                                    && ((boolean) m.get("literal")
                                                                            || m.get("similarity")
                                                                                            instanceof
                                                                                            Number n
                                                                                    && n
                                                                                                    .doubleValue()
                                                                                            > 0.0));
                            var comparison = ranking.compare(query, source, id, input.expectedOrdinal(), profile,
                                    persistence.findComparisonCorpus(farm, input.revisionId(), id, vector));
                            persistence.insertProbe(id, actor.id(), query, input.expectedOrdinal(),
                                    mapper.valueToTree(matches).toString(), mapper.valueToTree(comparison).toString(), passed);
                            persistence.setBuildStatus(passed ? "PASSED" : "FAILED", id);
                            return id;
                        });
        return oneRows(persistence.findProbeResult(build));
    }

    private String index(
            UUID farm,
            UUID id,
            UUID profile,
            UUID revision,
            String query,
            List<Map<String, Object>> chunks) {
        var client = models.getIfAvailable();
        require(client != null && client.available(profile, farm), 409, "PROFILE_DISABLED");
        var q = client.embed(profile, farm, List.of(query)).getFirst();
        persistence.setDimensions(q.length, id);
        for (int start = 0; start < chunks.size(); start += 16) {
            var part = chunks.subList(start, Math.min(start + 16, chunks.size()));
            var vectors =
                    client.embed(
                            profile,
                            farm,
                            part.stream().map(r -> (String) r.get("embedding_input")).toList());
            require(vectors.size() == part.size(), 409, "BUILD_INVALID");
            for (int i = 0; i < part.size(); i++) {
                require(vectors.get(i).length == q.length, 409, "BUILD_INVALID");
                persistence.insertEmbedding(id, revision, (UUID) part.get(i).get("id"), Arrays.toString(vectors.get(i)));
            }
        }
        return Arrays.toString(q);
    }

    public Object live(UUID farm, String query, boolean managerTest) {
        var actor = managerTest ? library.manager(farm, false) : access.farm(farm, false).user();
        return persistence.findLiveMatches(farm, managerTest, actor.id(), field(query, 240));
    }

    public UUID change(UUID farm, UUID source, String action, Change input) {
        var actor = library.manager(farm, true);
        return access.command(
                actor,
                farm,
                input,
                field(input.reason(), 240),
                () -> {
                    var s =
                            oneRows(persistence.lockSourceEpoch(source, farm));
                    require(
                            (long) s.get("visibility_epoch") == access.version(),
                            412,
                            "VERSION_MISMATCH");
                    var r =
                            oneRows(persistence.lockRevisionStatus(input.revisionId(), source));
                    UUID old =
                            persistence.findActiveBuild(source)
                                    .stream()
                                    .findFirst()
                                    .orElse(null);
                    require(
                            Objects.equals(old, input.expectedActiveBuildId()),
                            409,
                            "PUBLICATION_CHANGED");
                    String event = action.toUpperCase(Locale.ROOT);
                    UUID next;
                    if (action.equals("withdraw")) {
                        require(
                                Set.of("ARCHIVED", "PUBLISHED").contains(r.get("status")),
                                409,
                                "INVALID_TRANSITION");
                        boolean remove = input.wholeSource() || r.get("status").equals("PUBLISHED");
                        next = remove ? null : old;
                        if (remove)
                            persistence.removeActivePublication(source);
                        if (input.wholeSource()) event = "WITHDRAW_SOURCE";
                        persistence.withdrawRevision(source, input.revisionId(), input.wholeSource());
                    } else {
                        boolean rebuild = action.equals("reindex");
                        require(
                                (rebuild ? "PUBLISHED" : "APPROVED").equals(r.get("status")),
                                409,
                                "INVALID_TRANSITION");
                        if (rebuild)
                            require(
                                    old != null
                                            && !old.equals(input.buildId())
                                            && !input.wholeSource(),
                                    409,
                                    "INVALID_TRANSITION");
                        var reviewed = validReview(persistence.findPublishReview(farm, input.revisionId()));
                        var b =
                                oneRows(persistence.findPassedBuild(source, input.revisionId(), (UUID) reviewed.get("review_id"), input.buildId()));
                        if (b.get("embedding_profile_id") instanceof UUID profile)
                            require(
                                    models.getObject().available(profile, farm),
                                    409,
                                    "PROFILE_DISABLED");
                        next = input.buildId();
                        if (!rebuild) {
                            boolean historical =
                                    persistence.isHistorical(input.revisionId());
                            require(
                                    historical == action.equals("rollback"),
                                    409,
                                    "INVALID_TRANSITION");
                            persistence.archivePublished(source);
                            persistence.markPublished(input.revisionId());
                        }
                        // If the Beijing date changed, roll back the preceding archive and publish steps.
                        require(persistence.upsertPublication(source, input.revisionId(), next, actor.id()) == 1,
                                409, "INVALID_TRANSITION");
                    }
                    persistence.incrementVisibility(source);
                    return persistence.insertPublicationEvent(source, input.revisionId(), old, next, event, actor.id(), input.reason());
                });
    }
}
