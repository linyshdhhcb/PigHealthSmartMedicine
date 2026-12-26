package com.linyi.pighealth.system.security;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.service.HistoryService;

import static com.linyi.pighealth.system.exception.ApiError.*;

import jakarta.servlet.http.*;

import com.linyi.pighealth.system.mapper.AccessMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Supplier;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class Access {
    public record User(
            UUID id,
            UUID sessionId,
            String login,
            boolean admin,
            UUID spaceId,
            long contextVersion, java.time.Instant expiresAt) {}

    public record Scope(User user, UUID farmId, boolean manager, List<Binding> bindings) {
        public void manage() {
            require(manager, 403, "ACTION_FORBIDDEN");
        }
    }

    public record Binding(String role, UUID houseId, UUID penId) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private final AccessMapper mapper;
    private final HttpServletRequest request;

    private final WebSessionCookie webCookie;

    public Access(AccessMapper mapper, HttpServletRequest request, WebSessionCookie webCookie) {
        this.mapper = mapper;
        this.request = request;
        this.webCookie = webCookie;
    }

    public static String secret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String digest(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public User user() {
        String header = request.getHeader("Authorization");
        String token = header == null ? webCookie.token(request) : null;
        if (header != null) {
            require(header.startsWith("Bearer "), 401, "SESSION_EXPIRED");
            token = header.substring(7);
        } else {
            require(token != null, 401, "SESSION_EXPIRED");
            webCookie.verifyRequest(request);
        }
        User user = findUser(token, header == null);
        require(user != null, 401, "SESSION_EXPIRED");
        if (header == null) {
            boolean restore = "GET".equals(request.getMethod())
                    && (request.getContextPath() + "/api/v1/me").equals(request.getRequestURI());
            webCookie.bindExpectedSession(request, user.sessionId(), restore);
        }
        verified(user);
        return user;
    }

    /** Explicit cookie logout is idempotent for missing/expired/revoked sessions and never
     * revokes a new login when another tab sent an old expected session ID. */
    public User currentWebForLogout() {
        require(request.getHeader("Authorization") == null, 403, "WEB_REQUEST_REQUIRED");
        webCookie.verifyRequest(request);
        String token = webCookie.token(request);
        if (token == null) return null;
        User user = findUser(token, true);
        if (user == null) return null;
        // A fresh login can replace an older browser session before the tab knows its ID.
        // Explicit logout must name the live session, even after another tab has logged in.
        boolean replacing = "POST".equals(request.getMethod())
                && (request.getContextPath() + "/api/v1/auth/web-sessions").equals(request.getRequestURI());
        webCookie.bindExpectedSession(request, user.sessionId(), replacing);
        verified(user);
        return user;
    }

    private User findUser(String token, boolean cookie) {
        // GET/HEAD never mutate the session. A switch, logout or other write must
        // obtain the exclusive lock up front, before validating the old context.
        String method = request.getMethod();
        boolean shared = "GET".equals(method) || "HEAD".equals(method);
        var rows = mapper.findSession(digest(token), shared);
        if (rows.isEmpty()) return null;
        var r = rows.getFirst();
        if (cookie) require("WEB".equals(r.get("channel")), 401, "SESSION_EXPIRED");
        return new User((UUID) r.get("account_id"), (UUID) r.get("session_id"),
                (String) r.get("login_norm"), (Boolean) r.get("admin"),
                (UUID) r.get("active_space_id"), ((Number) r.get("context_epoch")).longValue(),
                WebSessionCookie.expiration(r.get("expires_at")));
    }

    private void verified(User user) {
        request.setAttribute("verifiedActor", user.id());
        trace();
    }

    public UUID trace() {
        UUID id = (UUID) request.getAttribute("requestId");
        mapper.setTrace(id.toString());
        return id;
    }

    public User platform() {
        User u = user();
        requireWeb(u);
        require(u.admin() && u.spaceId() == null, 403, "ACTION_FORBIDDEN");
        context(u);
        return u;
    }

    public User current() {
        User user = user();
        context(user);
        return user;
    }

    private void context(User u) {
        require(
                Long.toString(u.contextVersion()).equals(request.getHeader("X-Context-Version")),
                409,
                "CONTEXT_CHANGED");
    }

    public Scope farm(UUID farm, boolean write) {
        User u = user();
        require(farm.equals(u.spaceId()), 404, "NOT_FOUND");
        context(u);
        Scope result = scope(u, farm, write);
        request.setAttribute("verifiedFarm", farm);
        return result;
    }

    public Scope scope(User u, UUID farm, boolean write) {
        require(!mapper.lockActiveFarm(farm, write).isEmpty(), 404, "NOT_FOUND");
        var grants = mapper.findGrants(farm, u.id()).stream()
                .map(r -> new Binding((String) r.get("role"), (UUID) r.get("house_id"), (UUID) r.get("pen_id")))
                .toList();
        require(!grants.isEmpty(), 404, "NOT_FOUND");
        return new Scope(
                u, farm, grants.stream().anyMatch(g -> "FARM_MANAGER".equals(g.role())), grants);
    }

    public void requireWeb(User user) {
        require(mapper.isWebSession(user.sessionId(), user.id()), 403, "WEB_REQUIRED");
    }

    public void bindEvidence(
            Scope scope, UUID file, UUID incident, UUID supplement, UUID execution) {
        if (mapper.bindEvidence(incident, supplement, execution, scope.farmId(), file, scope.user().id()) == 1) return;
        // Only the uploader can distinguish an expired upload from an unknown object.
        if (Boolean.TRUE.equals(mapper.wasRetired(scope.farmId(), file, scope.user().id())))
            throw new ApiError.ExpiredUpload(file);
        throw new ApiError(404, "NOT_FOUND");
    }

    public long version() {
        String value = request.getHeader("If-Match");
        require(value != null && value.matches("\"[0-9]{1,18}\""), 428, "VERSION_REQUIRED");
        return Long.parseLong(value.substring(1, value.length() - 1));
    }

    public void audit(User u, UUID farm, String action, UUID subject, String reason) {
        mapper.insertAudit(u.id(), farm, action, subject, HistoryService.safeReason(reason),
                (UUID) request.getAttribute("requestId"));
    }

    // Only replay identifiers, never credentials or business payloads.
    public UUID command(User u, UUID farm, Object input, String reason, Supplier<UUID> apply) {
        UUID key;
        try {
            key = UUID.fromString(Objects.toString(request.getHeader("Idempotency-Key"), ""));
        } catch (IllegalArgumentException e) {
            throw new ApiError(400, "KEY_REQUIRED");
        }
        String path = request.getMethod() + " " + request.getRequestURI();
        String hash = digest(path + "\n" + input + "\n" + reason);
        mapper.lockCommand(key.getLeastSignificantBits());
        var receipts = mapper.findReceipt(u.id(), key);
        if (!receipts.isEmpty()) {
            require(hash.equals(receipts.getFirst().getDigest()), 409, "KEY_REUSED");
            return receipts.getFirst().getSubject();
        }
        UUID id = apply.get();
        mapper.insertReceipt(u.id(), key, hash, id, farm);
        audit(u, farm, path, id, reason);
        return id;
    }
}
