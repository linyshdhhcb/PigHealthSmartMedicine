package com.linyi.pighealth.system.mapper;

import java.util.*;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GovernanceServiceMapper {
    List<Map<String,Object>> findAccounts();
    List<Map<String,Object>> findFarms();
    List<UUID> lockAdminGrant(@Param("id") UUID id);
    UUID changeAdminGrant(@Param("promote") boolean promote, @Param("actor") UUID actor,
                          @Param("version") long version, @Param("operator") UUID operator,
                          @Param("id") UUID id);
    int revokeSessionsForAdminChange(@Param("actor") UUID actor);
    UUID insertAccount(@Param("login") String login);
    int setChallenge(@Param("digest") String digest, @Param("actor") UUID actor);
    int advanceSessionEpoch(@Param("id") UUID id, @Param("version") long version);
    int toggleAccount(@Param("enabled") boolean enabled, @Param("actor") UUID actor, @Param("version") long version);
    int revokeDisabledSessions(@Param("actor") UUID actor);
    int revokeDisabledInvitations(@Param("actor") UUID actor);
    int freezeManagedFarms(@Param("actor") UUID actor);
    UUID registerFarm(@Param("code") String code, @Param("name") String name, @Param("timezone") String timezone);
    List<UUID> lockPreparingFarm(@Param("farm") UUID farm);
    int revokePreparingInvitations(@Param("farm") UUID farm);
    int updateFarmStatus(@Param("status") String status, @Param("farm") UUID farm, @Param("previous") String previous, @Param("version") long version);
    List<UUID> findActiveManager(@Param("farm") UUID farm);
    int revokeFrozenInvitations(@Param("farm") UUID farm);
    List<Map<String,Object>> findMembers(@Param("farm") UUID farm);
    List<Map<String,Object>> findInvitations(@Param("farm") UUID farm);
    List<UUID> findEnabledHouse(@Param("farm") UUID farm, @Param("house") UUID house);
    List<UUID> findEnabledPen(@Param("farm") UUID farm, @Param("pen") UUID pen);
    List<UUID> findInviteTarget(@Param("login") String login, @Param("actor") UUID actor, @Param("farm") UUID farm);
    int expireInvitations(@Param("farm") UUID farm, @Param("target") UUID target);
    UUID insertInvitation(@Param("farm") UUID farm, @Param("target") UUID target, @Param("issuer") UUID issuer, @Param("bindings") String bindings, @Param("tokenDigest") String tokenDigest, @Param("validTo") OffsetDateTime validTo, @Param("vet") boolean vet);
    List<Map<String,Object>> findInvitationByToken(@Param("digest") String digest, @Param("target") UUID target);
    List<UUID> lockAvailableFarm(@Param("farm") UUID farm, @Param("status") String status);
    int respondInvitation(@Param("status") String status, @Param("id") UUID id);
    int activateFarm(@Param("farm") UUID farm);
    UUID activateMembership(@Param("farm") UUID farm, @Param("actor") UUID actor);
    int revokeMemberGrants(@Param("member") UUID member);
    int insertRoleGrant(@Param("farm") UUID farm, @Param("member") UUID member, @Param("role") String role, @Param("house") UUID house, @Param("pen") UUID pen, @Param("issuer") UUID issuer, @Param("until") Object until, @Param("verifiedAt") Object verifiedAt);
    int restoreAssignedCases(@Param("farm") UUID farm, @Param("member") UUID member);
    int requeueUnavailableOwner(@Param("farm") UUID farm, @Param("member") UUID member);
    int revokeInvitation(@Param("farm") UUID farm, @Param("id") UUID id);
    List<UUID> findChangeableMember(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    int updateMemberStatus(@Param("state") String state, @Param("id") UUID id, @Param("version") long version);
    java.sql.Timestamp currentTimestamp();
}
