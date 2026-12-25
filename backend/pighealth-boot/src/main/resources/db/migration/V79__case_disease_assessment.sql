-- Explicit veterinarian classification for reporting only; historic free text is not inferred.
create table case_disease_assessment (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null,
    case_id uuid not null,
    round_id uuid not null,
    revision int not null check(revision>0),
    classification text not null check(classification in ('SUSPECTED','CONFIRMED','WITHDRAWN')),
    catalog_revision_id uuid references catalog_revision(id),
    confirmation_note_id uuid,
    author_id uuid not null references account(id),
    reason varchar(500) not null,
    created_at timestamptz not null default clock_timestamp(),
    unique(farm_id,case_id,round_id,revision),
    foreign key(farm_id,case_id,round_id) references case_round(farm_id,case_id,id),
    foreign key(farm_id,case_id,round_id,confirmation_note_id) references case_note(farm_id,case_id,round_id,id),
    check ((classification='WITHDRAWN')=(catalog_revision_id is null)),
    check ((classification='CONFIRMED')=(confirmation_note_id is not null))
);
create index case_disease_assessment_lookup on case_disease_assessment(farm_id,round_id,revision desc);
create trigger immutable_case_disease_assessment before update or delete or truncate on case_disease_assessment
    for each statement execute function reject_audit_edit();
comment on table case_disease_assessment is '责任兽医登记的主要疾病分类历史，仅用于统计，不代替专业确认';
comment on column case_disease_assessment.id is '主键ID';
comment on column case_disease_assessment.farm_id is '所属猪场ID';
comment on column case_disease_assessment.case_id is '病例ID';
comment on column case_disease_assessment.round_id is '诊疗轮次ID';
comment on column case_disease_assessment.revision is '本轮分类版本，从1递增';
comment on column case_disease_assessment.classification is '分类状态：疑似、专业确认或撤回';
comment on column case_disease_assessment.catalog_revision_id is '登记时的疾病目录版本ID，撤回时为空';
comment on column case_disease_assessment.confirmation_note_id is '专业确认时所引用的本轮现有专业确认记录ID';
comment on column case_disease_assessment.author_id is '登记责任兽医账号ID';
comment on column case_disease_assessment.reason is '登记或更正原因';
comment on column case_disease_assessment.created_at is '登记时间';
