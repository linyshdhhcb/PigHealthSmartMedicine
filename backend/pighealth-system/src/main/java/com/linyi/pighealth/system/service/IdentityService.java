package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.security.Access.*;
import static com.linyi.pighealth.system.exception.ApiError.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import com.linyi.pighealth.system.mapper.IdentityServiceMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@Transactional
public class IdentityService {
    private final IdentityServiceMapper mapper;
    private final Access access;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    private final String dummy = encoder.encode(secret());

    public IdentityService(IdentityServiceMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    public static String login(String input) {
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
            mapper.bootstrapAdmin(login(name), password(pass));
        };
    }

    public void register(String name, String pass) {
        var normalized = login(name);
        var hash = password(pass);
        require(mapper.registerAccount(normalized, hash, access.trace()) == 1,
                409, "REGISTRATION_UNAVAILABLE");
    }

    public Map<String, Object> sessions(String name, String pass, String device) {
        return issue(verify(name, pass), device, null);
    }

    public Map<String, Object> webSessions(String name, String pass, String device) {
        UUID account = verify(name, pass);
        // Only after credentials pass: retire the previous browser cookie's session, if any.
        logoutWebCurrent();
        return issue(account, device, null);
    }

    public UUID verify(String name, String pass) {
        var rows =
                mapper.findEnabledAccount(login(name));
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

    public Map<String, Object> issue(UUID account, String device, UUID binding) {
        UUID trace = access.trace();
        String token = secret();
        var result =
                mapper.insertSession(account, digest(token), field(device, 80), binding == null ? "WEB" : "MINIAPP", binding);
        result.put("accessToken", token);
        mapper.recordLogin(account, (UUID) result.get("sessionId"), trace);
        return result;
    }

    public void reset(String challenge, String newPassword) {
        UUID trace = access.trace();
        UUID target =
                mapper.findChallenge(digest(field(challenge, 100)))
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ApiError(400, "INVALID_CHALLENGE"));
        mapper.resetPassword(password(newPassword), target);
        mapper.revokeAccountSessions(target);
        mapper.recordPasswordReset(target, target, trace);
    }

    public Map<String, Object> me() {
        User u = access.user();
        var spaces =
                mapper.findSpaces(u.id());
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
        mapper.switchSpace(space, u.sessionId());
        access.audit(u, space, "SWITCH_SPACE", u.sessionId(), null);
        return me();
    }

    public List<?> devices() {
        return mapper.findDevices(access.user().id());
    }

    public void logoutWebCurrent() {
        User u = access.currentWebForLogout();
        if (u != null && mapper.logout(u.id(), u.sessionId()) > 0)
            access.audit(u, null, "LOGOUT", u.sessionId(), null);
    }

    public boolean logout(UUID id) {
        User u = access.user();
        if (mapper.logout(u.id(), id)
                > 0) access.audit(u, null, "LOGOUT", id, null);
        return u.sessionId().equals(id);
    }
}
