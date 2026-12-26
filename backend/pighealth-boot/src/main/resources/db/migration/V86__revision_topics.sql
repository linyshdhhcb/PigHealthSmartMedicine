alter table document_revision add column topic varchar(60), add column valid_until date;
comment on column document_revision.topic is '该版本的业务主题';
comment on column document_revision.valid_until is '资料有效期末日（北京时间，含当日）';

create or replace view published_knowledge as
 select s.*,p.build_id,p.published_at from active_publication p join review_snapshot s on s.revision_id=p.revision_id
 join index_build b on b.id=p.build_id join document_review d on d.id=b.review_id
 join review_assignment q on q.id=d.assignment_id
 join document_revision r on r.id=p.revision_id
 where s.status='PUBLISHED' and b.status='PASSED' and d.decision='APPROVE'
 and q.audience=s.audience and q.manifest_digest=s.manifest_digest and q.report_digest=s.report_digest
 and (r.valid_until is null or r.valid_until >= (statement_timestamp() at time zone 'Asia/Shanghai')::date);
