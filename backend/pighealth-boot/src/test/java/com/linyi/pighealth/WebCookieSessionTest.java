package com.linyi.pighealth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.security.WebSessionCookie;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@SpringBootTest(properties = "jdocindex.directory=target/web-cookie-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class WebCookieSessionTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    record Browser(String id, String value, Instant expiry) {
        Cookie cookie() { return new Cookie(WebSessionCookie.NAME, value); }
    }

    private String account(String password) {
        String login = "cookieqa" + UUID.randomUUID().toString().replace("-", "");
        db.update("insert into account(login_norm,password_hash) values(?,?)",
                login, new BCryptPasswordEncoder(4).encode(password));
        return login;
    }

    private MockHttpServletRequestBuilder web(String method, String path, Browser cookie,
                                              String expected, String origin) {
        var req = request(HttpMethod.valueOf(method), "/api/v1" + path)
                .header(WebSessionCookie.MARKER, "1").header("Sec-Fetch-Site", "same-origin")
                .header("X-Context-Version", "1").header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json");
        if (cookie != null) req.cookie(cookie.cookie());
        if (expected != null) req.header(WebSessionCookie.SESSION_ID, expected);
        if (origin != null) req.header("Origin", origin);
        return req;
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder req, Object body, int expected)
            throws Exception {
        if (body != null) req.content(json.writeValueAsString(body));
        var rep = mvc.perform(req).andReturn().getResponse();
        assertThat(rep.getStatus()).as("HTTP response: %s",rep.getContentAsString()).isEqualTo(expected);
        return rep;
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsByteArray());
    }

    private Browser login(String login, String password, Browser old, boolean https) throws Exception {
        var req = web("POST", "/auth/web-sessions", old, null, https ? "https://localhost" : "http://localhost");
        if (https) req.secure(true).with(r -> { r.setScheme("https"); r.setServerPort(443); return r; });
        var response = call(req, Map.of("login",login,"password",password,"deviceKey","browser-cookie-test"),201);
        JsonNode result = body(response);
        assertThat(result.has("accessToken")).isFalse();
        String header = response.getHeader("Set-Cookie");
        assertThat(header).contains("HttpOnly","SameSite=Strict","Path=/api/v1","Max-Age=")
            .doesNotContain("Domain=");
        if (https) assertThat(header).contains("Secure");
        else assertThat(header).doesNotContain("Secure");
        String value = header.substring(header.indexOf('=') + 1, header.indexOf(';'));
        assertThat(value).matches("[A-Za-z0-9_-]{43}");
        return new Browser(result.get("sessionId").asText(), value,
                Instant.parse(result.get("expiresAt").asText()));
    }

    @Test
    void sharedCookieFixedExpiryAndStrictSameOrigin() throws Exception {
        String pass = UUID.randomUUID().toString(), who = account(pass);
        var b = login(who,pass,null,false);
        var one = call(web("GET","/me",b,null,null),null,200);
        var two = call(web("GET","/me",b,null,null),null,200);
        assertThat(body(one).at("/user/sessionId").asText()).isEqualTo(b.id());
        assertThat(body(one).at("/user/expiresAt").asText()).isEqualTo(body(two).at("/user/expiresAt").asText());
        assertThat(Instant.parse(body(two).at("/user/expiresAt").asText()).toEpochMilli()).isEqualTo(b.expiry().toEpochMilli());
        assertThat(two.getHeader("Set-Cookie")).isNull();
        assertThat(body(two).at("/user/login").asText()).isEqualTo(who);
        assertThat(java.time.Duration.between(Instant.now(),b.expiry()).toSeconds()).isBetween(28780L,28800L);

        call(request(HttpMethod.GET,"/api/v1/me").cookie(b.cookie()),null,403);
        call(web("GET","/me",b,null,"https://attacker.example"),null,403);
        call(web("GET","/me",b,null,null).header("Authorization","Bearer invalid"),null,401);
        call(web("GET","/me/profile",b,null,null),null,409);
        call(web("GET","/me/profile",b,b.id(),null),null,200);
        call(web("PUT","/me/context",b,b.id(),null),Map.of("contextVersion",1),403);
        call(web("PUT","/me/context",b,b.id(),"https://attacker.example"),Map.of("contextVersion",1),403);
        var rejected = call(web("POST","/auth/web-sessions",b,null,"https://attacker.example"),
            Map.of("login",who,"password",pass,"deviceKey","attack"),403);
        assertThat(rejected.getHeader("Set-Cookie")).isNull();
        // The same cookie is still valid and unchanged after rejected cross-origin requests.
        call(web("GET","/me",b,null,null),null,200);
        call(web("PUT","/me/context",b,b.id(),"http://localhost"),Map.of("contextVersion",1),200);
        // A parallel tab with the old context may never write under the new context.
        call(web("PUT","/me/context",b,b.id(),"http://localhost"),Map.of("contextVersion",1),409);

        var secure = login(account(pass),pass,null,true);
        assertThat(secure.value()).isNotBlank();
    }

    @Test
    void logoutRevocationAndStaleCookieCannotRevokeNewLogin() throws Exception {
        String password = UUID.randomUUID().toString(), first = account(password), second = account(password);
        var a = login(first,password,null,false);
        var b = login(second,password,a,false);
        call(web("GET","/me",a,null,null),null,401);
        // Failed credentials never destroy current browser session.
        call(web("POST","/auth/web-sessions",b,null,"http://localhost"),
            Map.of("login",second,"password","wrong","deviceKey","browser-cookie-test"),401);
        call(web("GET","/me",b,null,null),null,200);
        call(web("PUT","/me/context",b,a.id(),"http://localhost"),Map.of("contextVersion",1),409);
        var unnamed = call(web("DELETE","/auth/web-sessions/current",b,null,"http://localhost"),null,409);
        assertThat(unnamed.getHeader("Set-Cookie")).isNull();
        call(web("GET","/me",b,null,null),null,200);
        var stale = call(web("DELETE","/auth/web-sessions/current",b,a.id(),"http://localhost"),null,409);
        assertThat(stale.getHeader("Set-Cookie")).isNull();
        call(web("GET","/me",b,null,null),null,200);
        var clear = call(web("DELETE","/auth/web-sessions/current",b,b.id(),"http://localhost"),null,204);
        assertThat(clear.getHeader("Set-Cookie")).contains("Max-Age=0","HttpOnly","Path=/api/v1");
        call(web("GET","/me",b,null,null),null,401);
        call(web("DELETE","/auth/web-sessions/current",b,b.id(),"http://localhost"),null,204);
    }

    @Test
    void bearerCompatibilityDeviceAndAccountRevocationAndExpiry() throws Exception {
        String password = UUID.randomUUID().toString(), who = account(password);
        var cookie = login(who,password,null,false);
        var bearer = call(request(HttpMethod.POST,"/api/v1/auth/sessions").contentType("application/json"),
            Map.of("login",who,"password",password,"deviceKey","unchanged-bearer"),201);
        assertThat(bearer.getHeader("Set-Cookie")).isNull();
        String token = body(bearer).get("accessToken").asText();
        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        call(request(HttpMethod.GET,"/api/v1/me").header("Authorization","Bearer "+token)
            .cookie(cookie.cookie()),null,200);
        call(request(HttpMethod.DELETE,"/api/v1/me/sessions/"+cookie.id()).header("Authorization","Bearer "+token),
            null,204);
        call(web("GET","/me",cookie,null,null),null,401);

        var expired = login(who,password,null,false);
        db.update("update device_session set expires_at=now()-interval '1 second' where id=?::uuid",expired.id());
        call(web("GET","/me",expired,null,null),null,401);
        var disabled = login(who,password,null,false);
        db.update("update account set enabled=false where login_norm=?",who);
        call(web("GET","/me",disabled,null,null),null,401);
    }
}
