alter table review_assignment add column renewal_until date;
comment on column review_assignment.renewal_until is '同原件续审拟定有效期末日（北京时间，含当日）。普通复核为空，审批通过后写入资料版本';

alter table retrieval_probe add column comparison jsonb;
comment on column retrieval_probe.comparison is '同范围候选与线上构建抽检对照，仅保存构建及分块编号、召回和融合名次。早期抽检为空';
