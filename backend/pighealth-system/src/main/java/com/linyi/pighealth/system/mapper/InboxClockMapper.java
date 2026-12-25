package com.linyi.pighealth.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InboxClockMapper {
    int requeueUnassigned();
    int expireAndNotify();
    List<Map<String,Object>> notifyOverdue();
}
