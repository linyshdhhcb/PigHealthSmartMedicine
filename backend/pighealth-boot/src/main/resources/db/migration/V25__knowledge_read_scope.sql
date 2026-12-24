create function knowledge_reader(p_session uuid,p_account uuid,p_farm uuid,p_context bigint)
returns table(is_vet boolean) language sql stable as $$
 select bool_or(g.role='VET')
 from device_session s join account a on s.account_id=a.id
 join membership m on m.farm_id=s.active_space_id and m.account_id=a.id
 join role_grant g on g.membership_id=m.id and g.farm_id=m.farm_id
 join farm f on f.id=m.farm_id
 where s.id=p_session and a.id=p_account and f.id=p_farm and s.context_epoch=p_context
 and s.revoked_at is null and s.expires_at>statement_timestamp() and a.enabled
 and f.status='ACTIVE' and m.status='ACTIVE' and g.revoked_at is null
 and (g.valid_to is null or g.valid_to>statement_timestamp())
 having count(*)>0
$$;

create function readable_knowledge(p_session uuid,p_account uuid,p_farm uuid,p_context bigint,p_public_only boolean)
returns setof published_knowledge language sql stable as $$
 select p.* from knowledge_reader(p_session,p_account,p_farm,p_context) r cross join published_knowledge p
 where (p.farm_id is null or (not p_public_only and p.farm_id=p_farm))
 and (p.audience='ALL' or r.is_vet)
$$;
