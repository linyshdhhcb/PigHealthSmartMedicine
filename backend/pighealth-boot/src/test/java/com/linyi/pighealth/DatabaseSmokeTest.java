package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "jdocindex.directory=target/db-test-index")
class DatabaseSmokeTest {
    @Test
    void invitationLookupStillEnforcesUniqueness(@Autowired JdbcTemplate jdbc) {
        assertThat(jdbc.queryForObject("""
                select to_regclass('pending_invitations') is null
                   and to_regclass('vet_assignment') is null
                   and indisunique and indisvalid
                from pg_index where indexrelid='one_pending_invitation'::regclass
                """, Boolean.class)).isTrue();
    }

    @Test
    void auditProjectsOnlyAllowedKeysAndKeepsOpinionContext(@Autowired JdbcTemplate jdbc) {
        assertThat(jdbc.queryForObject("""
                with sample as (
                    select '{"kind":"OPINION","consultation_id":"c","reason":"private",
                             "password_hash":"private","content":"private","worker_id":"w"}'::jsonb d
                )
                select audit_entity_fields('case_note', d) = '{"kind":"OPINION","consultation_id":"c"}'::jsonb
                   and audit_entity_fields('account', d) = '{"kind":"OPINION"}'::jsonb
                   and audit_entity_fields('plan_step', d) = '{"kind":"OPINION","worker_id":"w"}'::jsonb
                   and audit_entity_fields('stock_entry', '{}'::jsonb)
                       = '{"event_id":null,"resulting_count":null}'::jsonb
                from sample
                """, Boolean.class)).isTrue();
    }

    @Test
    void allPackagedMigrationsApplied(@Autowired Flyway flyway) {
        flyway.validate();
        var migrations = flyway.info();
        assertThat(migrations.pending()).isEmpty();
        assertThat(migrations.all())
                .isNotEmpty()
                .allSatisfy(migration -> assertThat(migration.getState().isApplied()).isTrue());
    }

    @Test
    void servesHealthAfterMigration(@LocalServerPort int port, @Autowired JdbcTemplate jdbc)
            throws Exception {
        assertThat(
                        jdbc.queryForObject(
                                "SELECT extversion FROM pg_extension WHERE extname='vector'",
                                String.class))
                .isNotBlank();
        var uri = URI.create("http://127.0.0.1:" + port + "/api/health");
        try (var client = HttpClient.newHttpClient()) {
            var response =
                    client.send(
                            HttpRequest.newBuilder(uri).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"status\":\"UP\"");
        }
    }
}
