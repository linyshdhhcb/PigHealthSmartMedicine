package com.linyi.pighealth.system.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Set;

import static com.linyi.pighealth.system.exception.ApiError.require;

/** Browser cookie transport. Bearer clients do not participate in cookie/CSRF rules. */
@Component
public class WebSessionCookie {
    public static final String NAME = "muzhi_web_session";
    public static final String MARKER = "X-PigHealth-Web";
    public static final String SESSION_ID = "X-Web-Session-Id";
    private static final String PATH = "/api/v1";
    private final URI configuredOrigin;

    public WebSessionCookie(@Value("${pighealth.web.origin:}") String origin) {
        configuredOrigin = origin.isBlank() ? null : parseOrigin(origin);
        if (!origin.isBlank() && configuredOrigin == null)
            throw new IllegalArgumentException("Invalid configured Web origin");
        if (configuredOrigin != null && !allowedScheme(configuredOrigin))
            throw new IllegalArgumentException("Web origin must use HTTPS outside loopback");
    }

    private static URI parseOrigin(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || !(uri.getRawPath() == null || uri.getRawPath().isEmpty())
                    || uri.getPort() == 0 || uri.getPort() > 65535
                    || !Set.of("http", "https").contains(uri.getScheme())) return null;
            return uri;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static boolean allowedScheme(URI uri) {
        return "https".equals(uri.getScheme()) || ("http".equals(uri.getScheme())
                && Set.of("127.0.0.1", "localhost", "[::1]", "::1").contains(uri.getHost().toLowerCase(java.util.Locale.ROOT)));
    }

    private static int port(URI uri) {
        return uri.getPort() < 0 ? ("https".equals(uri.getScheme()) ? 443 : 80) : uri.getPort();
    }

    private static boolean sameOrigin(URI a, URI b) {
        return a != null && b != null && a.getScheme().equals(b.getScheme())
                && a.getHost().equalsIgnoreCase(b.getHost()) && port(a) == port(b);
    }

    private URI expectedOrigin(HttpServletRequest request) {
        if (configuredOrigin != null) return configuredOrigin;
        String host = request.getServerName();
        if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
        return parseOrigin(request.getScheme() + "://" + host + ":" + request.getServerPort());
    }

    /** User agents cannot create the non-simple marker cross-origin without CORS. Reject mismatched
     * Origin even on reads, and demand exact Origin for mutations, including login/logout. */
    public void verifyRequest(HttpServletRequest request) {
        URI target = expectedOrigin(request);
        require(target != null && allowedScheme(target), 403, "WEB_HTTPS_REQUIRED");
        require("1".equals(request.getHeader(MARKER)), 403, "WEB_REQUEST_REQUIRED");
        String site = request.getHeader("Sec-Fetch-Site");
        require(site == null || "same-origin".equals(site), 403, "WEB_ORIGIN_INVALID");
        String origin = request.getHeader("Origin");
        boolean safe = Set.of("GET", "HEAD").contains(request.getMethod());
        require((origin == null && safe) || (origin != null && sameOrigin(target, parseOrigin(origin))),
                403, "WEB_ORIGIN_INVALID");
    }

    public String token(HttpServletRequest request) {
        String value = null;
        if (request.getCookies() != null) for (Cookie cookie : request.getCookies()) {
            if (!NAME.equals(cookie.getName())) continue;
            // Reject ambiguous cookie tossing rather than favoring an attacker-controlled value.
            require(value == null, 401, "SESSION_EXPIRED");
            value = cookie.getValue();
        }
        return value != null && value.matches("[A-Za-z0-9_-]{43}") ? value : null;
    }

    public boolean usesCookie(HttpServletRequest request) {
        return request.getHeader("Authorization") == null && token(request) != null;
    }

    public void bindExpectedSession(HttpServletRequest request, java.util.UUID actual, boolean optional) {
        String expected = request.getHeader(SESSION_ID);
        require((expected == null && optional) || actual.toString().equals(expected),
                409, "SESSION_CHANGED");
    }

    static Instant expiration(Object value) {
        if (value instanceof OffsetDateTime time) return time.toInstant();
        if (value instanceof Timestamp time) return time.toInstant();
        if (value instanceof Instant time) return time;
        if (value instanceof java.util.Date time) return time.toInstant();
        throw new IllegalStateException("Unexpected session expiration type");
    }

    public void issue(HttpServletRequest request, HttpServletResponse response, String token, Object expiresAt) {
        long seconds = Math.max(0, Math.min(28800, Duration.between(Instant.now(), expiration(expiresAt)).toSeconds()));
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(request, token, seconds).toString());
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(request, "", 0).toString());
    }

    private ResponseCookie cookie(HttpServletRequest request, String token, long seconds) {
        URI origin = expectedOrigin(request);
        require(origin != null && allowedScheme(origin), 403, "WEB_HTTPS_REQUIRED");
        return ResponseCookie.from(NAME, token).httpOnly(true)
                .secure("https".equals(origin.getScheme())).sameSite("Strict").path(PATH)
                .maxAge(Duration.ofSeconds(seconds)).build();
    }
}
