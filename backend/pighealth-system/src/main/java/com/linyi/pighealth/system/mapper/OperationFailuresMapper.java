package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OperationFailuresMapper {
    List<Map<String,Object>> findDocumentFailures(@Param("id") UUID id, @Param("offset") int offset);
    List<Map<String,Object>> findReminderFailures(@Param("configured") boolean configured, @Param("emailConfigured") boolean emailConfigured, @Param("id") UUID id, @Param("offset") int offset);
}
