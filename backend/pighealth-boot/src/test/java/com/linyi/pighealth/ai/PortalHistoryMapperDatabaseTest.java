package com.linyi.pighealth.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.linyi.pighealth.ai.mapper.PortalHistoryMapper;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper.Conversation;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper.StoredTurn;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "jdocindex.directory=target/mapper-contract-test-index")
@Transactional
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class PortalHistoryMapperDatabaseTest {
    private static final String ANSWER = "{\"mode\":\"NO_MATCH\",\"references\":[],\"answer\":\"没有相关资料\"}";
    @Autowired PortalHistoryMapper history;
    @Autowired JdbcTemplate db;
    private UUID owner;
    private UUID other;

    @BeforeEach
    void accounts() {
        owner = account(false);
        other = account(true);
    }

    private UUID account(boolean admin) {
        return db.queryForObject("insert into account(login_norm,admin) values(?,?) returning id",
                UUID.class, "portal" + UUID.randomUUID().toString().replace("-", ""), admin);
    }

    @Test
    void evenAnAdministratorCanReadOrChangeOnlyTheirOwnThreads() {
        UUID id = history.create(owner, "个人标题");
        UUID request = UUID.randomUUID();
        assertThat(history.append(owner, id, 0, request, "个人问题", ANSWER)).isOne();
        var saved = history.byRequest(owner, request).orElseThrow();
        assertThat(saved.id()).isNotNull().isNotEqualTo(request);
        assertThat(saved.createdAt()).isNotNull();
        assertThat(saved.answerJson()).contains("没有相关资料");
        assertThat(saved.question()).isEqualTo("个人问题");
        assertThat(saved.toString()).doesNotContain("个人问题", "没有相关资料");

        assertThat(history.list(other, 0)).isEmpty();
        assertThat(history.find(other, id, false)).isEmpty();
        assertThat(history.find(other, id, true)).isEmpty();
        assertThat(history.turns(other, id, null, 20)).isEmpty();
        assertThat(history.byRequest(other, request)).isEmpty();
        assertThat(history.rename(other, id, 1, "他人标题")).isZero();
        assertThat(history.append(other, id, 1, UUID.randomUUID(), "他人问题", ANSWER)).isZero();
        assertThat(history.remove(other, id, 1)).isZero();
        assertThat(history.find(owner, id, true).orElseThrow().title()).isEqualTo("个人标题");
        assertThat(history.turns(owner, id, null, 20)).containsExactly(saved);

        UUID second = history.create(other, "独立会话");
        assertThat(history.append(other, second, 0, request, "另一个账号的请求", ANSWER)).isOne();
        assertThat(history.byRequest(other, request).orElseThrow().conversationId()).isEqualTo(second);
        assertThat(history.remove(owner, id, 1)).isOne();
        assertThat(history.find(owner, id, false)).isEmpty();
        assertThat(history.byRequest(owner, request)).isEmpty();
        assertThat(history.turns(owner, id, null, 20)).isEmpty();
        assertThat(history.turns(other, second, null, 20)).hasSize(1);
    }

    @Test
    void staleWritesAndAccountWideRetriesDoNotAdvanceTheCounter() {
        UUID id = history.create(owner, "原题");
        UUID request = UUID.randomUUID();
        assertThat(history.rename(owner, id, 0, "新标题")).isOne();
        assertThat(history.append(owner, id, 0, request, "过期请求", ANSWER)).isZero();
        assertThat(history.append(owner, id, 1, request, "问题一", ANSWER)).isOne();
        assertThat(history.append(owner, id, 2, request, "重试", ANSWER)).isZero();
        assertThat(history.rename(owner, id, 1, "过期标题")).isZero();
        assertThat(history.remove(owner, id, 1)).isZero();
        Conversation current = history.find(owner, id, false).orElseThrow();
        assertThat(current.title()).isEqualTo("新标题");
        assertThat(current.updatedAt()).isNotNull();
        assertThat(current.version()).isEqualTo(2);
        assertThat(current.turnCount()).isOne();

        UUID next = history.create(owner, "另一会话");
        assertThat(history.append(owner, next, 0, request, "重复请求", ANSWER)).isZero();
        assertThat(history.find(owner, next, false).orElseThrow().version()).isZero();
        assertThat(history.byRequest(owner, request).orElseThrow().question()).isEqualTo("问题一");
        assertThat(history.append(owner, id, 2, UUID.randomUUID(), "问题二", ANSWER)).isOne();
        assertThat(history.append(owner, id, 3, UUID.randomUUID(), "问题三", ANSWER)).isOne();
        assertThat(history.turns(owner, id, null, 2)).extracting(StoredTurn::sequence).containsExactly(3, 2);
        assertThat(history.turns(owner, id, 2, 2)).extracting(StoredTurn::sequence).containsExactly(1);
    }

    @Test
    void paginatesOnlyTheOwnerAndDocumentsEveryNewColumn() {
        for (int i = 0; i < 21; i++) history.create(owner, "会话" + i);
        history.create(other, "其他账号");
        var page = history.list(owner, 0);
        assertThat(page).hasSize(20);
        assertThat(history.list(owner, 20)).hasSize(1).doesNotContainAnyElementsOf(page);
        assertThat(history.list(owner, 21)).isEmpty();
        assertThat(db.queryForObject("""
                select count(*) from pg_attribute a
                where a.attrelid in ('public.portal_conversation'::regclass,'public.portal_turn'::regclass)
                  and a.attnum>0 and not a.attisdropped
                  and obj_description(a.attrelid,'pg_class') ~ '[一-龥]'
                  and col_description(a.attrelid,a.attnum) ~ '[一-龥]'
                """, Integer.class)).isEqualTo(15);
    }
}
