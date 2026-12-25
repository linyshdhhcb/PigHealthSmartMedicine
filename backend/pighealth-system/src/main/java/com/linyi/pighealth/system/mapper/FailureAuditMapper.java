package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FailureAuditMapper {
    int recordFailure(@Param("actor") UUID actor, @Param("farm") UUID farm, @Param("action") String action, @Param("reason") String reason, @Param("requestId") UUID requestId, @Param("outcome") String outcome);
}
