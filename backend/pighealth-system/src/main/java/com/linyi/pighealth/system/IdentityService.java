package com.linyi.pighealth.system;

import static com.linyi.pighealth.system.Access.*;
import static com.linyi.pighealth.system.ApiError.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@Transactional
public class IdentityService {
    private final JdbcTemplate db;
    private final Access access;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    private final String dummy = encoder.encode(secret());

    public IdentityService(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    static String login(String input) {
        String value = field(input, 64).toLowerCase(Locale.ROOT);
        require(value.matches("[a-z0-9_.@+-]{3,64}"), 422, "INVALID_LOGIN");
        return value;
    }

    private String password(String value) {
        require(
                value != null
                        && value.length() >= 12
                        && !value.isBlank()
                        && value.getBytes(StandardCharsets.UTF_8).length <= 72,
                422,
                "INVALID_PASSWORD");
        return encoder.encode(value);
    }

    @Bean
    ApplicationRunner bootstrap(
            @Value("${PIGHEALTH_ADMIN_LOGIN:}") String name,
            @Value("${PIGHEALTH_ADMIN_PASSWORD:}") String pass) {
        return args -> {
            if (name.isBlank() && pass.isBlank()) return;
            db.update(
                    """
                    with initial as (
                        insert into account(login_norm,password_hash,admin)
                        select ?,?,true where not exists(select 1 from account)
                        on conflict do nothing returning id
                    ) insert into admin_grant(account_id) select id from initial
                    """,
                    login(name),
                    password(pass));
        };
    }

    public Map<String, Object> sessions(String name, String pass, String device) {
        return issue(verify(name, pass), device, null);
    }

    UUID verify(String name, String pass) {
        var rows =
                db.queryForList(
                        "select id,password_hash from account where login_norm=? and enabled for"
                                + " share",
                        login(name));
        String hash = rows.isEmpty() ? null : (String) rows.getFirst().get("password_hash");
        require(
                pass != null
                        && pass.getBytes(StandardCharsets.UTF_8).length <= 72
                        && encoder.matches(pass, hash == null ? dummy : hash)
                        && hash != null,
                401,
                "INVALID_CREDENTIALS");
        return (UUID) rows.getFirst().get("id");
    }

    Map<String, Object> issue(UUID account, String device, UUID binding) {
        UUID trace = access.trace();
        String token = secret();
        var result =
                db.queryForMap(
                        """
                        insert into device_session(account_id,token_digest,device_key,expires_at,channel,binding_id)
                        values(?,?,?,now()+interval '8 hours',?,?) returning id as "sessionId",expires_at as "expiresAt"
                        """,
                        account,
                        digest(token),
                        field(device, 80),
                        binding == null ? "WEB" : "MINIAPP",
                        binding);
        result.put("accessToken", token);
        db.update(
                "insert into audit_event(actor,action,subject,request_id) values(?,'LOGIN',?,?)",
                account,
                result.get("sessionId"),
                trace);
        return result;
    }

    public void reset(String challenge, String newPassword) {
        UUID trace = access.trace();
        UUID target =
                db
                        .queryForList(
                                """
                                select id from account where enabled and challenge_digest=? and challenge_until>now() for update
                                """,
                                UUID.class,
                                digest(field(challenge, 100)))
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ApiError(400, "INVALID_CHALLENGE"));
        db.update(
                """
                update account set password_hash=?,challenge_digest=null,challenge_until=null,
                row_version=row_version+1 where id=?
                """,
                password(newPassword),
                target);
        db.update(
                "update device_session set revoked_at=now() where account_id=? and revoked_at is"
                        + " null",
                target);
        db.update(
                "insert into audit_event(actor,action,subject,request_id)"
                        + " values(?,'PASSWORD_SET',?,?)",
                target,
                target,
                trace);
    }

    public Map<String, Object> me() {
        User u = access.user();
        var spaces =
                db.queryForList(
                        """
                        select f.id,f.name,f.code from farm f join membership m on m.farm_id=f.id
                        where m.account_id=? and m.status='ACTIVE' and f.status='ACTIVE'
                        and exists(select 1 from eligible_role_grant g where g.membership_id=m.id
                            and g.revoked_at is null and (g.valid_to is null or g.valid_to>now()))
                        order by f.code
                        """,
                        u.id());
        var bindings =
                u.spaceId() != null
                                && spaces.stream().anyMatch(s -> u.spaceId().equals(s.get("id")))
                        ? access.scope(u, u.spaceId(), false).bindings()
                        : List.of();
        return Map.of("user", u, "spaces", spaces, "bindings", bindings);
    }

    public Map<String, Object> context(UUID space, long version) {
        User u = access.user();
        require(u.contextVersion() == version, 409, "CONTEXT_CHANGED");
        if (space != null) access.scope(u, space, false);
        db.update(
                "update device_session set active_space_id=?,context_epoch=context_epoch+1 where"
                        + " id=?",
                space,
                u.sessionId());
        access.audit(u, space, "SWITCH_SPACE", u.sessionId(), null);
        return me();
    }

    public List<?> devices() {
        return db.queryForList(
                """
                select id,channel,device_key as "deviceKey",expires_at as "expiresAt" from device_session
                where account_id=? and revoked_at is null and expires_at>now() order by expires_at desc
                """,
                access.user().id());
    }

    public void logout(UUID id) {
        User u = access.user();
        if (db.update(
                        "update device_session set revoked_at=now() where account_id=? and id=? and"
                                + " revoked_at is null",
                        u.id(),
                        id)
                > 0) access.audit(u, null, "LOGOUT", id, null);
    }
}
