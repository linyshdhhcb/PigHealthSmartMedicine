package com.linyi.pighealth.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import com.linyi.pighealth.knowledge.service.PublicKnowledgeRetrieval;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "jdocindex.directory=target/public-retrieval-test-index")
@Transactional
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class PublicKnowledgeRetrievalDatabaseTest {
    @Autowired PublicKnowledgeRetrieval retrieval;
    @Autowired JdbcTemplate db;
    private final String token = "fixture" + UUID.randomUUID().toString().replace("-", "");
    private UUID author, reviewer, farm, grant;

    @BeforeEach
    void reviewers() {
        author = id("insert into account(login_norm) values(?) returning id", "a" + token);
        reviewer = id("insert into account(login_norm) values(?) returning id", "r" + token);
        farm = id("""
                insert into farm(code,name,timezone,status)
                values(?,'合成测试场','Asia/Shanghai','ACTIVE') returning id
                """, token.substring(0, 30));
        UUID member = id("insert into membership(farm_id,account_id,status) values(?,?,'ACTIVE') returning id",
                farm, reviewer);
        grant = id("""
                insert into role_grant(farm_id,membership_id,role,granted_by,vet_verified_at)
                values(?,?,'VET',?,now()) returning id
                """, farm, member, author);
    }

    @Test
    void restrictsBothSearchAndDirectAccessBeforeRanking() {
        var visible = publish(null, "ALL", "公开值班表", true);
        var restricted = publish(null, "VET", "仅限兽医", true);
        var privateDoc = publish(farm, "ALL", "场内值班表", true);
        var invalid = publish(null, "ALL", "缺少原文证据", false);
        var draft = publish(null, "ALL", "未发布", true);
        db.update("update document_revision set status='IN_REVIEW' where id=?", draft.revision());
        var revoked = publish(null, "ALL", "撤销复核", true);
        db.update("update review_assignment set revoked_at=now() where revision_id=?", revoked.revision());
        var expired = publish(null, "ALL", "已过期", true);
        setValidity(expired, -1);
        setValidity(visible, 0);
        // Review deadlines only govern the review itself, not publication validity.
        db.update("update review_assignment set expires_at=now()-interval '1 day' where revision_id=?", visible.revision());

        assertThat(retrieval.search("请问 " + token + " 有哪些资料？")).containsExactly(visible.hit());
        assertThat(retrieval.find(visible.hit().buildId(), visible.hit().chunkId())).contains(visible.hit());
        assertThat(retrieval.current(List.of(visible.hit()))).isTrue();
        for (var other : List.of(restricted, privateDoc, invalid, draft, revoked, expired)) {
            assertThat(retrieval.find(other.hit().buildId(), other.hit().chunkId())).isEmpty();
            assertThat(retrieval.find(visible.hit().buildId(), other.hit().chunkId())).isEmpty();
            assertThat(retrieval.current(List.of(visible.hit(), other.hit()))).isFalse();
        }
    }

    @Test
    void invalidatesOldCitationsWhenBuildChangesOrPublicationIsWithdrawn() {
        var first = publish(null, "ALL", "交班清单", true);
        var hit = first.hit();
        var hits = retrieval.search(token);
        assertThat(hits).containsExactly(hit);
        UUID next = id("""
                insert into index_build(source_id,revision_id,review_id,generation,profile,expected_count,status,created_by)
                select source_id,revision_id,review_id,generation+1,profile,expected_count,status,created_by
                from index_build where id=? returning id
                """, hit.buildId());
        db.update("update active_publication set build_id=? where build_id=?", next, hit.buildId());
        assertThat(retrieval.current(hits)).isFalse();
        assertThat(retrieval.find(hit.buildId(), hit.chunkId())).isEmpty();
        var updated = retrieval.search(token);
        assertThat(updated).extracting(PublicPassage::buildId).containsExactly(next);
        assertThat(retrieval.current(updated)).isTrue();
        db.update("delete from active_publication where build_id=?", next);
        assertThat(retrieval.current(updated)).isFalse();
        assertThat(retrieval.find(next, hit.chunkId())).isEmpty();
        assertThat(retrieval.search(token)).isEmpty();
    }

    private void setValidity(Document doc, int days) {
        db.update("""
                update document_revision set valid_until=(statement_timestamp() at time zone 'Asia/Shanghai')::date+?
                where id=?
                """, days, doc.revision());
    }

    private record Document(UUID revision, PublicPassage hit) {}

    private UUID id(String sql, Object... args) {
        return db.queryForObject(sql, UUID.class, args);
    }

    private Document publish(UUID scope, String audience, String label, boolean verified) {
        String body = token + " " + label;
        UUID base = id("""
                insert into knowledge_base(farm_id,code,title,audience,created_by)
                values(?,?,'合成测试资料',?,?) returning id
                """, scope, UUID.randomUUID().toString().substring(0, 20), audience, author);
        UUID source = id("insert into knowledge_source(farm_id,base_id,source_key) values(?,?,'qa') returning id",
                scope, base);
        UUID file = UUID.randomUUID();
        db.update("""
                insert into knowledge_file(id,farm_id,owner_id,digest,size_bytes,extension)
                values(?,?,?,'fixture',1,'txt')
                """, file, scope, author);
        UUID revision = id("""
                insert into document_revision(farm_id,source_id,revision,title,original_file_id,content_digest,
                  extraction_profile,submitted_by,status) values(?,?,1,?,?,'fixture','test',?,'PUBLISHED') returning id
                """, scope, source, label, file, author);
        UUID job = id("""
                insert into index_job(farm_id,revision_id,state,stage) values(?,?,'SUCCEEDED','REVIEW') returning id
                """, scope, revision);
        db.update("""
                insert into document_artifact(revision_id,job_id,markdown,report,manifest,report_digest)
                values(?,?,?,'{}',jsonb_build_object('chunks',jsonb_build_array(jsonb_build_object(
                  'textSha256',encode(sha256(convert_to(?,'UTF8')),'hex')))),'fixture')
                """, revision, job, body, verified ? body : "其他内容");
        UUID chunk = id("""
                insert into knowledge_chunk(revision_id,ordinal,upstream_chunk_id,kind,heading_path,body,
                   embedding_input,input_digest,source_ranges,estimated_tokens)
                values(?,0,'qa','TEXT','[]',?,'internal only','fixture','[]',1) returning id
                """, revision, body);
        UUID assignment = id("""
                insert into review_assignment(farm_id,revision_id,reviewer_id,grant_id,assigned_by,expires_at,
                   audience,report_digest,manifest_digest)
                select farm_id,revision_id,?,?,submitted_by,now()+interval '1 day',audience,report_digest,manifest_digest
                from review_snapshot where revision_id=? returning id
                """, reviewer, grant, revision);
        UUID review = id("""
                insert into document_review(assignment_id,revision_id,decision,reason)
                values(?,?,'APPROVE','合成测试') returning id
                """, assignment, revision);
        UUID build = id("""
                insert into index_build(source_id,revision_id,review_id,generation,profile,expected_count,status,created_by)
                values(?,?,?,1,'KEYWORD',1,'PASSED',?) returning id
                """, source, revision, review, author);
        db.update("insert into active_publication(source_id,revision_id,build_id,published_by) values(?,?,?,?)",
                source, revision, build, author);
        return new Document(revision, new PublicPassage(build, chunk, label, 1, 0, body));
    }
}
