package com.linyi.pighealth.clinical.mapper;

import java.util.*;
import java.time.*;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PrescriptionClockMapper {
    Integer pauseInvalidPrescriptions();
}
