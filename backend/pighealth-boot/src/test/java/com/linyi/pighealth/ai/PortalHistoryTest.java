package com.linyi.pighealth.ai;

import static com.linyi.pighealth.ai.vo.PortalAnswer.Mode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.dto.PortalConversationRequests.Send;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper.Conversation;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper.StoredTurn;
import com.linyi.pighealth.ai.service.ModelRegistry;
import com.linyi.pighealth.ai.service.PortalHistory;
import com.linyi.pighealth.ai.service.PublicKnowledgeAnswers;
import com.linyi.pighealth.ai.vo.PortalConversationResponses.Completed;
import com.linyi.pighealth.knowledge.service.PublicCatalog;
import com.linyi.pighealth.knowledge.service.PublicKnowledgeRetrieval;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class PortalHistoryTest {
    private final UUID owner = UUID.randomUUID(), id = UUID.randomUUID(), profile = UUID.randomUUID();
    private final Access.User user = new Access.User(owner, UUID.randomUUID(), "synthetic", true,
            UUID.randomUUID(), 1, Instant.now().plusSeconds(500));
    private final Access access = mock(Access.class);
    private final PortalHistoryMapper mapper = mock(PortalHistoryMapper.class);
    private final PublicKnowledgeRetrieval retrieval = mock(PublicKnowledgeRetrieval.class);
    private final ModelRegistry models = mock(ModelRegistry.class);
    private final List<String> deltas = new ArrayList<>(), prompts = new ArrayList<>();
    private final List<StoredTurn> turns = new ArrayList<>();
    private final Map<UUID, StoredTurn> byRequest = new HashMap<>();
    private PortalHistory history;
    private static final String LINE = "仔猪腹泻应记录开始时间。[K1]";
    private static final String NEXT = "仔猪日龄也有助于兽医了解变化。[K1]";

    @BeforeEach
    void setUp() throws Exception {
        var tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        var json = new ObjectMapper();
        var catalog = new PublicCatalog(json);
        history = new PortalHistory(mapper, access, new PublicKnowledgeAnswers(access, catalog, retrieval,
                models, json, tx), retrieval, catalog, json, tx);
        when(access.current()).thenReturn(user);
        when(mapper.create(eq(owner), anyString())).thenReturn(id);
        when(mapper.find(owner, id, false)).thenAnswer(i -> Optional.of(
                new Conversation(id, "hidden title", turns.size(), Instant.now(), turns.size())));
        when(mapper.byRequest(eq(owner), any())).thenAnswer(i -> Optional.ofNullable(byRequest.get(i.getArgument(1))));
        when(mapper.turns(eq(owner), eq(id), isNull(), anyInt())).thenAnswer(i -> turns.reversed());
        when(mapper.append(eq(owner), eq(id), anyLong(), any(), anyString(), anyString())).thenAnswer(i -> {
            assertThat((long)i.getArgument(2)).isEqualTo(turns.size());
            var turn = new StoredTurn(UUID.randomUUID(), id, turns.size() + 1, i.getArgument(4),
                    i.getArgument(5), Instant.now());
            turns.add(turn);
            byRequest.put(i.getArgument(3), turn);
            return 1;
        });
        when(retrieval.current(anyList())).thenReturn(true);
        when(models.publicChatProfile()).thenReturn(Optional.of(profile));
        when(models.chatInputLimit(profile, null, false)).thenReturn(8000);
    }

    private void provider(String... parts) {
        doAnswer(i -> {
            prompts.add(i.getArgument(1));
            Consumer<String> consumer = i.getArgument(2);
            for (String part : parts) consumer.accept(part);
            return String.join("", parts);
        }).when(models).streamPublicChat(eq(profile), anyString(), any());
    }

    private Completed ask(Send request) {
        return history.stream(request, ignored -> {}, deltas::add);
    }

    private Send first(String text) {
        return new Send(null, 0L, UUID.randomUUID(), text);
    }

    @Test
    void rehydratesOnlyCurrentPublicSourcesAcrossQuestionsAndDeduplicatesRetries() {
        provider("仔猪腹泻应记录开始时间。[K", "1]\n", NEXT);
        var request = first("PRIVATE_SYNTHETIC 仔猪腹泻要记录什么？");
        var one = ask(request);
        assertThat(one.turn().answer().mode()).isEqualTo(GENERATED);
        assertThat(deltas).containsExactly(LINE, "\n" + NEXT);
        assertThat(ask(request).turn()).isEqualTo(one.turn());
        assertThatThrownBy(() -> ask(new Send(null, 0L, request.requestId(), "其他问题")))
                .hasMessage("REQUEST_CONFLICT");
        var next = ask(new Send(id, 1L, UUID.randomUUID(), "那还要注意些什么？"));
        assertThat(next.turn().answer().references().getFirst().slug()).isEqualTo("piglet-diarrhea");
        assertThat(prompts).hasSize(2);
        assertThat(prompts.getLast()).contains("仔猪腹泻", "注意").doesNotContain(
                "PRIVATE_SYNTHETIC", "hidden title", user.spaceId().toString(), LINE, "D1", owner.toString());
        assertThatThrownBy(() -> ask(new Send(id, 1L, UUID.randomUUID(), "继续"))).hasMessage("VERSION_CONFLICT");
        var third = ask(new Send(id, 2L, UUID.randomUUID(), "多西环素是什么？"));
        assertThat(prompts.getLast()).contains("多西环素").doesNotContain("仔猪腹泻");
        assertThat(third.turn().answer().mode()).isEqualTo(RETRIEVAL);
        assertThat(history.read(id, null).turns()).hasSize(3);
    }

    @Test
    void invalidPartialLineIsNeverEmittedAndFinalAnswerIsReplaced() {
        provider(LINE + "\n", "无效的业务事实[D1]\n", NEXT);
        var result = ask(first("仔猪腹泻"));
        assertThat(deltas).containsExactly(LINE);
        assertThat(result.turn().answer().mode()).isEqualTo(RETRIEVAL);
        assertThat(history.read(id, null).turns().getFirst().answer().answer()).doesNotContain("D1");
    }

    @Test
    void publicationDisappearsFromHistoryAndCannotDriveFutureQuestions() {
        var hit = new PublicPassage(UUID.randomUUID(), UUID.randomUUID(), "合成手册", 3, 0, "到槽数量要记录观察时间。");
        when(retrieval.search("到槽数量")).thenReturn(List.of(hit));
        when(retrieval.find(hit.buildId(), hit.chunkId())).thenReturn(Optional.of(hit)).thenReturn(Optional.empty());
        provider("到槽数量要记录观察时间。[K1]");
        var initial = first("到槽数量");
        assertThat(ask(initial).turn().answer().mode()).isEqualTo(GENERATED);
        assertThat(history.read(id, null).turns().getFirst().answer()).isNotNull();
        assertThat(history.read(id, null).turns().getFirst().answer()).isNull();
        assertThat(ask(initial).turn().answer()).isNull();
        assertThat(ask(new Send(id, 1L, UUID.randomUUID(), "它还有哪些注意事项？")).turn().answer().mode())
                .isEqualTo(NO_MATCH);
        assertThat(prompts).hasSize(1);
    }

    @Test
    void cancellationAndRevokedSessionNeverStorePartialTurns() {
        provider(LINE + "\n", NEXT);
        var request = first("仔猪腹泻");
        assertThatThrownBy(() -> history.stream(request, ignored -> {}, text -> history.cancel(request.requestId())))
                .hasMessage("CANCELLED");
        assertThat(turns).isEmpty();
        assertThatThrownBy(() -> history.stream(first("仔猪腹泻"), ignored -> {}, text -> {
            when(access.current()).thenThrow(new ApiError(401, "SESSION_EXPIRED"));
        })).hasMessage("SESSION_EXPIRED");
        assertThat(turns).isEmpty();
        verify(mapper, never()).create(any(), any());
    }

    @Test
    void anotherAccountCannotStartAStreamEvenWithTheCorrectVersion() {
        when(mapper.find(owner, id, false)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> ask(new Send(id, 1L, UUID.randomUUID(), "仔猪腹泻"))).hasMessage("NOT_FOUND");
        verifyNoInteractions(models, retrieval);
        verify(mapper, never()).turns(any(), any(), any(), anyInt());
    }
}
