package com.linyi.pighealth.clinical.mapper;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PrescriptionClockMapper {
    Integer pauseInvalidPrescriptions();
}
