package com.linyi.pighealth.farm.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportFilesMapper {
    int expireOrCancel();
    int redactFilters();
    List<UUID> findExpiredObjects();
    int deleteObjectRecord(@Param("id") UUID id);
    int markCleaned();
}
