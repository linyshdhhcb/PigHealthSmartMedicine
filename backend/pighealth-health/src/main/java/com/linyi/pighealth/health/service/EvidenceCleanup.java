package com.linyi.pighealth.health.service;

import org.springframework.beans.factory.annotation.Value;
import com.linyi.pighealth.health.mapper.EvidenceCleanupMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class EvidenceCleanup {
    private final EvidenceCleanupMapper mapper;
    private final EvidenceStore files;
    private final int retention;

    public EvidenceCleanup(
            EvidenceCleanupMapper mapper,
            EvidenceStore files,
            @Value("${PIGHEALTH_UNBOUND_PHOTO_HOURS:0}") int retention) {
        this.mapper = mapper;
        this.files = files;
        if (retention != 0 && (retention < 48 || retention > 87600))
            throw new IllegalArgumentException(
                    "PIGHEALTH_UNBOUND_PHOTO_HOURS must be 0 or 48..87600");
        this.retention = retention;
    }

    @Scheduled(initialDelay = 60000, fixedDelay = 300000)
    @Transactional(propagation = Propagation.NEVER)
    public void tick() {
        if (retention != 0) clean(null, retention);
    }

    // Autocommit the move before touching the object store. Binding an incident or
    // execution and retiring a file compete for the very same health_file row.
    @Transactional(propagation = Propagation.NEVER)
    public void clean(UUID farm, int hours) {
        if (hours < 48 || hours > 87600 || !files.storageConfigured()) return;
        mapper.retireUnbound(hours, farm);
        var due =
                mapper.claimRetired(farm);
        for (var row : due) {
            var file = (UUID) row.get("file_id");
            try {
                files.removeRetired((UUID) row.get("farm_id"), file);
            } catch (Exception unavailable) {
                // A timeout may follow a successful delete. Retrying the same key is safe.
                continue;
            }
            mapper.markRemoved(file);
        }
    }
}
