package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.vo.SmartFarmSnapshot;
import java.util.UUID;

public interface SmartFarmService {
    SmartFarmSnapshot snapshot(UUID farm);
}
