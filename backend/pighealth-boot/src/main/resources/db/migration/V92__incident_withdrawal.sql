-- Keep withdrawn reports and their original submission receipts for traceability.
ALTER TABLE incident DROP CONSTRAINT incident_status_check,
    ADD CONSTRAINT incident_status_check CHECK (status IN
        ('WAITING','IN_TRIAGE','NEEDS_INFO','DUPLICATE','IN_CASE','CLOSED','REVIEW','WITHDRAWN')),
    ADD CONSTRAINT incident_withdrawal_check CHECK (status <> 'WITHDRAWN' OR
        (record_id IS NULL AND priority = 'NORMAL' AND first_accepted_at IS NULL
         AND closed_at IS NOT NULL AND NOT attachment_pending));
