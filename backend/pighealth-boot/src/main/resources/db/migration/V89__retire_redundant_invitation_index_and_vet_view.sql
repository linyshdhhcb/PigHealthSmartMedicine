-- V4 added the same access path with uniqueness. Never remove the only working index.
set local lock_timeout = '5s';
do $$
begin
    if not exists (
        select from pg_index i
        where i.indexrelid = 'one_pending_invitation'::regclass
          and i.indrelid = 'invitation'::regclass and i.indisunique and i.indisvalid
          and i.indisready and i.indislive
          and pg_get_indexdef(i.indexrelid, 1, true) = 'farm_id'
          and pg_get_indexdef(i.indexrelid, 2, true) = 'target'
          and i.indnkeyatts = 2
          and pg_get_expr(i.indpred, i.indrelid) =
              (select pg_get_expr(indpred, indrelid) from pg_index
               where indexrelid = 'pending_invitations'::regclass)
    ) then
        raise exception 'Expected the V4 pending invitation constraint';
    end if;
end $$;
drop index pending_invitations;
-- RESTRICT intentionally stops upgrades with custom dependent objects.
drop view vet_assignment restrict;
