package com.linyi.pighealth.system.security;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.service.HistoryService;

import static com.linyi.pighealth.system.exception.ApiError.*;

import jakarta.servlet.http.*;

import com.linyi.pighealth.system.mapper.AccessMapper;
import com.linyi.pighealth.system.entity.CommandReceiptEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Predicate;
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
        String method = request.getMethod();
        return user("GET".equals(method) || "HEAD".equals(method));
    }

    private User user(boolean sharedSession) {
        String header = request.getHeader("Authorization");
        String token = header == null ? webCookie.token(request) : null;
        if (header != null) {
            require(header.startsWith("Bearer "), 401, "SESSION_EXPIRED");
            token = header.substring(7);
        } else {
            require(token != null, 401, "SESSION_EXPIRED");
            webCookie.verifyRequest(request);
        }
        User user = findUser(token, header == null, sharedSession);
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
        User user = findUser(token, true, false);
        if (user == null) return null;
        // A fresh login can replace an older browser session before the tab knows its ID.
        // Explicit logout must name the live session, even after another tab has logged in.
        boolean replacing = "POST".equals(request.getMethod())
                && (request.getContextPath() + "/api/v1/auth/web-sessions").equals(request.getRequestURI());
        webCookie.bindExpectedSession(request, user.sessionId(), replacing);
        verified(user);
        return user;
    }

    // Context changes and logout take the exclusive lock up front. Only callers
    // that never update the session may opt into sharing it for the transaction.
    private User findUser(String token, boolean cookie, boolean shared) {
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
        return checkedPlatform(user());
    }

    public User platformCommand() {
        return checkedPlatform(user(true));
    }

    private User checkedPlatform(User u) {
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

    /** A committed receipt can only be replayed, never used to run a writer with a shared lock. */
    public final class FarmCommand {
        private final Scope scope;
        private final CommandReceiptEntity receipt;

        private FarmCommand(Scope scope, CommandReceiptEntity receipt) {
            this.scope = scope;
            this.receipt = receipt;
        }

        public Scope scope() { return scope; }
        public boolean replay() { return receipt != null; }

        public UUID execute(Object input, String reason, Supplier<UUID> apply) {
            if (replay()) return replayReceipt(receipt, commandDigest(input, reason));
            return command(scope.user(), scope.farmId(), input, reason, apply);
        }
    }

    private User farmCommandUser(UUID farm) {
        User u = user(true);
        require(farm.equals(u.spaceId()), 404, "NOT_FOUND");
        context(u);
        return u;
    }

    public FarmCommand transferResponse(UUID farm, Predicate<UUID> differentRecipient) {
        User u = farmCommandUser(farm);
        var receipt = committedReceipt(u);
        // A transfer's recipient is fixed at creation. This hint may only reject:
        // no callback can run on a shared farm lock without a committed receipt.
        boolean denied = receipt == null && differentRecipient.test(u.id());
        Scope result = scope(u, farm, receipt == null && !denied);
        request.setAttribute("verifiedFarm", farm);
        requireWeb(u);
        if (denied) {
            requiredKey();
            throw new ApiError(409, "TRANSFER_UNAVAILABLE");
        }
        return new FarmCommand(result, receipt);
    }

    public FarmCommand reassignment(UUID farm) {
        User u = farmCommandUser(farm);
        // This unprivileged snapshot can only reject. A manager or unknown
        // member must pass the normal authorization checks under the farm lock.
        if (mapper.activeNonManager(farm, u.id())) {
            request.setAttribute("verifiedFarm", farm);
            throw new ApiError(403, "ACTION_FORBIDDEN");
        }
        var receipt = committedReceipt(u);
        Scope result = scope(u, farm, receipt == null);
        request.setAttribute("verifiedFarm", farm);
        result.manage();
        return new FarmCommand(result, receipt);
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

    private String commandPath() {
        return request.getMethod() + " " + request.getRequestURI();
    }

    private String commandDigest(Object input, String reason) {
        return digest(commandPath() + "\n" + input + "\n" + reason);
    }

    private UUID replayReceipt(CommandReceiptEntity receipt, String hash) {
        require(hash.equals(receipt.getDigest()), 409, "KEY_REUSED");
        return receipt.getSubject();
    }

    private CommandReceiptEntity committedReceipt(User user) {
        String value = request.getHeader("Idempotency-Key");
        if (value == null) return null;
        UUID key;
        try {
            key = UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            // Preserve authorization and validation order for malformed keys.
            return null;
        }
        return mapper.findReceipt(user.id(), key).stream().findFirst().orElse(null);
    }

    public UUID handoverCommand(User user, UUID farm, UUID proposal, Supplier<UUID> apply) {
        var receipt = committedReceipt(user);
        if (receipt != null) return replayReceipt(receipt, commandDigest(proposal, null));
        return command(user, farm, proposal, null, apply);
    }

    private UUID requiredKey() {
        try {
            return UUID.fromString(Objects.toString(request.getHeader("Idempotency-Key"), ""));
        } catch (IllegalArgumentException e) {
            throw new ApiError(400, "KEY_REQUIRED");
        }
    }

    // Only replay identifiers, never credentials or business payloads.
    public UUID command(User u, UUID farm, Object input, String reason, Supplier<UUID> apply) {
        UUID key = requiredKey();
        String hash = commandDigest(input, reason);
        // A previous miss is only a hint. Flush it and recheck after the key lock.
        mapper.lockCommand(key.getLeastSignificantBits());
        var receipts = mapper.findReceipt(u.id(), key);
        if (!receipts.isEmpty()) return replayReceipt(receipts.getFirst(), hash);
        UUID id = apply.get();
        mapper.insertReceipt(u.id(), key, hash, id, farm);
        audit(u, farm, commandPath(), id, reason);
        return id;
    }
}
