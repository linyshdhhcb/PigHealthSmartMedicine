package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface HandoverServiceMapper {
    List<Map<String,Object>> findHandovers(@Param("actor") UUID actor, @Param("platform") boolean platform);
    List<UUID> lockFarmStatus(@Param("farm") UUID farm, @Param("status") String status);
    List<UUID> findOutgoingManagers(@Param("farm") UUID farm, @Param("enabled") boolean enabled);
    List<UUID> findTargetAccounts(@Param("login") String login, @Param("outgoing") UUID outgoing, @Param("actor") UUID actor, @Param("farm") UUID farm);
    int cancelExpired(@Param("farm") UUID farm, @Param("emergency") boolean emergency);
    UUID insertHandover(@Param("farm") UUID farm, @Param("outgoing") UUID outgoing, @Param("incoming") UUID incoming, @Param("initiator") UUID initiator, @Param("reason") String reason);
    List<UUID> findVisibleFarm(@Param("id") UUID id, @Param("platform") boolean platform, @Param("actor") UUID actor);
    List<UUID> lockFarm(@Param("farm") UUID farm);
    List<Map<String,Object>> lockHandover(@Param("id") UUID id, @Param("version") long version);
    int updateState(@Param("state") String state, @Param("id") UUID id);
    List<UUID> lockEnabledAccount(@Param("incoming") UUID incoming);
    int revokeManagerRole(@Param("outgoing") UUID outgoing, @Param("farm") UUID farm);
    int removeEmptyMembership(@Param("farm") UUID farm, @Param("outgoing") UUID outgoing);
    List<UUID> activateMembership(@Param("farm") UUID farm, @Param("incoming") UUID incoming);
    int revokeInvitations(@Param("farm") UUID farm, @Param("incoming") UUID incoming, @Param("outgoing") UUID outgoing);
    int grantManagerRole(@Param("farm") UUID farm, @Param("member") UUID member, @Param("approver") UUID approver);
    int notifyWorkQueue(@Param("farm") UUID farm);
}
