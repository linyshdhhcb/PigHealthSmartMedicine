package com.linyi.pighealth.knowledge;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.knowledge.dto.PublicationRequests.Change;
import com.linyi.pighealth.knowledge.dto.PublicationRequests.Probe;
import com.linyi.pighealth.knowledge.mapper.PublicationsMapper;
import com.linyi.pighealth.knowledge.service.KnowledgeService;
import com.linyi.pighealth.knowledge.service.Publications;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KnowledgePublicationExpiryTest {
    private final UUID farm = UUID.randomUUID(), source = UUID.randomUUID(), revision = UUID.randomUUID();
    private final UUID review = UUID.randomUUID(), current = UUID.randomUUID(), next = UUID.randomUUID();
    private final Access.User manager = new Access.User(UUID.randomUUID(), UUID.randomUUID(),
            "fixture", false, farm, 1L, null);
    private final PublicationsMapper mapper = mock(PublicationsMapper.class);
    private final Access access = mock(Access.class);
    private final KnowledgeService knowledge = mock(KnowledgeService.class);
    private final Publications publications = new Publications(knowledge, access, mapper, new ObjectMapper(), null, null);
    private final Change change = new Change(revision, next, current, "reviewed", false);

    @BeforeEach
    void authorize() {
        when(knowledge.manager(farm, true)).thenReturn(manager);
        when(access.command(eq(manager), eq(farm), any(), nullable(String.class), any()))
                .thenAnswer(call -> call.<Supplier<UUID>>getArgument(4).get());
        when(access.version()).thenReturn(3L);
    }

    private List<Map<String, Object>> snapshot(boolean current) {
        return List.of(Map.of("source_id", source, "row_version", 3L, "review_id", review,
                "within_validity", current));
    }

    @Test
    void expiryWhileWaitingForLocksStopsProbeBeforeAnyBuildOrEmbedding() {
        when(mapper.findReviewSnapshot(farm, revision)).thenReturn(snapshot(true));
        when(mapper.lockSource(source)).thenReturn(List.of(Map.of("id", source)));
        when(mapper.lockRevision(revision)).thenReturn(List.of(Map.of("id", revision)));
        when(mapper.findReviewedSnapshot(farm, revision)).thenReturn(snapshot(false));
        var probe = new Probe(revision, "sample", 0, UUID.randomUUID());
        assertThatThrownBy(() -> publications.test(farm, probe))
                .isInstanceOf(ApiError.class).hasMessage("INVALID_TRANSITION");
        verify(mapper, never()).findVerifiedChunks(any());
        verify(mapper, never()).insertBuild(any(), any(), any(), any(), anyInt(), any(), any());
    }

    private void prepare(String action, boolean valid) {
        when(mapper.lockSourceEpoch(source, farm)).thenReturn(List.of(Map.of("visibility_epoch", 3L)));
        when(mapper.lockRevisionStatus(revision, source)).thenReturn(List.of(Map.of(
                "status", action.equals("reindex") || action.equals("withdraw") ? "PUBLISHED" : "APPROVED")));
        when(mapper.findActiveBuild(source)).thenReturn(List.of(current));
        when(mapper.findPublishReview(farm, revision)).thenReturn(snapshot(valid));
        when(mapper.findPassedBuild(source, revision, review, next)).thenReturn(List.of(Map.of("id", next)));
        when(mapper.isHistorical(revision)).thenReturn(action.equals("rollback"));
        when(mapper.upsertPublication(source, revision, next, manager.id())).thenReturn(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"publish", "rollback", "reindex"})
    void expiredAfterProbeLeavesExistingPublicationUntouched(String action) {
        prepare(action, false);
        assertThatThrownBy(() -> publications.change(farm, source, action, change))
                .isInstanceOf(ApiError.class).hasMessage("INVALID_TRANSITION");
        verify(mapper, never()).archivePublished(any());
        verify(mapper, never()).markPublished(any());
        verify(mapper, never()).upsertPublication(any(), any(), any(), any());
        verify(mapper, never()).incrementVisibility(any());
        verify(mapper, never()).insertPublicationEvent(any(), any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"publish", "rollback", "reindex"})
    void validCandidateCanReplaceCurrentBuild(String action) {
        prepare(action, true);
        publications.change(farm, source, action, change);
        verify(mapper).upsertPublication(source, revision, next, manager.id());
        verify(mapper).incrementVisibility(source);
    }

    @Test
    void crossingMidnightAtTheFinalWriteAbortsTheTransaction() {
        prepare("publish", true);
        when(mapper.upsertPublication(source, revision, next, manager.id())).thenReturn(0);
        assertThatThrownBy(() -> publications.change(farm, source, "publish", change))
                .isInstanceOf(ApiError.class).hasMessage("INVALID_TRANSITION");
        verify(mapper, never()).incrementVisibility(any());
        verify(mapper, never()).insertPublicationEvent(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void withdrawalRemainsAvailableForExpiredPublications() {
        prepare("withdraw", false);
        publications.change(farm, source, "withdraw", change);
        verify(mapper).removeActivePublication(source);
        verify(mapper).withdrawRevision(source, revision, false);
        verify(mapper, never()).findPublishReview(any(), any());
    }

    @Test
    void eligibilityUsesTheSameInclusiveBeijingDayAsThePublishedView() throws Exception {
        var configuration = new Configuration();
        String resource = "mapper/knowledge/PublicationsMapper.xml";
        try (var xml = getClass().getResourceAsStream("/" + resource)) {
            new XMLMapperBuilder(xml, configuration, resource, configuration.getSqlFragments()).parse();
        }
        for (String name : List.of("findReviewedSnapshot", "findPublishReview", "upsertPublication")) {
            String sql = configuration.getMappedStatement(PublicationsMapper.class.getName() + "." + name)
                    .getBoundSql(Map.of()).getSql().replaceAll("\\s+", " ");
            assertThat(sql).as(name).contains("r.valid_until is null or r.valid_until >= "
                    + "(statement_timestamp() at time zone 'Asia/Shanghai')::date");
        }
    }
}
