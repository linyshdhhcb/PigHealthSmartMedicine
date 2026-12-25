package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.ApiError.*;

import jakarta.servlet.http.*;

import org.springframework.jdbc.core.JdbcTemplate;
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
            long contextVersion) {}

    public record Scope(User user, UUID farmId, boolean manager, List<Binding> bindings) {
        public void manage() {
            require(manager, 403, "ACTION_FORBIDDEN");
        }
    }

    public record Binding(String role, UUID houseId, UUID penId) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate db;
    private final HttpServletRequest request;

    public Access(JdbcTemplate db, HttpServletRequest request) {
        this.db = db;
        this.request = request;
    }

    static String secret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String digest(String value) {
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
        require(header != null && header.startsWith("Bearer "), 401, "SESSION_EXPIRED");
        var users =
                db.query(
                        """
                        select a.id,s.id,a.login_norm,a.admin,s.active_space_id,s.context_epoch
                        from device_session s join account a on a.id=s.account_id
                        where s.token_digest=? and s.revoked_at is null and s.expires_at>now() and a.enabled
                        for share of a for update of s
                        """,
                        (r, i) ->
                                new User(
                                        r.getObject(1, UUID.class),
                                        r.getObject(2, UUID.class),
                                        r.getString(3),
                                        r.getBoolean(4),
                                        r.getObject(5, UUID.class),
                                        r.getLong(6)),
                        digest(header.substring(7)));
        require(!users.isEmpty(), 401, "SESSION_EXPIRED");
        request.setAttribute("verifiedActor", users.getFirst().id());
        trace();
        return users.getFirst();
    }

    public UUID trace() {
        UUID id = (UUID) request.getAttribute("requestId");
        db.queryForObject("select set_config('muzhi.trace',?,true)", String.class, id.toString());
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

    Scope scope(User u, UUID farm, boolean write) {
        var lock = write ? " for update" : " for share";
        require(
                !db.queryForList("select id from farm where id=? and status='ACTIVE'" + lock, farm)
                        .isEmpty(),
                404,
                "NOT_FOUND");
        var grants =
                db.query(
                        """
                        select g.role,g.house_id,g.pen_id from membership m join eligible_role_grant g
                        on g.farm_id=m.farm_id and g.membership_id=m.id
                        where m.farm_id=? and m.account_id=? and m.status='ACTIVE' and g.revoked_at is null
                        and (g.valid_to is null or g.valid_to>now())
                        """,
                        (r, i) ->
                                new Binding(
                                        r.getString(1),
                                        r.getObject(2, UUID.class),
                                        r.getObject(3, UUID.class)),
                        farm,
                        u.id());
        require(!grants.isEmpty(), 404, "NOT_FOUND");
        return new Scope(
                u, farm, grants.stream().anyMatch(g -> "FARM_MANAGER".equals(g.role())), grants);
    }

    public void requireWeb(User user) {
        require(
                db.queryForObject(
                        "select channel='WEB' from device_session where id=? and account_id=?",
                        Boolean.class,
                        user.sessionId(),
                        user.id()),
                403,
                "WEB_REQUIRED");
    }

    public void bindEvidence(
            Scope scope, UUID file, UUID incident, UUID supplement, UUID execution) {
        if (db.update(
                        """
                        update health_file set incident_id=?,supplement_id=?,execution_record_id=?
                        where farm_id=? and id=? and owner_id=? and incident_id is null and execution_record_id is null
                        """,
                        incident,
                        supplement,
                        execution,
                        scope.farmId(),
                        file,
                        scope.user().id())
                == 1) return;
        // Only the uploader can distinguish an expired upload from an unknown object.
        if (Boolean.TRUE.equals(
                db.queryForObject(
                        """
                        select exists(select from evidence_retirement r join command_receipt c
                          on c.subject=r.file_id and c.farm_id=r.farm_id
                          where r.farm_id=? and r.file_id=? and c.actor=?)
                        """,
                        Boolean.class,
                        scope.farmId(),
                        file,
                        scope.user().id()))) throw new ApiError.ExpiredUpload(file);
        throw new ApiError(404, "NOT_FOUND");
    }

    public long version() {
        String value = request.getHeader("If-Match");
        require(value != null && value.matches("\"[0-9]{1,18}\""), 428, "VERSION_REQUIRED");
        return Long.parseLong(value.substring(1, value.length() - 1));
    }

    public void audit(User u, UUID farm, String action, UUID subject, String reason) {
        db.update(
                "insert into audit_event(actor,farm_id,action,subject,reason,request_id)"
                        + " values(?,?,?,?,?,?)",
                u.id(),
                farm,
                action,
                subject,
                HistoryService.safeReason(reason),
                request.getAttribute("requestId"));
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
        db.queryForList("select pg_advisory_xact_lock(?)", key.getLeastSignificantBits());
        var receipts =
                db.queryForList(
                        "select digest,subject from command_receipt where actor=? and key=?",
                        u.id(),
                        key);
        if (!receipts.isEmpty()) {
            require(hash.equals(receipts.getFirst().get("digest")), 409, "KEY_REUSED");
            return (UUID) receipts.getFirst().get("subject");
        }
        UUID id = apply.get();
        db.update(
                "insert into command_receipt(actor,key,digest,subject,farm_id) values(?,?,?,?,?)",
                u.id(),
                key,
                hash,
                id,
                farm);
        audit(u, farm, path, id, reason);
        return id;
    }
}
