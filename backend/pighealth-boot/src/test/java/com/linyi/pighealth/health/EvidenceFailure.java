package com.linyi.pighealth.health;

import static org.mockito.Mockito.*;

import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.util.UUID;

public final class EvidenceFailure {
    private EvidenceFailure() {}

    public static void failRemoval(JdbcTemplate db, UUID farm, UUID file) throws Exception {
        var storage = mock(EvidenceStore.class);
        when(storage.storageConfigured()).thenReturn(true);
        doThrow(new IOException("unavailable")).when(storage).removeRetired(farm, file);
        new EvidenceCleanup(db, storage, 48).clean(farm, 48);
        verify(storage).removeRetired(farm, file);
    }
}
