package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.vo.DigitalScreenSnapshot;
import java.util.UUID;

public interface DigitalScreenService {
    DigitalScreenSnapshot snapshot(UUID farm, int days);
}
