package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.*;

@SpringBootTest(properties = "jdocindex.directory=target/scope-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
class CrossFarmIT {
    @Autowired com.linyi.pighealth.system.service.InboxClock inboxClock;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;

    @Value("${MINIO_ENDPOINT}")
    String endpoint;

    @Value("${MINIO_BUCKET:muzhi-health}")
    String bucket;

    @Value("${MINIO_USER:pighealth}")
    String user;

    @Value("${MINIO_PASSWORD}")
    String password;

    @Autowired com.linyi.pighealth.health.service.EvidenceCleanup cleanup;
    @Autowired com.linyi.pighealth.health.mapper.EvidenceCleanupMapper cleanupMapper;

    private String uploadPhoto(FarmAccessTest.Field f, String key, int status) throws Exception {
        var tiny =
                Base64.getDecoder()
                        .decode(
                                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        var result =
                mvc.perform(
                                multipart("/api/v1" + f.path() + "/files")
                                        .file("file", tiny)
                                        .header("Authorization", "Bearer " + f.worker())
                                        .header("X-Context-Version", 2)
                                        .header("Idempotency-Key", key))
                        .andReturn()
                        .getResponse();
        assertThat(result.getStatus()).isEqualTo(status);
        var data = mapper.readTree(result.getContentAsByteArray());
        return data.path(status == 200 ? "id" : "code").asText();
    }

    @Test
    void retireOnlyAbandonedPhotos() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        var farm = UUID.fromString(f.farm());
        var key = UUID.randomUUID().toString();
        var expired = uploadPhoto(f, key, 200);
        var locked = uploadPhoto(f, UUID.randomUUID().toString(), 200);
        var recent = uploadPhoto(f, UUID.randomUUID().toString(), 200);
        db.update(
                "update health_file set created_at=now()-interval '72 hours' where farm_id=? and"
                        + " id<>?::uuid",
                farm,
                recent);
        c.token = f.worker();
        c.send("GET", f.path() + "/command-receipts/" + key, null, 200);
        cleanup.clean(farm, 24);
        assertThat(uploadPhoto(f, key, 200)).isEqualTo(expired);
        try (var connection = Objects.requireNonNull(db.getDataSource()).getConnection()) {
            connection.setAutoCommit(false);
            try (var hold =
                    connection.prepareStatement(
                            "select id from health_file where id=?::uuid for update")) {
                hold.setString(1, locked);
                assertThat(hold.executeQuery().next()).isTrue();
                com.linyi.pighealth.health.EvidenceFailure.failRemoval(
                        cleanupMapper, farm, UUID.fromString(expired));
                assertThat(
                                db.queryForList(
                                        "select id::text from health_file where farm_id=?",
                                        String.class,
                                        farm))
                        .containsExactlyInAnyOrder(locked, recent);
            } finally {
                connection.rollback();
            }
        }
        var report = f.report();
        report.put("attachmentIds", List.of(locked));
        c.send("POST", f.path() + "/incidents", report, 201);
        cleanup.clean(farm, 48);
        assertThat(
                        db.queryForObject(
                                """
                                select attempts from evidence_retirement where file_id=?::uuid and removed_at is null and retry_at>now()
                                """,
                                Integer.class,
                                expired))
                .isOne();
        db.update("update evidence_retirement set retry_at=now() where file_id=?::uuid", expired);
        cleanup.clean(farm, 48);
        assertThat(
                        db.queryForList(
                                "select file_id::text from evidence_retirement where farm_id=? and"
                                        + " removed_at is not null and attempts=2",
                                String.class,
                                farm))
                .containsExactly(expired);
        assertThat(uploadPhoto(f, key, 410)).isEqualTo("UPLOAD_EXPIRED");
        c.send("GET", f.path() + "/command-receipts/" + key, null, 404);
        report = f.report();
        report.put("attachmentIds", List.of(expired));
        var gone = c.send("POST", f.path() + "/incidents", report, 410);
        assertThat(gone.path("code").asText()).isEqualTo("UPLOAD_EXPIRED");
        assertThat(gone.path("expiredFileId").asText()).isEqualTo(expired);
        c.token = f.vet();
        assertThat(c.send("POST", f.path() + "/incidents", report, 404).has("expiredFileId"))
                .isFalse();
        c.token = f.worker();
        report.put("attachmentIds", List.of(recent, expired));
        c.send("POST", f.path() + "/incidents", report, 410);
        report.put("attachmentIds", List.of(recent));
        report.put("clientEventId", UUID.randomUUID());
        c.send("POST", f.path() + "/incidents", report, 201);
        try (var client =
                MinioClient.builder().endpoint(endpoint).credentials(user, password).build()) {
            var remaining = new ArrayList<String>();
            for (var item :
                    client.listObjects(
                            io.minio.ListObjectsArgs.builder()
                                    .bucket(bucket)
                                    .prefix("incidents/" + farm + "/")
                                    .build())) remaining.add(item.get().objectName());
            assertThat(remaining)
                    .containsExactlyInAnyOrder(
                            "incidents/" + farm + "/" + locked, "incidents/" + farm + "/" + recent);
        }
        // Simulate a crash after object deletion but before recording success.
        db.update(
                "update evidence_retirement set removed_at=null,retry_at=now() where"
                        + " file_id=?::uuid",
                expired);
        cleanup.clean(farm, 48);
        assertThat(
                        db.queryForObject(
                                "select attempts from evidence_retirement where file_id=?::uuid and"
                                        + " removed_at is not null",
                                Integer.class,
                                expired))
                .isEqualTo(3);
    }

    private void replaceTestImage(MinioClient client, String key, byte[] content) throws Exception {
        client.putObject(
                PutObjectArgs.builder().bucket(bucket).object(key).stream(
                                new java.io.ByteArrayInputStream(content), content.length, -1)
                        .contentType("image/png")
                        .build());
    }

    private void verifyConsultations(
            FarmAccessTest c,
            FarmAccessTest.Field f,
            String caseId,
            String incident,
            String download,
            byte[] tiny)
            throws Exception {
        String otherIncident = c.claim(f);
        c.post(otherIncident + "/open-case", Map.of("reason", "unrelated"));
        String root = f.path() + "/cases/" + caseId;
        String other =
                f.path()
                        + "/cases/"
                        + db.queryForObject(
                                "select id from clinical_case where farm_id=?::uuid and"
                                        + " id<>?::uuid",
                                UUID.class,
                                f.farm(),
                                caseId);
        String login = "consult" + c.suffix;
        db.update(
                "insert into account(login_norm,password_hash,admin) select ?,password_hash,false"
                        + " from account where login_norm=?",
                login,
                "staff" + c.suffix);
        c.token = f.owner();
        c.version = 1;
        String house = c.post(f.path() + "/houses", Map.of("code", "H2", "name", "other")).asText();
        c.post(f.path() + "/pens", Map.of("code", "P2", "name", "other", "houseId", house));
        var invite =
                c.post(
                        f.path() + "/invitations",
                        Map.of(
                                "targetIdentity",
                                login,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", house))));
        String guest = c.sign("consult");
        c.accept(invite);
        c.select(f.farm());
        c.send("GET", root, null, 404);
        c.send("GET", f.path() + download, null, 404);
        String previous = null;
        String previousId = null;
        for (String ending : List.of("revoke", "regrant", "expire")) {
            c.token = f.vet();
            var source = c.send("GET", root, null, 200);
            c.version = source.path("rowVersion").asInt();
            var member =
                    db.queryForObject(
                            "select m.id from membership m join account a on a.id=m.account_id"
                                    + " where m.farm_id=?::uuid and a.login_norm=?",
                            UUID.class,
                            f.farm(),
                            login);
            String q =
                    c.post(
                                    root + "/consultations",
                                    Map.of(
                                            "memberId",
                                            member,
                                            "body",
                                            "review",
                                            "expiresAt",
                                            java.time.OffsetDateTime.now().plusHours(1).toString()))
                            .asText();
            String check = "/consultations/" + q + "/access";
            c.send("GET", root + check, null, 404);
            c.token = guest;
            if (previous != null) c.send("GET", previous, null, 404);
            previous = root + check;
            var grant = c.send("GET", root + check, null, 200);
            assertThat(grant.size()).isEqualTo(2);
            assertThat(grant.path("consultationId").asText()).isEqualTo(q);
            assertThat(grant.path("remainingMs").asLong()).isBetween(1L, 3600000L);
            c.send("GET", other + check, null, 404);
            c.send("GET", other, null, 404);
            c.send("GET", incident, null, 404);
            assertThat(c.send("GET", f.path() + "/casebook", null, 200).size()).isOne();
            var detail = c.send("GET", root, null, 200);
            c.version = detail.path("rowVersion").asInt();
            assertThat(detail.path("owner").asBoolean()).isFalse();
            assertThat(detail.path("consultationId").asText()).isEqualTo(q);
            var image =
                    mvc.perform(
                                    get("/api/v1" + f.path() + download)
                                            .header("Authorization", "Bearer " + guest)
                                            .header("X-Context-Version", 2))
                            .andReturn()
                            .getResponse();
            assertThat(image.getContentAsByteArray()).isEqualTo(tiny);
            var links = new ArrayList<>(List.of(root, root + check, f.path() + download));
            for (String kind : List.of("work-items", "notifications")) {
                String page = f.path() + "/" + kind;
                var items = c.send("GET", page, null, 200).path("items");
                var item =
                        java.util.stream.StreamSupport.stream(items.spliterator(), false)
                                .filter(it -> it.path("sourceId").asText().equals(q))
                                .findFirst()
                                .orElseThrow();
                String link = page + "/" + item.path("id").asText();
                c.send("GET", link, null, 200);
                links.add(link);
            }
            c.send("POST", root + "/plans", Map.of(), 403);
            var opinion =
                    Map.of("kind", "OPINION", "body", "confirmed review", "consultationId", q);
            if (previousId != null)
                c.send(
                        "POST",
                        root + "/notes",
                        Map.of("kind", "OPINION", "body", "old", "consultationId", previousId),
                        404);
            previousId = q;
            String receiptKey = UUID.randomUUID().toString();
            if (ending.equals("revoke")) {
                c.key = receiptKey;
                var note = c.post(root + "/notes", opinion);
                assertThat(c.post(root + "/notes", opinion)).isEqualTo(note);
                c.key = null;
                assertThat(
                                db.queryForObject(
                                        "select consultation_id::text from case_note where"
                                                + " id=?::uuid",
                                        String.class,
                                        note.asText()))
                        .isEqualTo(q);
                c.token = f.vet();
                c.version++;
                c.post(root + "/revoke", Map.of("consultationId", q));
                c.token = guest;
            } else if (ending.equals("regrant")) {
                c.token = f.owner();
                c.version =
                        db.queryForObject(
                                "select row_version from membership where id=?",
                                Integer.class,
                                member);
                c.send(
                        "PUT",
                        f.path() + "/members/" + member + "/grants",
                        Map.of(
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", house))),
                        200);
                c.token = guest;
                c.send("GET", root + check, null, 404);
                c.send("GET", root, null, 404);
                c.send("GET", f.path() + download, null, 404);
                assertThat(
                                db.queryForObject(
                                        "select current_status from work_state where kind='CONSULT'"
                                                + " and source_id=?::uuid",
                                        String.class,
                                        q))
                        .isEqualTo("EXPIRED");
            } else
                db.update(
                        "update consultation set expires_at=statement_timestamp()-interval '1"
                                + " second' where id=?::uuid",
                        q);
            inboxClock.tick();
            inboxClock.tick();
            String event = "CONSULT_ENDED_" + q;
            assertThat(
                            db.queryForObject(
                                    """
                                    select count(*) from notification n where n.event=?
                                    """,
                                    Integer.class,
                                    event))
                    .isEqualTo(ending.equals("revoke") ? 0 : 1);
            c.token = f.vet();
            var messages = c.send("GET", f.path() + "/notifications", null, 200).toString();
            if (!ending.equals("revoke")) assertThat(messages).contains(event);
            c.token = guest;
            assertThat(c.send("GET", f.path() + "/notifications", null, 200).toString())
                    .doesNotContain(event);
            for (String link : links) c.send("GET", link, null, 404);
            c.key = receiptKey;
            c.send("POST", root + "/notes", opinion, 404);
            c.key = null;
            assertThat(c.send("GET", f.path() + "/casebook", null, 200).size()).isZero();
        }
        c.token = f.vet();
        c.version = 1;
    }

    @Test
    void sameVetCannotReplayAfterSwitch() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class))
                .startsWith("muzhi_qa_race_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = mapper;
        var f = c.fieldSetup();
        var tiny =
                Base64.getDecoder()
                        .decode(
                                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        var upload =
                mvc.perform(
                                multipart("/api/v1" + f.path() + "/files")
                                        .file("file", tiny)
                                        .header("Authorization", "Bearer " + f.worker())
                                        .header("X-Context-Version", 2)
                                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                        .andReturn()
                        .getResponse();
        assertThat(upload.getStatus()).isEqualTo(200);
        String fileId = mapper.readTree(upload.getContentAsByteArray()).get("id").asText();
        var report = f.report();
        report.put("attachmentIds", List.of(fileId));
        c.token = f.worker();
        String incidents = f.path() + "/incidents";
        var path = incidents + "/" + c.send("POST", incidents, report, 201).get("id").asText();
        c.token = f.owner();
        c.post(path + "/assign", Map.of("memberId", f.vetId(), "reason", "dispatch"));
        c.token = f.vet();
        c.version = 2;
        c.post(path + "/claim", Map.of());
        c.version = 3;
        c.post(path + "/open-case", Map.of("reason", "fixture"));
        String caseId = c.send("GET", f.path() + "/casebook", null, 200).get(0).get("id").asText();
        String thread =
                c.post(f.path() + "/conversations", Map.of("title", "private A", "caseId", caseId))
                        .asText();
        String download = "/files/" + fileId + "/content";
        var response =
                mvc.perform(
                                get("/api/v1" + f.path() + download)
                                        .header("Authorization", "Bearer " + f.vet())
                                        .header("X-Context-Version", 2))
                        .andReturn()
                        .getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEqualTo(tiny);
        verifyConsultations(c, f, caseId, path, download, tiny);
        String key = "incidents/" + f.farm() + "/" + fileId;
        var altered = tiny.clone();
        altered[altered.length - 1] ^= 1;
        try (var client =
                MinioClient.builder().endpoint(endpoint).credentials(user, password).build()) {
            try {
                for (var invalid :
                        List.of(
                                altered,
                                Arrays.copyOf(tiny, tiny.length - 1),
                                Arrays.copyOf(tiny, tiny.length + 1))) {
                    replaceTestImage(client, key, invalid);
                    assertThat(c.send("GET", f.path() + download, null, 409).path("code").asText())
                            .isEqualTo("DIGEST_MISMATCH");
                }
            } finally {
                replaceTestImage(client, key, tiny);
            }
        }
        var restored =
                mvc.perform(
                                get("/api/v1" + f.path() + download)
                                        .header("Authorization", "Bearer " + f.vet())
                                        .header("X-Context-Version", 2))
                        .andReturn()
                        .getResponse();
        assertThat(restored.getContentAsByteArray()).isEqualTo(tiny);
        var resources = List.of("/cases/" + caseId, "/conversations/" + thread + "/messages");
        for (var resource : resources) c.send("GET", f.path() + resource, null, 200);
        c.send("PUT", "/me/context", Map.of("contextVersion", 2), 200);
        c.epoch = 3;
        for (var resource : resources) c.send("GET", f.path() + resource, null, 404);
        c.send("GET", f.path() + download, null, 404);
        var second = c.register("B");
        String farmB = second.get("id").asText(), base = "/farms/" + farmB;
        c.token = f.owner();
        c.epoch = 2;
        c.version = 1;
        c.accept(second);
        c.select(farmB);
        var house = c.post(base + "/houses", Map.of("code", "H", "name", "house")).asText();
        var invite =
                c.post(
                        base + "/invitations",
                        Map.of(
                                "targetIdentity",
                                "admin" + c.suffix,
                                "vetVerified",
                                true,
                                "bindings",
                                List.of(Map.of("role", "VET", "houseId", house))));
        c.token = f.vet();
        c.accept(invite);
        c.select(farmB);
        c.send("GET", base + "/dashboard", null, 200);
        for (String resource :
                List.of(download, "/cases/" + caseId, "/conversations/" + thread + "/messages")) {
            c.send("GET", f.path() + resource, null, 404);
            c.send("GET", base + resource, null, 404);
        }
        assertThat(c.send("GET", base + "/conversations", null, 200).toString())
                .doesNotContain(thread, "private A");
        c.select(f.farm());
        c.send("GET", f.path() + resources.getLast(), null, 200);
        c.epoch = 2;
        c.send("GET", f.path() + download, null, 409);
    }
}
