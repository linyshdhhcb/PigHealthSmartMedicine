package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.security.WebSessionCookie;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "jdocindex.directory=target/registration-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
@Transactional
class RegistrationDatabaseTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    private MockHttpServletRequestBuilder request(String action, Map<String, String> body) throws Exception {
        return post("/api/v1/auth/" + action).header(WebSessionCookie.MARKER, "1")
                .header("Origin", "http://localhost").contentType("application/json")
                .content(json.writeValueAsBytes(body));
    }

    @Test
    void personalRegistrationIsSeparateFromLoginAndCannotGrantASeatOrReplaceCredentials() throws Exception {
        var id = UUID.randomUUID();
        db.update("insert into account(id,login_norm,admin) values(?,?,true)", id, "operator-" + id);
        db.update("insert into admin_grant(account_id) values(?)", id);
        var login = "visitor-" + UUID.randomUUID();
        var password = UUID.randomUUID().toString();
        var response = mvc.perform(request("registrations", Map.of("login", " " + login.toUpperCase(java.util.Locale.ROOT),
                        "password", password))).andExpect(status().isCreated()).andReturn().getResponse();
        assertThat(response.getHeader("Set-Cookie")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(db.queryForObject("""
                select count(*) from account a where a.login_norm=? and not a.admin and a.enabled
                and not exists (select from membership where account_id=a.id)
                and not exists (select from admin_grant where account_id=a.id)
                and not exists (select from device_session where account_id=a.id)
                and not exists (select from identity_binding where account_id=a.id)
                """, Integer.class, login)).isOne();
        var conflict = mvc.perform(request("registrations", Map.of("login", login,
                        "password", UUID.randomUUID().toString())))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertThat(json.readTree(conflict.getContentAsByteArray()).path("code").asText())
                .isEqualTo("REGISTRATION_UNAVAILABLE");
        assertThat(db.queryForObject("""
                select count(*) from account a join audit_event e on e.actor=a.id
                join audit_change c on c.request_id=e.request_id and c.entity='account'
                where a.login_norm=? and e.action='SELF_REGISTER' and e.subject=a.id and e.farm_id is null
                and e.reason is null and (c.after_state->'password_hash') is null
                and (c.after_state->'login_norm') is null
                """, Integer.class, login)).isOne();
        var session = mvc.perform(request("web-sessions", Map.of("login", login, "password", password,
                        "deviceKey", "registration-test")))
                .andExpect(status().isCreated()).andReturn().getResponse();
        assertThat(session.getHeader("Set-Cookie")).contains("HttpOnly");
        assertThat(json.readTree(session.getContentAsByteArray()).has("accessToken")).isFalse();
    }
}
