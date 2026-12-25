-- Keep the exact verified appointments present at invitation time. An account can
-- regain a VET role later without inheriting past invitations.
create view consultation_candidate as
select g.farm_id,m.account_id,g.id as grant_id,g.granted_at
from eligible_role_grant g
join membership m on m.farm_id=g.farm_id and m.id=g.membership_id
join account a on a.id=m.account_id
where g.role='VET' and g.revoked_at is null
 and (g.valid_to is null or g.valid_to>statement_timestamp())
 and m.status='ACTIVE' and a.enabled
 and exists(select from pen p where p.farm_id=g.farm_id and p.enabled
            and (p.id=g.pen_id or p.house_id=g.house_id));

create table consultation_grant (
 consultation_id uuid not null references consultation,
 grant_id uuid not null references role_grant,
 primary key(consultation_id,grant_id)
);

-- Legacy invitations can only retain a currently eligible, pre-existing grant.
insert into consultation_grant
select q.id,g.grant_id from consultation q join consultation_candidate g
 on g.farm_id=q.farm_id and g.account_id=q.invited_vet_id
where q.revoked_at is null and q.expires_at>statement_timestamp()
 and g.granted_at<=q.created_at;

create trigger immutable_consultation_grants before update or delete or truncate on consultation_grant
 for each statement execute function reject_audit_edit();

create or replace view active_consultation as
select q.* from consultation q
where q.revoked_at is null and q.expires_at>statement_timestamp()
 and exists(select from consultation_grant b join consultation_candidate g on g.grant_id=b.grant_id
            where b.consultation_id=q.id and g.farm_id=q.farm_id and g.account_id=q.invited_vet_id);
