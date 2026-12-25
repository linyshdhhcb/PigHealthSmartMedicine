package com.linyi.pighealth;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.WebSessionCookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebSessionCookieOriginTest {
    @Test
    void configuredHttpsOriginSupportsTrustedTlsProxyWithoutTrustingForwardedHeaders() {
        var cookie = new WebSessionCookie("https://pig.example.test");
        var req = new MockHttpServletRequest("POST", "/api/v1/auth/web-sessions");
        req.setServerName("internal"); req.setServerPort(18080);
        req.addHeader(WebSessionCookie.MARKER,"1");
        req.addHeader("Origin","https://pig.example.test");
        req.addHeader("Sec-Fetch-Site","same-origin");
        cookie.verifyRequest(req);
        var response = new MockHttpServletResponse();
        cookie.issue(req,response,"A".repeat(43),Instant.now().plusSeconds(3600));
        assertThat(response.getHeader("Set-Cookie")).contains("Secure","HttpOnly","SameSite=Strict","Path=/api/v1")
            .doesNotContain("Domain=");
        req.removeHeader("Origin"); req.addHeader("Origin","https://evil.example.test");
        req.addHeader("X-Forwarded-Host","evil.example.test");
        assertThatThrownBy(() -> cookie.verifyRequest(req)).isInstanceOf(ApiError.class)
            .hasMessage("WEB_ORIGIN_INVALID");
    }

    @Test
    void directNonLoopbackHttpAndInvalidOriginConfigurationAreRejected() {
        assertThatThrownBy(() -> new WebSessionCookie("http://pig.example.test"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WebSessionCookie("https://pig.example.test/path"))
            .isInstanceOf(IllegalArgumentException.class);
        var cookie = new WebSessionCookie("");
        var req = new MockHttpServletRequest("GET", "/api/v1/me");
        req.setServerName("pig.example.test"); req.addHeader(WebSessionCookie.MARKER,"1");
        assertThatThrownBy(() -> cookie.verifyRequest(req)).isInstanceOf(ApiError.class)
            .hasMessage("WEB_HTTPS_REQUIRED");
    }
}
