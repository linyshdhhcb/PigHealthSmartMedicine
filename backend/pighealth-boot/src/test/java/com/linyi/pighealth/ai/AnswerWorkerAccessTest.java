package com.linyi.pighealth.ai;

import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.mapper.AnswerWorkerMapper;
import com.linyi.pighealth.ai.mapper.KnowledgeSearchMapper;
import com.linyi.pighealth.ai.service.BusinessFacts;
import com.linyi.pighealth.ai.service.KnowledgeSearch;
import com.linyi.pighealth.ai.service.ModelRegistry;
import com.linyi.pighealth.ai.worker.AnswerWorker;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class AnswerWorkerAccessTest {
    enum Scenario { VISIBLE, REVOKED_SESSION, NO_PUBLICATION, REPLACED_BUILD, HIDDEN_HISTORY,
        CONFLICT, CLARIFY_SCOPE, CLARIFY_TIME, CLARIFY_OBJECT, INSUFFICIENT, FOREIGN_EVIDENCE }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void onlyStillAuthorizedEvidenceAndHistoryCanBeCommitted(Scenario scenario) {
        var jobs = mock(AnswerWorkerMapper.class);
        var sources = mock(KnowledgeSearchMapper.class);
        var models = mock(ModelRegistry.class);
        var transaction = new TransactionTemplate(mock(PlatformTransactionManager.class));
        var worker = new AnswerWorker(jobs, transaction, new KnowledgeSearch(sources, models),
                models, new ObjectMapper(), mock(BusinessFacts.class));
        ReflectionTestUtils.setField(worker, "rewriteEnabled", true);
        UUID session = UUID.randomUUID(), farm = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID conversation = UUID.randomUUID(), message = UUID.randomUUID(), run = UUID.randomUUID();
        UUID build = UUID.randomUUID(), revision = UUID.randomUUID(), chunk = UUID.randomUUID();
        UUID chat = UUID.randomUUID();
        when(jobs.claimRun()).thenReturn(List.of(Map.of(
                "run_id", run, "message_id", message, "conversation_id", conversation,
                "session_id", session, "farm_id", farm, "owner_id", owner, "context_epoch", 7L,
                "public_only", false, "body", "sample", "chat_id", chat)));
        when(jobs.isRunning(run)).thenReturn(true);
        when(jobs.lockRunning(run)).thenReturn(List.of(run));
        var returned = new AtomicBoolean();
        when(jobs.findVisibleHistory(conversation, session, owner, farm, 7L)).thenAnswer(call ->
                returned.get() && scenario == Scenario.HIDDEN_HISTORY ? List.of() : List.of("earlier"));
        when(sources.hasReader(session, owner, farm, 7L)).thenReturn(scenario != Scenario.REVOKED_SESSION);
        if (scenario != Scenario.NO_PUBLICATION) {
            when(sources.findCandidates(session, owner, farm, 7L, false)).thenReturn(List.of(Map.of(
                    "source_id", UUID.randomUUID(), "build_id", build, "revision_id", revision,
                    "id", chunk, "revision", 1, "ordinal", 0, "title", "fixture",
                    "body", "sample evidence", "embedding_input", "sample evidence", "ranges", "[]")));
        }
        when(sources.countVisibleBuilds(session, owner, farm, 7L, false, new UUID[]{build}))
                .thenAnswer(call -> returned.get() && scenario == Scenario.REPLACED_BUILD ? 0 : 1);
        when(models.rewrite(eq(chat), eq(farm), anyString())).thenReturn("sample");
        when(models.chatInputLimit(chat, farm, false)).thenReturn(4096);
        when(models.chat(eq(chat), eq(farm), eq(false), anyString())).thenAnswer(call -> {
            returned.set(true);
            String prompt = call.getArgument(3);
            org.assertj.core.api.Assertions.assertThat(prompt)
                    .contains("sample evidence").doesNotContain("other-farm-material");
            return switch (scenario) {
                case CONFLICT, CLARIFY_SCOPE, CLARIFY_TIME, CLARIFY_OBJECT, INSUFFICIENT -> scenario.name();
                case FOREIGN_EVIDENCE -> "not among authorized citations [K2]";
                default -> "summary [K1]";
            };
        });

        worker.tick();

        String refusal = switch (scenario) {
            case CLARIFY_OBJECT, CLARIFY_SCOPE, CLARIFY_TIME -> scenario.name();
            case CONFLICT -> "EVIDENCE_CONFLICT";
            case INSUFFICIENT -> "INSUFFICIENT_EVIDENCE";
            case FOREIGN_EVIDENCE -> "INVALID_EVIDENCE";
            default -> null;
        };
        if (refusal != null) {
            verify(jobs).insertCitation(message, "K1", revision, build, chunk, "BM25");
            verify(jobs, never()).insertCitation(eq(message), eq("K2"), any(), any(), any(), any());
            verify(jobs).updateMessage(null, message);
            verify(jobs).completeRun("REFUSED", refusal, "[]", run);
            verify(jobs, never()).completeRun(eq("COMPLETED"), any(), any(), any());
            return;
        }
        if (scenario == Scenario.VISIBLE) {
            verify(jobs).insertCitation(message, "K1", revision, build, chunk, "BM25");
            verify(jobs).updateMessage("summary [K1]", message);
            verify(jobs).completeRun("COMPLETED", null, "[]", run);
            return;
        }
        verify(jobs, never()).insertCitation(any(), any(), any(), any(), any(), any());
        if (scenario == Scenario.NO_PUBLICATION) {
            verify(models, never()).chat(any(), any(), anyBoolean(), any());
            verify(jobs).completeRun("REFUSED", "INSUFFICIENT_EVIDENCE", "[]", run);
            return;
        }
        if (scenario == Scenario.REVOKED_SESSION) verifyNoInteractions(models);
        else verify(models).chat(eq(chat), eq(farm), eq(false), anyString());
        verify(jobs, never()).updateMessage(any(), any());
        verify(jobs, never()).completeRun(any(), any(), any(), any());
        verify(jobs).markFailed(scenario == Scenario.REPLACED_BUILD ? "EVIDENCE_CHANGED" : "ACCESS_CHANGED", run);
    }
}
