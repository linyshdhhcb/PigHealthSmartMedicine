alter table publication_event drop constraint publication_event_action_check;
alter table publication_event add constraint publication_event_action_check
 check(action in ('PUBLISH','ROLLBACK','WITHDRAW','WITHDRAW_SOURCE','REINDEX'));
alter table publication_event add constraint reindex_distinct_builds
 check(action <> 'REINDEX' or (old_build_id is not null and new_build_id is not null and old_build_id <> new_build_id));
