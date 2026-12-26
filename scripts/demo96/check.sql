-- Read-only acceptance checks immediately after a V96 snapshot import or Web replay on V96 or V97.
\set ON_ERROR_STOP on
BEGIN READ ONLY;
SET LOCAL search_path = pg_catalog, public;
DO $$
DECLARE
 schema_version integer := coalesce((SELECT max(version::int) FROM flyway_schema_history WHERE success),0);
BEGIN
 IF current_database() !~ '^muzhi_qa_demo_[a-z0-9_]+$' OR current_user <> 'pighealth'
 OR inet_server_addr() IS NOT NULL OR schema_version NOT IN (96,97)
 OR EXISTS (SELECT FROM identity_binding) OR EXISTS (SELECT FROM reminder_subscription)
 OR EXISTS (SELECT FROM wechat_once) OR (SELECT count(*) FROM account) <> 5
 OR EXISTS (SELECT FROM device_session WHERE revoked_at IS NULL) THEN
    RAISE EXCEPTION 'Expected an unused isolated V96 or V97 fixture with no live sessions, bindings or external deliveries';
 END IF;
 IF schema_version = 97 THEN
   IF EXISTS (SELECT FROM public.portal_conversation) OR EXISTS (SELECT FROM public.portal_turn) THEN
     RAISE EXCEPTION 'Personal portal history must be empty in a new fixture';
   END IF;
 END IF;

 IF (SELECT count(*) FROM farm) <> 2 OR (SELECT count(*) FROM house) <> 8 OR (SELECT count(*) FROM pen) <> 28
 OR (SELECT count(*) FROM stock_event) <> 36 OR (SELECT count(*) FROM animal_weight) <> 54
 OR EXISTS (
    SELECT FROM (VALUES ('DEMO_LOCAL',16,384,45),('QY-EAST',4,118,12)) AS expected(code,batches,heads,tags)
    LEFT JOIN farm f USING (code)
    WHERE f.id IS NULL OR (SELECT count(*) FROM herd_batch WHERE farm_id=f.id) <> expected.batches
    OR (SELECT sum(head_count) FROM batch_balance WHERE farm_id=f.id) IS DISTINCT FROM expected.heads
    OR (SELECT count(*) FROM animal WHERE farm_id=f.id) <> expected.tags
 ) OR EXISTS (
    SELECT FROM batch_balance b WHERE b.head_count IS DISTINCT FROM
      (SELECT sum(delta) FROM stock_entry e WHERE (e.farm_id,e.batch_id,e.pen_id)=(b.farm_id,b.batch_id,b.pen_id))
 ) THEN RAISE EXCEPTION 'Farm inventory does not reconcile'; END IF;

 IF (SELECT count(*) FROM inspection_record) <> 25
 OR (SELECT count(*) FROM inspection_task WHERE status IN ('PENDING','STARTED')) <> 3
 OR (SELECT count(*) FROM incident) <> 26
 OR (SELECT count(*) FROM inspection_record r JOIN incident i ON i.record_id=r.id
     WHERE r.outcome='ABNORMAL' AND r.farm_id=i.farm_id) <> 9
 OR (SELECT count(*) FROM clinical_case) <> 12
 OR (SELECT count(*) FROM clinical_case c JOIN case_round r ON c.current_round_id=r.id
     JOIN case_incident l ON l.case_id=c.id WHERE r.closed_at IS NOT NULL) <> 2
 OR (SELECT count(*) FROM case_incident) <> 12
 OR (SELECT count(*) FROM execution_task WHERE status='DONE') <> 6
 OR (SELECT count(*) FROM execution_task WHERE status IN ('PENDING','STARTED')) <> 4
 OR (SELECT count(*) FROM prevention_plan) <> 9
 THEN RAISE EXCEPTION 'Inspection, triage or execution history is incomplete'; END IF;

 IF (SELECT count(*) FROM medicine_stock_lot) <> 9
 OR EXISTS (SELECT FROM medicine_stock_lot l WHERE l.balance IS DISTINCT FROM
    (SELECT sum(delta) FROM medicine_stock_event e WHERE l.id=e.lot_id AND e.farm_id=l.farm_id))
 OR (SELECT count(*) FROM health_article WHERE status='PUBLISHED') <> 11
 OR (SELECT count(*) FROM health_article WHERE status IN ('WITHDRAWN','DRAFT')) <> 2
 OR (SELECT count(*) FROM catalog_revision) <> 6
 THEN RAISE EXCEPTION 'Stock ledger or editorial workflow is incomplete'; END IF;

 IF (SELECT count(*) FROM work_item) <> 125 OR (SELECT count(*) FROM work_item WHERE status='OPEN') <> 45
 OR (SELECT count(*) FROM work_transfer) <> 4 OR (SELECT count(DISTINCT status) FROM work_transfer) <> 4
 OR EXISTS (SELECT FROM work_item w WHERE NOT EXISTS (SELECT FROM notification n WHERE n.work_id=w.id))
 OR (SELECT count(*) FROM notification) <> 406
 OR (SELECT count(DISTINCT event) FROM notification n JOIN account a ON a.id=n.recipient
     WHERE n.event IN ('MANAGER_NUDGE','FOLLOW_UP_REQUEST') AND a.login_norm='demo_vet') <> 2
 OR EXISTS (SELECT FROM audit_change c WHERE NOT EXISTS (SELECT FROM audit_event e WHERE e.request_id=c.request_id))
 OR EXISTS (SELECT FROM pg_trigger WHERE NOT tgisinternal AND tgenabled='D')
 THEN RAISE EXCEPTION 'Work, notifications, audit or trigger checks failed'; END IF;
END $$;
SELECT 'V96 demo checks passed' AS result;
ROLLBACK;
