package com.linyi.pighealth.system.mapper;

import com.linyi.pighealth.system.dto.ProfileRequests.Edit;
import com.linyi.pighealth.system.entity.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.time.OffsetDateTime;
import java.util.UUID;

@Mapper
public interface UserProfileMapper {
    UserProfileEntity find(@Param("account") UUID account);
    int ensure(@Param("account") UUID account);
    UserProfileEntity lock(@Param("account") UUID account);
    int edit(@Param("account") UUID account, @Param("edit") Edit edit, @Param("email") String email,
            @Param("verifiedAt") OffsetDateTime verifiedAt, @Param("version") long version);
    int avatar(@Param("account") UUID account, @Param("png") byte[] png, @Param("version") long version);
    int verifiedEmail(@Param("account") UUID account, @Param("email") String email);
    int countVerified(@Param("email") String email, @Param("account") UUID account);
    int ensureChallenge(@Param("account") UUID account);
    UserEmailChallengeEntity lockChallenge(@Param("account") UUID account);
    int ensureQuota(@Param("digest") String digest);
    EmailCodeQuotaEntity lockQuota(@Param("digest") String digest);
    int issue(@Param("account") UUID account,@Param("session") UUID session,@Param("email") String email,
            @Param("codeDigest") String codeDigest,@Param("expires") OffsetDateTime expires,
            @Param("window") OffsetDateTime window,@Param("count") int count,@Param("now") OffsetDateTime now);
    int updateQuota(@Param("digest") String digest,@Param("window") OffsetDateTime window,
            @Param("count") int count,@Param("now") OffsetDateTime now);
    int failedAttempt(@Param("account") UUID account);
    int invalidate(@Param("account") UUID account);
    int cleanQuotas(@Param("before") OffsetDateTime before);
}
