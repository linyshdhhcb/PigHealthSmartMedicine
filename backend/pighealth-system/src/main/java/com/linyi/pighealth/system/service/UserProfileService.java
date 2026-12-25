package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.dto.ProfileRequests.*;
import com.linyi.pighealth.system.entity.UserProfileEntity;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.integration.ProfileEmailGateway;
import com.linyi.pighealth.system.mapper.UserProfileMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.storage.ProfileAvatar;
import com.linyi.pighealth.system.vo.ProfileViews.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import static com.linyi.pighealth.system.exception.ApiError.*;

@Service
@Transactional
public class UserProfileService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TTL = 300;
    private static final int COOLDOWN = 60;
    private static final int HOURLY_LIMIT = 5;
    private final UserProfileMapper mapper;
    private final Access access;
    private final ProfileEmailGateway email;

    public UserProfileService(UserProfileMapper mapper, Access access, ProfileEmailGateway email) {
        this.mapper = mapper;
        this.access = access;
        this.email = email;
    }

    // WEB cookie requests retain Access.current()'s CSRF/session checks; MINIAPP uses
    // the same authenticated current subject, context and optimistic version.
    public Profile get() { return view(access.current()); }

    private Profile view(Access.User user) {
        var row = mapper.find(user.id());
        if (row == null)
            return new Profile(user.id(), user.login(), "", "", "", null, null, "", null, 1, null, email.enabled());
        byte[] image = row.getAvatarPng();
        String avatar = image == null ? null : "data:image/png;base64," + Base64.getEncoder().encodeToString(image);
        return new Profile(user.id(), user.login(), row.getDisplayName(), row.getRealName(), row.getPhone(),
                row.getEmail(), row.getEmailVerifiedAt(), row.getBio(), avatar, row.getRowVersion(), row.getUpdatedAt(), email.enabled());
    }

    private UserProfileEntity lock(UUID account) {
        mapper.ensure(account);
        return mapper.lock(account);
    }

    private static String optional(String value, int max, boolean multiline) {
        String text = value == null ? "" : value.strip();
        require(text.length() <= max, 422, "DOMAIN_VALIDATION");
        require(text.codePoints().noneMatch(c -> Character.isISOControl(c) && !(multiline && (c == '\n' || c == '\r' || c == '\t'))),
                422, "DOMAIN_VALIDATION");
        return text;
    }

    public Profile edit(Edit input) {
        var user = access.current();
        var existing = lock(user.id());
        long version = access.version();
        require(existing.getRowVersion() == version, 409, "VERSION_MISMATCH");
        require(input != null, 422, "DOMAIN_VALIDATION");
        String phone = optional(input.phone(), 32, false);
        require(phone.isEmpty() || phone.matches("[+0-9() -]{5,32}"), 422, "INVALID_PHONE");
        String proposed = input.email() == null || input.email().isBlank() ? null : ProfileEmailGateway.normalize(input.email());
        var verifiedAt = existing.getEmailVerifiedAt();
        if (!Objects.equals(existing.getEmail(), proposed)) {
            // Disabled mode allows contact information, never an asserted verified address.
            require(!email.enabled(), 409, "EMAIL_VERIFICATION_REQUIRED");
            verifiedAt = null;
            mapper.invalidate(user.id());
        }
        Edit values = new Edit(optional(input.displayName(),48,false), optional(input.realName(),48,false),
                phone, optional(input.bio(),500,true), proposed);
        require(mapper.edit(user.id(), values, proposed, verifiedAt, version) == 1, 409, "VERSION_MISMATCH");
        access.audit(user, null, "USER_PROFILE_UPDATED", user.id(), null);
        return view(user);
    }

    public Profile avatar(MultipartFile file) {
        var user = access.current();
        var existing = lock(user.id());
        long version = access.version();
        require(existing.getRowVersion() == version, 409, "VERSION_MISMATCH");
        require(mapper.avatar(user.id(), ProfileAvatar.normalize(file), version) == 1, 409, "VERSION_MISMATCH");
        access.audit(user, null, "USER_AVATAR_UPDATED", user.id(), null);
        return view(user);
    }

    public Profile clearAvatar() {
        var user = access.current();
        var existing = lock(user.id());
        long version = access.version();
        require(existing.getRowVersion() == version, 409, "VERSION_MISMATCH");
        require(mapper.avatar(user.id(), null, version) == 1, 409, "VERSION_MISMATCH");
        access.audit(user, null, "USER_AVATAR_REMOVED", user.id(), null);
        return view(user);
    }

    private record Window(OffsetDateTime start, int count) {}

    private Window window(OffsetDateTime start, int count, OffsetDateTime last, OffsetDateTime now) {
        require(last == null || !last.plusSeconds(COOLDOWN).isAfter(now), 429, "EMAIL_RATE_LIMITED");
        if (!start.plusHours(1).isAfter(now)) return new Window(now, 1);
        require(count < HOURLY_LIMIT, 429, "EMAIL_RATE_LIMITED");
        return new Window(start, count + 1);
    }

    private String codeInput(UUID user, UUID session, String target, String code) {
        return "code:" + user + ":" + session + ":" + target + ":" + code;
    }

    // Expected API failures deliberately retain send quota and wrong-attempt updates.
    @Transactional(noRollbackFor = ApiError.class)
    public Delivery requestEmail(EmailRequest input) {
        var user = access.current();
        require(email.enabled(), 403, "EMAIL_VERIFICATION_DISABLED");
        require(input != null, 422, "DOMAIN_VALIDATION");
        String target = ProfileEmailGateway.normalize(input.email());
        lock(user.id());
        mapper.ensureChallenge(user.id());
        var challenge = mapper.lockChallenge(user.id());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Window accountWindow = window(challenge.getWindowStartedAt(), challenge.getSentCount(), challenge.getLastSentAt(), now);
        String targetDigest = email.digest("quota:" + target);
        mapper.ensureQuota(targetDigest);
        var quota = mapper.lockQuota(targetDigest);
        Window targetWindow = window(quota.getWindowStartedAt(), quota.getSentCount(), quota.getLastSentAt(), now);
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        mapper.issue(user.id(), user.sessionId(), target, email.digest(codeInput(user.id(),user.sessionId(),target,code)),
                now.plusSeconds(TTL), accountWindow.start(), accountWindow.count(), now);
        mapper.updateQuota(targetDigest, targetWindow.start(), targetWindow.count(), now);
        mapper.cleanQuotas(now.minusDays(1));
        if (!email.send(target, code)) {
            mapper.invalidate(user.id());
            throw new ApiError(503, "EMAIL_DELIVERY_FAILED");
        }
        return new Delivery(TTL, COOLDOWN);
    }

    @Transactional(noRollbackFor = ApiError.class)
    public Profile verifyEmail(EmailVerification input) {
        var user = access.current();
        require(email.enabled(), 403, "EMAIL_VERIFICATION_DISABLED");
        require(input != null, 422, "DOMAIN_VALIDATION");
        String target = ProfileEmailGateway.normalize(input.email());
        require(input.code() != null && input.code().matches("[0-9]{6}"), 422, "EMAIL_CODE_INVALID");
        lock(user.id());
        var challenge = mapper.lockChallenge(user.id());
        require(challenge != null && challenge.getCodeDigest() != null
                && user.sessionId().equals(challenge.getSessionId()) && target.equals(challenge.getTargetEmail()),
                422, "EMAIL_CODE_INVALID");
        if (!challenge.getExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC)) || challenge.getAttempts() >= 5) {
            mapper.invalidate(user.id());
            throw new ApiError(422, "EMAIL_CODE_INVALID");
        }
        if (!email.matches(challenge.getCodeDigest(), codeInput(user.id(), user.sessionId(), target, input.code()))) {
            mapper.failedAttempt(user.id());
            if (challenge.getAttempts() >= 4) mapper.invalidate(user.id());
            throw new ApiError(422, "EMAIL_CODE_INVALID");
        }
        // The quota row also serializes concurrent ownership claims for this address.
        String targetDigest = email.digest("quota:" + target);
        mapper.ensureQuota(targetDigest);
        mapper.lockQuota(targetDigest);
        mapper.invalidate(user.id());
        require(mapper.countVerified(target, user.id()) == 0, 409, "EMAIL_UNAVAILABLE");
        mapper.verifiedEmail(user.id(), target);
        access.audit(user, null, "USER_EMAIL_VERIFIED", user.id(), null);
        return view(user);
    }
}
