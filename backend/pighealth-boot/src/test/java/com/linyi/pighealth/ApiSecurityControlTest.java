package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.system.dto.GovernanceControllerRequests;
import com.linyi.pighealth.system.dto.IdentityRequests.*;
import com.linyi.pighealth.system.dto.ProfileRequests.*;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.filter.RequestTrace;
import com.linyi.pighealth.system.mapper.AccessMapper;
import com.linyi.pighealth.system.mapper.IdentityServiceMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.security.WebSessionCookie;
import com.linyi.pighealth.system.service.IdentityService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiSecurityControlTest {
    private final UUID actor = UUID.randomUUID(), session = UUID.randomUUID(), farm = UUID.randomUUID();
    private final AccessMapper mapper = mock(AccessMapper.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/v1/auth/web-sessions/current");
    private final Access access = new Access(mapper, request, new WebSessionCookie(""));

    private void browser() {
        browser("WEB");
    }

    private void browser(String channel) {
        String value = Access.secret();
        request.setAttribute("requestId", UUID.randomUUID());
        request.setCookies(new Cookie(WebSessionCookie.NAME, value));
        request.addHeader(WebSessionCookie.MARKER, "1");
        request.addHeader("Origin", "http://localhost");
        when(mapper.findSession(eq(Access.digest(value)), anyBoolean())).thenReturn(List.of(Map.of(
                "account_id", actor, "session_id", session, "login_norm", "fixture",
                "admin", false, "active_space_id", farm, "context_epoch", 4L,
                "expires_at", Instant.now().plusSeconds(60), "channel", channel)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET","HEAD","POST","PUT","DELETE","PATCH"})
    void cookieChannelIsVerifiedOnTheLockedRowBeforeTracing(String method) {
        browser();
        request.setMethod(method);
        request.addHeader(WebSessionCookie.SESSION_ID, session.toString());
        assertThat(access.user().id()).isEqualTo(actor);
        verify(mapper).findSession(anyString(), eq("GET".equals(method) || "HEAD".equals(method)));
        verify(mapper, never()).isWebSession(any(), any());
        verify(mapper).setTrace(request.getAttribute("requestId").toString());
    }

    @Test
    void miniappTokenInCookieCannotAuthenticateOrLogout() {
        browser("MINIAPP");
        request.addHeader(WebSessionCookie.SESSION_ID, session.toString());
        assertThatThrownBy(access::currentWebForLogout).hasMessage("SESSION_EXPIRED");
        request.setMethod("GET");
        assertThatThrownBy(access::user).hasMessage("SESSION_EXPIRED");
        assertThat(request.getAttribute("verifiedActor")).isNull();
        verify(mapper, never()).setTrace(any());
    }

    @Test
    void activeLogoutRequiresConfirmedSessionAndExpiredLogoutIsIdempotent() {
        browser();
        var identities = mock(IdentityServiceMapper.class);
        var service = new IdentityService(identities, access);
        assertThatThrownBy(service::logoutWebCurrent).isInstanceOf(ApiError.class).hasMessage("SESSION_CHANGED");
        verifyNoInteractions(identities);
        request.addHeader(WebSessionCookie.SESSION_ID, session.toString());
        service.logoutWebCurrent();
        verify(identities).logout(actor, session);
        request.removeHeader(WebSessionCookie.SESSION_ID);
        request.setCookies(new Cookie(WebSessionCookie.NAME, Access.secret()));
        service.logoutWebCurrent();
        verifyNoMoreInteractions(identities);
    }

    @Test
    void successfulLoginStillRetiresTheOldCookieWithoutAnExpectedSessionHeader() {
        browser();
        request.setMethod("POST");
        request.setRequestURI("/api/v1/auth/web-sessions");
        var identities = mock(IdentityServiceMapper.class);
        var service = new IdentityService(identities, access);
        var encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4);
        String password = Access.secret();
        when(identities.findEnabledAccount("fixture")).thenReturn(
                List.of(Map.of("id", actor, "password_hash", encoder.encode(password))));
        var issued = new java.util.HashMap<String, Object>();
        issued.put("sessionId", UUID.randomUUID());
        when(identities.insertSession(eq(actor), anyString(), eq("browser"), eq("WEB"), isNull()))
                .thenReturn(issued);
        service.webSessions("fixture", password, "browser");
        verify(identities).logout(actor, session);
        verify(identities).recordLogin(eq(actor), eq((UUID) issued.get("sessionId")), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"read", "write"})
    void wrongFarmOrStaleContextStopsBeforeFarmDataAccess(String mode) {
        browser();
        boolean write = mode.equals("write");
        request.setMethod(write ? "POST" : "GET");
        request.addHeader(WebSessionCookie.SESSION_ID, session.toString());
        request.addHeader("X-Context-Version", "3");
        assertThatThrownBy(() -> access.farm(UUID.randomUUID(), write)).hasMessage("NOT_FOUND");
        assertThatThrownBy(() -> access.farm(farm, write)).hasMessage("CONTEXT_CHANGED");
        verify(mapper, never()).lockActiveFarm(any(), anyBoolean());
        verify(mapper, never()).findGrants(any(), any());
        assertThat(request.getAttribute("verifiedFarm")).isNull();
        request.removeHeader("X-Context-Version");
        request.addHeader("X-Context-Version", "4");
        when(mapper.lockActiveFarm(farm, write)).thenReturn(List.of(farm));
        assertThatThrownBy(() -> access.farm(farm, write)).hasMessage("NOT_FOUND");
        assertThat(request.getAttribute("verifiedFarm")).isNull();
        when(mapper.findGrants(farm, actor)).thenReturn(List.of(Map.of("role", "WORKER")));
        var scope = access.farm(farm, write);
        assertThat(scope.farmId()).isEqualTo(farm);
        assertThatThrownBy(scope::manage).hasMessage("ACTION_FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 401, 403, 404, 409, 422, 500})
    void responsesCarryBaselineHeadersAndACorrelationId(int status) throws Exception {
        var response = new MockHttpServletResponse();
        new RequestTrace().doFilter(request, response, (req, res) -> response.setStatus(status));
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(response.getHeader("X-Request-Id")).isEqualTo(request.getAttribute("requestId").toString());
    }

    @Test
    void sensitiveRequestsHaveConstantDiagnosticTextAndUnchangedJsonContracts() throws Exception {
        var json = new ObjectMapper();
        String value = UUID.randomUUID().toString();
        for (Object input : List.of(new Login(value, value, value), new Reset(value, value),
                new WechatLogin(value, true, value, value), new WechatConsent(value, value),
                new GovernanceControllerRequests.Input(value, value, value, value),
                new EmailRequest(value), new EmailVerification(value, value),
                new Edit(value, value, value, value, value))) {
            boolean hidden = input.toString().equals(input.getClass().getSimpleName() + "[redacted]");
            assertThat(hidden).as(input.getClass().getSimpleName()).isTrue();
            boolean same = input.equals(json.readValue(json.writeValueAsBytes(input), input.getClass()));
            assertThat(same).as("JSON round trip").isTrue();
        }
    }
}
