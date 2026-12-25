package com.linyi.pighealth.health;

import com.linyi.pighealth.health.service.EvidenceCleanup;
import com.linyi.pighealth.health.service.EvidenceStore;

import static org.mockito.Mockito.*;

import com.linyi.pighealth.health.mapper.EvidenceCleanupMapper;

import java.io.IOException;
import java.util.UUID;

public final class EvidenceFailure {
    private EvidenceFailure() {}

    public static void failRemoval(EvidenceCleanupMapper mapper, UUID farm, UUID file) throws Exception {
        var storage = mock(EvidenceStore.class);
        when(storage.storageConfigured()).thenReturn(true);
        doThrow(new IOException("unavailable")).when(storage).removeRetired(farm, file);
        new EvidenceCleanup(mapper, storage, 48).clean(farm, 48);
        verify(storage).removeRetired(farm, file);
    }
}
