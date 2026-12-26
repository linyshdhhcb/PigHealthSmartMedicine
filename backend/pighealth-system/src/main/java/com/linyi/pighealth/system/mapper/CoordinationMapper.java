package com.linyi.pighealth.system.mapper;

import com.linyi.pighealth.system.vo.CoordinationViews.*;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CoordinationMapper {
    List<Managed> managedFarms(@Param("actor") UUID actor, @Param("space") UUID space);

    List<Change> changes(@Param("actor") UUID actor, @Param("platform") boolean platform, @Param("space") UUID space);

    int deliverReceipt(@Param("id") UUID id);

    List<UUID> managed(@Param("farm") UUID farm, @Param("actor") UUID actor);

    int expireChanges(@Param("farm") UUID farm);

    UUID requestChange(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("reason") String reason, @Param("freeze") boolean freeze);

    UUID decide(@Param("id") UUID id, @Param("actor") UUID actor, @Param("approve") boolean approve, @Param("reply") String reply, @Param("version") long version);

    boolean freezing(@Param("id") UUID id);

    List<Impact> impact(@Param("farm") UUID farm, @Param("member") UUID member);

    List<Step> steps(@Param("farm") UUID farm, @Param("id") UUID id);

    Work lockWork(@Param("farm") UUID farm, @Param("id") UUID id);

    int notifyWork(@Param("farm") UUID farm, @Param("id") UUID id, @Param("follow") boolean follow);

    boolean hasPendingTransfer(@Param("farm") UUID farm, @Param("work") Work work);

    int expireTransfers(@Param("farm") UUID farm);

    UUID propose(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor, @Param("member") UUID member, @Param("reason") String reason);

    List<Transfer> transfers(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("manager") boolean manager);

    boolean differentRecipient(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);

    boolean awaitingResponse(@Param("farm") UUID farm, @Param("id") UUID id,
                             @Param("actor") UUID actor, @Param("status") String status);

    UUID respond(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor, @Param("status") String status);

    int confirmedCase(@Param("farm") UUID farm, @Param("id") UUID id);
}
