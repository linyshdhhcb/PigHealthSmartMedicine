package com.linyi.pighealth.health;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class EvidenceCleanup {
    private final JdbcTemplate db;
    private final EvidenceStore files;
    private final int retention;

    EvidenceCleanup(
            JdbcTemplate db,
            EvidenceStore files,
            @Value("${PIGHEALTH_UNBOUND_PHOTO_HOURS:0}") int retention) {
        this.db = db;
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
        db.update(
                """
                with candidates as (
                  select id from health_file
                  where incident_id is null and supplement_id is null and execution_record_id is null
                  and created_at<=statement_timestamp()-make_interval(hours=>?)
                  and (?::uuid is null or farm_id=?)
                  order by created_at,id limit 50 for update skip locked
                ), retired as (
                  delete from health_file f using candidates c
                  where c.id=f.id and f.incident_id is null and f.supplement_id is null and f.execution_record_id is null
                  returning f.id,f.farm_id,f.created_at
                )
                insert into evidence_retirement(file_id,farm_id,uploaded_at) select * from retired
                """,
                hours,
                farm,
                farm);
        var due =
                db.queryForList(
                        """
                        with batch as (
                          select file_id from evidence_retirement where removed_at is null and retry_at<=statement_timestamp()
                          and (?::uuid is null or farm_id=?) order by retry_at,file_id limit 50 for update skip locked
                        )
                        update evidence_retirement r set attempts=attempts+1,
                          retry_at=statement_timestamp()+make_interval(mins=>least(360,5*(1<<least(attempts,7))))
                        from batch where r.file_id=batch.file_id returning r.file_id,r.farm_id
                        """,
                        farm,
                        farm);
        for (var row : due) {
            var file = (UUID) row.get("file_id");
            try {
                files.removeRetired((UUID) row.get("farm_id"), file);
            } catch (Exception unavailable) {
                // A timeout may follow a successful delete. Retrying the same key is safe.
                continue;
            }
            db.update(
                    "update evidence_retirement set removed_at=clock_timestamp() where file_id=?"
                        + " and removed_at is null",
                    file);
        }
    }
}
