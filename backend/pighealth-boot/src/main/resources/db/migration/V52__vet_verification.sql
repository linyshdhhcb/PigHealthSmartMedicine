-- No evidence is inferred from old invitations or role names.
alter table invitation add column vet_verified_at timestamptz;
alter table role_grant add column vet_verified_at timestamptz,
    add check (vet_verified_at is null or (role='VET' and vet_verified_at<=granted_at));

-- Reuse the immutable grant identity and its revocation/expiry instead of a second expiry clock.
create view vet_assignment as
select id as grant_id, farm_id, membership_id, house_id, pen_id, granted_by as verified_by,
       vet_verified_at as verified_at, valid_to, revoked_at
from role_grant where role='VET' and vet_verified_at is not null;

create view eligible_role_grant as
select * from role_grant where role<>'VET' or vet_verified_at is not null;

create or replace view duty_candidate as
select distinct m.farm_id,m.account_id,m.id as member_id,g.role,p.id as pen_id,a.login_norm
from membership m join account a on a.id=m.account_id and a.enabled
join eligible_role_grant g on g.farm_id=m.farm_id and g.membership_id=m.id
join pen p on p.farm_id=m.farm_id and (p.id=g.pen_id or p.house_id=g.house_id)
where m.status='ACTIVE' and g.revoked_at is null and (g.valid_to is null or g.valid_to>now())
and p.enabled and g.role in ('VET','WORKER');

create or replace view qualified_reviewer as
select g.id grant_id,g.farm_id,m.account_id,a.login_norm
from eligible_role_grant g join membership m on m.id=g.membership_id and m.farm_id=g.farm_id
join account a on a.id=m.account_id join farm f on f.id=g.farm_id
where g.role='VET' and g.revoked_at is null and (g.valid_to is null or g.valid_to>statement_timestamp())
 and a.enabled and f.status='ACTIVE' and m.status='ACTIVE';

create or replace function knowledge_reader(p_session uuid,p_account uuid,p_farm uuid,p_context bigint)
returns table(is_vet boolean) language sql stable as $$
 select bool_or(g.role='VET')
 from device_session s join account a on s.account_id=a.id
 join membership m on m.farm_id=s.active_space_id and m.account_id=a.id
 join eligible_role_grant g on g.membership_id=m.id and g.farm_id=m.farm_id
 join farm f on f.id=m.farm_id
 where s.id=p_session and a.id=p_account and f.id=p_farm and s.context_epoch=p_context
 and s.revoked_at is null and s.expires_at>statement_timestamp() and a.enabled
 and f.status='ACTIVE' and m.status='ACTIVE' and g.revoked_at is null
 and (g.valid_to is null or g.valid_to>statement_timestamp())
 having count(*)>0
$$;
